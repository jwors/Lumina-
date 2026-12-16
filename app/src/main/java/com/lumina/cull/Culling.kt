package com.lumina.cull

/**
 * One grayscale frame offered to [Culling.select].
 *
 * [gray] is a row-major 8-bit luminance buffer (values are treated as 0..255).
 * A buffer shorter than `width * height` is accepted (the missing tail is
 * treated as absent), and samples past `width * height` are ignored, so a
 * mismatched buffer can never make scoring throw.
 */
data class CullCandidate(
    val id: String,
    val gray: IntArray,
    val width: Int,
    val height: Int,
)

/** 轻量单张特征（仅 24 字节，流式选片时提取完即可立刻释放灰度像素缓冲）。 */
data class CullFeature(
    val id: String,
    val sharpness: Double,
    val dHash: Long,
)

/**
 * Result of [Culling.select]. Every list/map is in a deterministic order.
 *
 * - [selectedIds]: the per-group best pick, one id per group.
 * - [groups]: all candidates partitioned by dHash similarity; ids ascending
 *   inside a group, groups sorted by their first id.
 * - [scores]: normalized Laplacian variance for every candidate, ascending id.
 * - [blurryIds]: candidates dropped solely because of an explicit blur
 *   threshold (never populated when the threshold is `<= 0.0`).
 */
data class CullResult(
    val selectedIds: Set<String>,
    val groups: List<List<String>>,
    val scores: Map<String, Double>,
    val blurryIds: Set<String>,
)

/**
 * Pure-JVM local culling: sharpness score, dHash similarity grouping, and one
 * best pick per group. Deterministic for a given candidate set, independent of
 * input order. No Android or third-party dependencies.
 */
object Culling {

    /** dHash grid: 9 columns give 8 horizontal comparisons per row. */
    private const val HASH_COLUMNS = 9
    private const val HASH_ROWS = 8
    private const val HASH_BITS_PER_ROW = HASH_COLUMNS - 1
    private const val MAX_HAMMING = 64
    private const val INTENSITY_SPAN = 255.0

    /**
     * Select the keepers.
     *
     * Sharpness: variance of the 4-neighbour Laplacian over 8-bit samples,
     * divided by `255^2`, i.e. the mean squared Laplacian response in units of
     * "fraction of full 8-bit range squared". Averaging rather than summing means
     * a larger frame of the same texture does not score higher just for having
     * more pixels (scores are not invariant to resampling; compare at similar
     * scale).
     * Images with fewer than 4 interior samples (roughly < 5 px on a side) are
     * scored with a border-clamped Laplacian instead, so tiny inputs stay
     * finite and deterministic; unusable inputs (empty buffer or non-positive
     * width/height) score 0.0.
     *
     * Similarity: 64-bit dHash sampled on a 9x8 grid; two hashes are similar
     * when their Hamming distance is `<= similarityThreshold` (clamped to
     * 0..64). Candidates are visited in ascending id order; each joins the
     * lowest-id group whose representative (its first member) is similar,
     * merging every other matching group into it (deterministic greedy union).
     *
     * Blur rule (the "safe" part): absolute filtering is enabled only when
     * `blurThreshold > 0.0` (the default 0.0 means no absolute filtering; NaN
     * also disables it). Within each group, candidates scoring at or above the
     * threshold compete for the pick; if none qualifies, all members compete so
     * that a group is never emptied and a non-empty input never yields an empty
     * selection. The winner is never dropped, so [CullResult.blurryIds] holds
     * exactly the below-threshold candidates that were dropped in favour of
     * another member.
     *
     * Duplicate ids: the first occurrence wins; later ones are ignored.
     */
    /** 提取单张照片的清晰度与 64 位区域均值 dHash，供流式选片逐张调用。 */
    fun extractFeature(candidate: CullCandidate): CullFeature {
        val (width, height) = usableSize(candidate)
        return CullFeature(
            id = candidate.id,
            sharpness = sharpness(candidate.gray, width, height),
            dHash = dHash(candidate.gray, width, height),
        )
    }

    fun select(
        candidates: List<CullCandidate>,
        similarityThreshold: Int = 8,
        blurThreshold: Double = 0.0,
    ): CullResult {
        val unique = LinkedHashMap<String, CullCandidate>(candidates.size)
        for (candidate in candidates) {
            if (!unique.containsKey(candidate.id)) unique[candidate.id] = candidate
        }
        return selectFromFeatures(
            features = unique.values.map { extractFeature(it) },
            similarityThreshold = similarityThreshold,
            blurThreshold = blurThreshold,
        )
    }

