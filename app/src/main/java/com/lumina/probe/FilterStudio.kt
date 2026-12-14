package com.lumina.probe

import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumina.ui.feedback.LuminaHaptic
import com.lumina.ui.feedback.luminaClickable
import com.lumina.work.AutoEnhanceFilter
import com.lumina.work.CubeLut
import com.lumina.work.EnhanceParams
import com.lumina.work.FilterCatalog
import com.lumina.work.FilterCategory
import com.lumina.work.FilterEntry
import com.lumina.work.FilterPreviewEngine
import com.lumina.work.FilterSelection
import com.lumina.work.StudioRecipe
import com.lumina.work.ToneAdjustments
import com.lumina.work.ToneParam
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * M3-07 滤镜台：主画布实时预览 + 题材分类条 + ⊘ 无滤镜 + 缩略图条（每条 = 源图套该滤镜的真渲染）。
 * 交互参照 2026-11-15 用户给的相册滤镜面板截图；只保留滤镜一档（裁剪/调整/水印等不做）。
 * 预览与缩略图各用一条 [FilterPreviewEngine]（GL 上下文按线程归属）。
 */
@Composable
internal fun FilterStudioOverlay(
    gi: GalleryItem,
    controller: ProbeController,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val metrics = context.resources.displayMetrics
    val screenPx = minOf(metrics.widthPixels, metrics.heightPixels)

    val previewEngine = remember {
        FilterPreviewEngine(context, screenPx) { android.util.Log.i("Lumina.Filter", "preview $it") }
    }
    val thumbEngine = remember {
        FilterPreviewEngine(context, THUMB_PX) { android.util.Log.i("Lumina.Filter", "thumb $it") }
    }
    DisposableEffect(Unit) {
        onDispose {
            previewEngine.close()
            thumbEngine.close()
        }
    }

    var catalog by remember { mutableStateOf<List<FilterEntry>>(emptyList()) }
    var category by remember { mutableStateOf<FilterCategory?>(null) }
    var selection by remember { mutableStateOf<FilterSelection?>(null) }
    var enhanceParams by remember { mutableStateOf<EnhanceParams?>(null) }
    var enhanceEnabled by remember { mutableStateOf(false) }
    var enhanceStrength by remember { mutableStateOf(0.85f) }
    var tone by remember { mutableStateOf(ToneAdjustments.IDENTITY) }
    var toneMode by remember { mutableStateOf(false) }
    var activeToneParam by remember { mutableStateOf(ToneParam.EXPOSURE) }
    var peekingOriginal by remember { mutableStateOf(false) }
    var source by remember { mutableStateOf<Bitmap?>(null) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val thumbs = remember { mutableStateMapOf<String, Bitmap>() }
    val lutCache = remember { mutableMapOf<String, CubeLut>() }
    val srcFile = remember(gi.relPath) { File(context.filesDir, gi.relPath) }
    var importing by remember { mutableStateOf(false) }
    val hasAnyEdit = selection != null || (enhanceEnabled && enhanceParams != null) || !tone.isIdentity
    val canSave = hasAnyEdit && !saving && !loading && source != null
    val selectedTargets = remember(gi.relPath) { controller.selectedGalleryRelPaths() }
    val batchTargets = remember(selectedTargets, gi.relPath) {
        if (selectedTargets.size > 1) {
            if (gi.relPath in selectedTargets) selectedTargets else selectedTargets + gi.relPath
        } else {
            emptyList()
        }
    }

    val lutPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null && !importing) {
            scope.launch {
                importing = true
                try {
                    message = "正在导入 LUT…"
                    val displayName = queryDisplayName(context, uri)
                    val bytes = withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        }.getOrNull()
                    }
                    if (bytes == null) {
                        message = "导入失败：读不到文件"
                        return@launch
                    }
                    when (val result = controller.importLut(displayName, bytes)) {
                        is LutImportOutcome.Failed -> message = "导入失败：${result.reason}"
                        is LutImportOutcome.Ok -> {
                            val entry = result.entry
                            catalog = controller.filterCatalog()
                            category = FilterCategory.IMPORTED
                            val lut = controller.filterLut(entry)
                            if (lut != null) {
                                lutCache[entry.id] = lut
                                runCatching { thumbEngine.render(lut, 1f) }.getOrNull()
                                    ?.let { thumbs[entry.id] = it }
                                selection = FilterSelection(entry, 1f)
                                message = "已导入 ${entry.name}（${lut.size}³）"
                            } else {
                                message = "已导入 ${entry.name}，但读取失败"
                            }
                        }
                    }
                } finally {
                    importing = false
                }
            }
        }
    }

    // 开屏：源图 → 目录 → AI 建议默认选中 → 缩略图逐支补渲
    LaunchedEffect(gi.relPath) {
        loading = true
        val src = previewEngine.load(srcFile)
        source = src
        preview = src
        catalog = controller.filterCatalog()
        controller.suggestedFilterEntry(gi.name)?.let { selection = FilterSelection(it, 1f) }
        thumbEngine.load(srcFile)
        loading = false
        message = if (src == null) "这张解不出图（NEF？先出 JPEG 再套滤镜）" else ""
        catalog.forEach { e ->
            if (thumbs.containsKey(e.id)) return@forEach
            val lut = runCatching { controller.filterLut(e) }.getOrNull() ?: return@forEach
            lutCache[e.id] = lut
            val bmp = thumbEngine.render(lut, 1f) ?: return@forEach
            thumbs[e.id] = bmp
        }
    }

    // 换滤镜 / 开关增强 / 手动调色 / 拖强度：重渲染主画布（LaunchedEffect 随参数变化取消，拖动时只跑最后一帧）
    LaunchedEffect(selection, enhanceEnabled, enhanceStrength, enhanceParams, tone) {
        val sel = selection
        val activeEnhance = if (enhanceEnabled) enhanceParams else null
        if (sel == null && activeEnhance == null && tone.isIdentity) {
            preview = source
            return@LaunchedEffect
        }
        delay(40)
        val lut = if (sel != null) {
            lutCache[sel.entry.id]
                ?: controller.filterLut(sel.entry)?.also { lutCache[sel.entry.id] = it }
                ?: run {
                    message = "这个滤镜读不出来（${sel.entry.name}）"
                    return@LaunchedEffect
                }
        } else {
            null
        }
        val out = previewEngine.render(
            lut = lut,
            strength = sel?.strength ?: 1f,
            enhance = activeEnhance,
            enhanceStrength = enhanceStrength,
            tone = tone,
        )
        if (out != null) preview = out
    }

    fun toggleAutoEnhance() {
        val src = source ?: return
        if (enhanceEnabled) {
            enhanceEnabled = false
            if (message.startsWith("智能增强")) message = ""
            return
        }
        val cached = enhanceParams
        if (cached != null) {
            enhanceEnabled = true
            message = "智能增强：${cached.summary()}"
            return
        }
        scope.launch {
            val analyzed = withContext(Dispatchers.Default) { AutoEnhanceFilter.analyzeBitmap(src) }
            enhanceParams = analyzed
            enhanceEnabled = true
            message = "智能增强：${analyzed.summary()}"
        }
    }

    fun currentRecipe(): StudioRecipe = StudioRecipe(
        selection = selection,
        enhanceEnabled = enhanceEnabled && enhanceParams != null,
        enhanceStrength = enhanceStrength,
        tone = tone.clamped(),
    )

    fun save() {
        val sel = selection
        val activeEnhance = if (enhanceEnabled) enhanceParams else null
        if (sel == null && activeEnhance == null && tone.isIdentity) return
        // 源图解不出来（NEF / 坏档）时不放行保存——渲染必然失败，别让用户等一圈
        if (saving || loading || source == null) return
        saving = true
        message = ""
        scope.launch {
            val rel = controller.saveFilterWork(
                masterRelPath = gi.relPath,
                selection = sel,
                enhance = activeEnhance,
                enhanceStrength = enhanceStrength,
                tone = tone,
            )
            saving = false
            message = if (rel != null) {
                "已保存：${currentRecipe().summary()}"
            } else {
                "保存失败，详见日志"
            }
        }
    }

    fun batchApply() {
        val recipe = currentRecipe()
        if (recipe.isEmpty || batchTargets.isEmpty() || saving || loading || source == null) return
        saving = true
        message = "批量应用中 0 / ${batchTargets.size}…"
        scope.launch {
            val (ok, skipped) = controller.batchApplyStudioRecipe(batchTargets, recipe) { done, total ->
                message = "批量应用中 $done / $total…"
            }
            saving = false
            message = if (skipped > 0) {
                "批量完成：$ok 张成功 · $skipped 张跳过"
            } else {
                "批量完成：$ok 张已保存"
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FilmBackground)
            // 盖住整个查看器：没有指针目标时，点击/拖动会漏到下面的 pager（会换照片）
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "✕",
                    fontSize = 19.sp, color = InkTeal, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .luminaClickable(pressScale = 0.9f, haptic = LuminaHaptic.Tick) { onClose() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
                Spacer(Modifier.size(4.dp))
                Text(
                    gi.name,
                    fontSize = 12.5.sp, color = CreamFaint,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (batchTargets.isNotEmpty()) {
                    Text(
                        "批量(${batchTargets.size})",
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        color = if (!canSave) CreamFaint else InkTeal,
                        modifier = Modifier
                            .luminaClickable(
                                enabled = canSave,
                                pressScale = 0.94f,
                                haptic = LuminaHaptic.Tap,
                            ) { batchApply() }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                    )
                }
                Text(
                    if (saving) "处理中…" else "保存",
                    fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold,
                    color = if (!canSave) CreamFaint else Accent,
                    modifier = Modifier
                        .luminaClickable(
                            enabled = canSave,
                            pressScale = 0.94f,
                            haptic = LuminaHaptic.Tap,
                        ) { save() }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .pointerInput(hasAnyEdit) {
                        detectTapGestures(
                            onPress = {
                                if (hasAnyEdit) {
                                    peekingOriginal = true
                                    tryAwaitRelease()
                                    peekingOriginal = false
                                }
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                val bmp = if (peekingOriginal) source ?: preview else preview
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = gi.name,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                    )
                }
                if (peekingOriginal) {
                    Text(
                        "原图对比",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = AccentDeep,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(start = 18.dp, top = 8.dp)
                            .background(PillActive.copy(alpha = 0.9f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                if (bmp == null || loading) {
                    CircularProgressIndicator(
                        color = InkTeal, trackColor = DividerCream,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }

            if (message.isNotBlank()) {
                Text(
                    message,
                    fontSize = 11.sp, color = SageText,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardBg, RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
                    .navigationBarsPadding(),
            ) {
                Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(38.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(DividerCream))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // ⊘ 清除：回到原图（同时关闭滤镜、智能增强与手动调色）
                    CategoryChip(
                        label = "⊘",
                        active = !hasAnyEdit,
                        onClick = {
                            selection = null
                            enhanceEnabled = false
                            tone = ToneAdjustments.IDENTITY
                            if (message.startsWith("智能增强")) message = ""
                        },
                    )
                    // ✦ 一键本地智能增强（可单独用，也可叠在任意调色/LUT 之前）
                    CategoryChip(
                        label = "✦ 增强",
                        active = enhanceEnabled,
                        onClick = { toggleAutoEnhance() },
                    )
                    // 调色 / 滤镜模式切换
                    CategoryChip(
                        label = if (tone.isIdentity) "调色" else "调色·",
                        active = toneMode,
                        onClick = { toneMode = !toneMode },
                    )
                    if (!toneMode) {
                        CategoryChip(
                            label = FilterCatalog.ALL_LABEL,
                            active = category == null,
                            onClick = { category = null },
                        )
                        FilterCategory.entries.forEach { cat ->
                            if (FilterCatalog.inCategory(catalog, cat).isEmpty()) return@forEach
                            CategoryChip(
                                label = cat.label,
                                active = category == cat,
                                onClick = { category = cat },
                            )
                        }
                        CategoryChip(
                            label = if (importing) "导入中…" else "＋ 导入",
                            active = false,
                            onClick = { if (!importing) lutPicker.launch(arrayOf("*/*")) },
                        )
                    }
                }
                if (toneMode) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ToneParam.entries.forEach { param ->
                            val modified = tone.isModified(param)
                            CategoryChip(
                                label = if (modified) "${param.label}·" else param.label,
                                active = activeToneParam == param,
                                onClick = { activeToneParam = param },
                            )
                        }
                        if (!tone.isIdentity) {
                            CategoryChip(
                                label = "重置调色",
                                active = false,
                                onClick = { tone = ToneAdjustments.IDENTITY },
                            )
                        }
                    }
                    val currentVal = tone.valueOf(activeToneParam)
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(activeToneParam.label, fontSize = 11.sp, color = Accent)
                        Slider(
                            value = currentVal,
                            onValueChange = { v -> tone = tone.withValue(activeToneParam, v) },
                            valueRange = activeToneParam.min..activeToneParam.max,
                            colors = SliderDefaults.colors(
                                thumbColor = Accent,
                                activeTrackColor = Accent,
                                inactiveTrackColor = DividerCream,
                            ),
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                        )
                        Text(
                            activeToneParam.formatValue(currentVal),
                            fontSize = 11.sp, color = InkTeal,
                            modifier = Modifier
                                .widthIn(min = 38.dp)
                                .luminaClickable(pressScale = 0.9f, haptic = LuminaHaptic.Tick) {
                                    tone = tone.withValue(activeToneParam, 0f)
                                },
                        )
                    }
                } else {
                    val visible = FilterCatalog.inCategory(catalog, category)
                    if (visible.isEmpty()) {
                        Text(
                            "「我的导入」还没有内容：点上方「＋ 导入」选一支 .cube",
                            fontSize = 11.sp, color = CreamFaint,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    } else {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(visible, key = { it.id }) { e ->
                                FilterThumb(
                                    entry = e,
                                    bitmap = thumbs[e.id],
                                    active = selection?.entry?.id == e.id,
                                    // 换滤镜沿用当前强度：强度是滤镜的参数，不该每换一支就跳回 100%
                                    onClick = { selection = FilterSelection(e, selection?.rawStrength ?: 1f) },
                                )
                            }
                        }
                    }
                }
                if (enhanceEnabled) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("增强", fontSize = 11.sp, color = Accent)
                        Slider(
                            value = enhanceStrength,
                            onValueChange = { v -> enhanceStrength = v },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = Accent,
                                activeTrackColor = Accent,
                                inactiveTrackColor = DividerCream,
                            ),
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                        )
                        Text(
                            "${(enhanceStrength * 100).toInt()}%",
                            fontSize = 11.sp, color = InkTeal,
                            modifier = Modifier.widthIn(min = 34.dp),
                        )
                    }
                }
                val sel = selection
                if (!toneMode && sel != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(if (enhanceEnabled) "滤镜" else "强度", fontSize = 11.sp, color = SageText)
                        Slider(
                            value = sel.strength,
                            onValueChange = { v -> selection = sel.copy(rawStrength = v) },
                            valueRange = 0f..1f,
                            colors = SliderDefaults.colors(
                                thumbColor = Accent,
                                activeTrackColor = Accent,
                                inactiveTrackColor = DividerCream,
                            ),
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                        )
                        Text(
                            "${sel.percent}%",
                            fontSize = 11.sp, color = InkTeal,
                            modifier = Modifier.widthIn(min = 34.dp),
                        )
                    }
                    if (!sel.entry.isBuiltin) {
                        Text(
                            "删除这支 LUT",
                            fontSize = 10.sp, color = WarnBrown,
                            modifier = Modifier
                                .padding(horizontal = 18.dp, vertical = 4.dp)
                                .luminaClickable(
                                    pressScale = 0.92f,
                                    haptic = LuminaHaptic.Tick,
                                ) {
                                    if (!importing) scope.launch {
                                        importing = true
                                        try {
                                            val removed = controller.deleteLut(sel.entry)
                                            catalog = controller.filterCatalog()
                                            if (selection?.entry?.id == sel.entry.id) selection = null
                                            thumbs.remove(sel.entry.id)
                                            lutCache.remove(sel.entry.id)
                                            message = if (removed) {
                                                "已删除 ${sel.entry.name}"
                                            } else {
                                                "删除失败（文件或库记录不存在）"
                                            }
                                        } finally {
                                            importing = false
                                        }
                                    }
                                },
                        )
                    }
                } else if (!hasAnyEdit && !toneMode) {
                    Text(
                        "点「✦ 增强」一键优化，或切「调色」/ 挑一支滤镜；长按预览可对比原图",
                        fontSize = 11.sp, color = CreamFaint,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

/** 分类条胶囊（「全部」与题材 Tab 共用）。 */
@Composable
private fun CategoryChip(label: String, active: Boolean, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 12.sp,
        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        color = if (active) AccentDeep else SageText,
        modifier = Modifier
            .luminaClickable(
                pressScale = 0.92f,
                haptic = LuminaHaptic.Tick,
                shape = RoundedCornerShape(14.dp),
            ) { onClick() }
            .background(if (active) PillActive else Color.Transparent, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 7.dp),
    )
}

/** 缩略图格：图 = 源图套该滤镜，名称压在底部黑角里（对齐截图）。 */
@Composable
private fun FilterThumb(entry: FilterEntry, bitmap: Bitmap?, active: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .size(THUMB_DP.dp)
            .luminaClickable(
                pressScale = 0.96f,
                haptic = LuminaHaptic.Tap,
                shape = shape,
            ) { onClick() }
            .clip(shape)
            .background(PillActive)
            .border(2.dp, if (active) Accent else Color.Transparent, shape),
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = entry.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = DividerCream, modifier = Modifier.size(16.dp))
            }
        }
        Text(
            entry.name,
            fontSize = 9.sp,
            color = if (active) AccentDeep else InkTeal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, ThumbScrim)))
                .padding(horizontal = 6.dp, vertical = 5.dp),
        )
    }
}

/** 缩略图解码目标边：3x 屏上 78dp ≈ 234px，取 240。 */
private const val THUMB_PX = 240
private const val THUMB_DP = 78

/** SAF 显示名；拿不到就退回 URI 末段。 */
private fun queryDisplayName(context: android.content.Context, uri: Uri): String {
    var name: String? = null
    runCatching {
        context.contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) name = cursor.getString(index)
                }
            }
    }
    return name?.takeIf { it.isNotBlank() }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "imported.cube"
}