    /** 基于已提取的轻量特征执行相似组聚类与最清晰挑片（峰值内存与图片分辨率无关）。 */
    fun selectFromFeatures(
        features: List<CullFeature>,
        similarityThreshold: Int = 8,
        blurThreshold: Double = 0.0,
    ): CullResult {
        val unique = LinkedHashMap<String, CullFeature>(features.size)
        for (feature in features) {
            if (!unique.containsKey(feature.id)) unique[feature.id] = feature
        }
        val ordered = unique.values.sortedBy { it.id }
        if (ordered.isEmpty()) {
            return CullResult(emptySet(), emptyList(), emptyMap(), emptySet())
        }

        val scores = LinkedHashMap<String, Double>(ordered.size)
        val hashes = LongArray(ordered.size)
        ordered.forEachIndexed { index, feature ->
            scores[feature.id] = feature.sharpness
            hashes[index] = feature.dHash
        }

        val groupIds = greedyGroups(hashes, similarityThreshold.coerceIn(0, MAX_HAMMING))
            .map { group -> group.map { ordered[it].id }.sorted() }
            .sortedBy { it.first() }

        val filterBlur = blurThreshold > 0.0
        val selected = LinkedHashSet<String>()
        val blurry = LinkedHashSet<String>()
        for (group in groupIds) {
            val eligible =
                if (filterBlur) group.filter { scores.getValue(it) >= blurThreshold } else group
            // Safety: an absolute threshold may narrow a group's choice but may
            // never leave the group without a pick.
            val pool = eligible.ifEmpty { group }
            var bestId = pool.first()
            var bestScore = scores.getValue(bestId)
            for (id in pool) {
                val score = scores.getValue(id)
                if (score > bestScore) {
                    bestId = id
                    bestScore = score
                }
            }
            selected += bestId
            if (filterBlur) {
                for (id in group) {
                    if (id != bestId && scores.getValue(id) < blurThreshold) blurry += id
                }
            }
        }

        return CullResult(
            selectedIds = selected,
            groups = groupIds,
            scores = scores,
            blurryIds = blurry,
        )
    }

    /** Width/height actually backed by the buffer; `0 to 0` when unusable. */
    private fun usableSize(candidate: CullCandidate): Pair<Int, Int> {
        if (candidate.width <= 0 || candidate.height <= 0) return 0 to 0
        val declared = candidate.width.toLong() * candidate.height.toLong()
        val backed = minOf(candidate.gray.size.toLong(), declared)
        return candidate.width to (backed / candidate.width).toInt()
    }

    private fun sharpness(gray: IntArray, width: Int, height: Int): Double {
        if (width < 1 || height < 1) return 0.0
        var count = 0L
        var sum = 0.0
        var sumSquares = 0.0

        fun record(laplacian: Int) {
            count++
            sum += laplacian
            sumSquares += laplacian.toDouble() * laplacian.toDouble()
        }

        if (width >= 3 && height >= 3 && (width - 2) * (height - 2) >= 4) {
            for (y in 1 until height - 1) {
                val row = y * width
                for (x in 1 until width - 1) {
                    val center = row + x
                    record(
                        4 * gray[center] -
                            gray[center - 1] - gray[center + 1] -
                            gray[center - width] - gray[center + width],
                    )
                }
            }
        } else {
            for (y in 0 until height) {
                val row = y * width
                val up = (y - 1).coerceAtLeast(0) * width
                val down = (y + 1).coerceAtMost(height - 1) * width
                for (x in 0 until width) {
                    val left = (x - 1).coerceAtLeast(0)
                    val right = (x + 1).coerceAtMost(width - 1)
                    record(
                        4 * gray[row + x] -
                            gray[row + left] - gray[row + right] -
                            gray[up + x] - gray[down + x],
                    )
                }
            }
        }
        if (count == 0L) return 0.0
        val mean = sum / count
        val variance = sumSquares / count - mean * mean
        return if (variance > 0.0) variance / (INTENSITY_SPAN * INTENSITY_SPAN) else 0.0
    }

    /** 64-bit 区域均值 dHash：对 9×8 网格做盒式平均降采样，抗手持 1px 抖动与树叶高频噪声。 */
    private fun dHash(gray: IntArray, width: Int, height: Int): Long {
        if (width < 1 || height < 1) return 0L
        var hash = 0L
        val rowMeans = IntArray(HASH_COLUMNS)
        for (row in 0 until HASH_ROWS) {
            val y0 = (row * height / HASH_ROWS).coerceAtMost(height - 1)
            val y1 = ((row + 1) * height / HASH_ROWS).coerceAtLeast(y0 + 1).coerceAtMost(height)
            for (col in 0 until HASH_COLUMNS) {
                val x0 = (col * width / HASH_COLUMNS).coerceAtMost(width - 1)
                val x1 = ((col + 1) * width / HASH_COLUMNS).coerceAtLeast(x0 + 1).coerceAtMost(width)
                var sum = 0L
                var count = 0
                for (y in y0 until y1) {
                    val rowOff = y * width
                    for (x in x0 until x1) {
                        sum += gray[rowOff + x]
                        count++
                    }
                }
                rowMeans[col] = if (count > 0) (sum / count).toInt() else 0
            }
            for (column in 0 until HASH_BITS_PER_ROW) {
                if (rowMeans[column] < rowMeans[column + 1]) {
                    hash = hash or (1L shl (row * HASH_BITS_PER_ROW + column))
                }
            }
        }
        return hash
    }

    /**
     * Greedy union over ascending-id candidates: join the lowest-id similar
     * group, merging any other similar groups into it. Returned indices are in
     * visit order, so each group is already ascending by id.
     */
    private fun greedyGroups(hashes: LongArray, threshold: Int): List<MutableList<Int>> {
        val groups = ArrayList<MutableList<Int>>()
        val representatives = ArrayList<Long>()
        for (index in hashes.indices) {
            val hash = hashes[index]
            val matches = ArrayList<Int>()
            for (group in representatives.indices) {
                if (hamming(representatives[group], hash) <= threshold) matches += group
            }
            if (matches.isEmpty()) {
                groups += mutableListOf(index)
                representatives += hash
                continue
            }
            val target = matches.first()
            // Remove from the back so earlier indices (including `target`) stay valid.
            for (match in matches.size - 1 downTo 1) {
                val from = matches[match]
                groups[target].addAll(groups[from])
                groups.removeAt(from)
                representatives.removeAt(from)
            }
            groups[target] += index
        }
        return groups
    }

    private fun hamming(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)
}
