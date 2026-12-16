package com.lumina.probe

import android.app.Activity
import android.os.Bundle
import android.view.WindowManager
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.lumina.ui.feedback.LuminaCheck
import com.lumina.ui.feedback.LuminaHaptic
import com.lumina.ui.feedback.LuminaSwitch
import com.lumina.ui.feedback.LuminaUiPrefs
import com.lumina.ui.feedback.luminaClickable
import com.lumina.ui.theme.LuminaTheme
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lumina.ptp.CameraObject
import com.lumina.work.PosterLayout
import com.lumina.work.ZinePosterRenderer
import java.time.LocalDate

/**
 * M1 相机页（工单 03）：M0 探针升级为双 Tab（相机/图库）。
 * 相机页支持逐张勾选 + 全选本日/清空 + 底部"导出 N 个" + 队列状态行。
 * 图库（工单 04）此版仅占位。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        LuminaUiPrefs.init(this)
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = FilmBackground.toArgb()
        window.navigationBarColor = FilmBackground.toArgb()
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        var state by mutableStateOf(ProbeUiState("未连接 · 请插入相机"))
        val controller = ProbeController(this) { next ->
            Log.i("Lumina.UI", "onState: conn='${next.connectionText.take(40)}' " +
                "cameraItems=${next.cameraItems.size} checked=${next.checkedNames.size} " +
                "engineReady=${next.engineReady} gallery=${next.galleryItems.size}")
            state = next
        }
        setContent {
            LuminaTheme {
                Surface(color = FilmBackground) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AppScaffold(state, controller)
                    }
                }
            }
        }
    }
}

// ── 黑金 token（v3，2026-11-14）：近黑画布 / 炭黑卡 / 尼康金 ──
val FilmBackground = Color(0xFF0D0E0C)
val InkTeal = Color(0xFFF3E7C8)
val SageText = Color(0xFFBDB39C)
val CreamFaint = Color(0xFF8A8273)
val DividerCream = Color(0xFF2C2820)
val PillActive = Color(0xFF2A2315)
val WarnBrown = Color(0xFFE08A5B)
val Accent = Color(0xFFC9A24B)
val AccentDeep = Color(0xFFE4C77E)
val CardBg = Color(0xFF171814)
val Lightbox = Color(0xFF201F19)
/** 缩略图名称压角用的遮罩（0xD9 = 85% 黑） */
val ThumbScrim = Color(0xD9000000)

/** JPEG 判定（Master 图库/Pass 入队/收尾覆盖三处口径统一；GLOSSARY 惯例：仅此一处判断）。 */
internal fun isJpegName(name: String): Boolean {
    val up = name.uppercase()
    return up.endsWith(".JPG") || up.endsWith(".JPEG")
}

// Tab key 与显示名分离（key 稳定，显示名随便改；07 号教训再延伸——切换在 key 上做）
const val TAB_CAMERA = "camera"
const val TAB_GALLERY = "gallery"
const val TAB_RECIPE = "recipe"
const val TAB_SETTINGS = "settings"
const val LABEL_CAMERA = "相机"
const val LABEL_GALLERY = "图库"
const val LABEL_RECIPE = "配方"
const val LABEL_SETTINGS = "设置"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScaffold(state: ProbeUiState, controller: ProbeController) {
    var tab by rememberSaveable { mutableStateOf(TAB_CAMERA) }
    // 运行弹层（半屏）；浮标在弹层收起时可见
    var runSheetOpen by rememberSaveable { mutableStateOf(false) }

    // M5 无线相机：参数/快门直接做进相机页；权限在首次连接时申请。
    val ctx = LocalContext.current
    val remotePermissions = remember {
        buildList {
            add(Manifest.permission.BLUETOOTH_SCAN)
            add(Manifest.permission.BLUETOOTH_CONNECT)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.NEARBY_WIFI_DEVICES)
        }.toTypedArray()
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        if (result.values.all { it }) {
            controller.remotePrimaryAction()
        } else {
            Toast.makeText(ctx, "无线相机需要蓝牙/附近设备权限", Toast.LENGTH_LONG).show()
        }
    }
    val connectWireless: () -> Unit = {
        when {
            Build.VERSION.SDK_INT < 31 -> Toast.makeText(
                ctx, "无线相机需要 Android 12 及以上", Toast.LENGTH_LONG,
            ).show()
            else -> {
                val missing = remotePermissions.filter {
                    ctx.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
                }
                if (missing.isEmpty()) {
                    controller.remotePrimaryAction()
                } else {
                    permissionLauncher.launch(missing.toTypedArray())
                }
            }
        }
    }
    // 相机页的无线卡片需要初始化状态（读已保存的 SSID）
    LaunchedEffect(Unit) { controller.openRemote() }

    Column(Modifier.fillMaxSize().background(FilmBackground).statusBarsPadding()) {
        // 补跑横幅：占位在主列里，不压标题
        state.catchupBanner?.let { banner ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .luminaClickable(pressScale = 0.99f, haptic = LuminaHaptic.Tick) { controller.runCatchUp() }
                    .background(PillActive)
                    .padding(horizontal = 20.dp, vertical = 9.dp),
            ) {
                Text(banner, fontSize = 12.5.sp, color = AccentDeep, fontWeight = FontWeight.SemiBold)
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
        ) {
            if (tab != TAB_GALLERY && tab != TAB_SETTINGS) {
                Text(
                    tabTitle(tab),
                    fontFamily = FontFamily.Serif,
                    fontSize = 27.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = InkTeal,
                    modifier = Modifier.padding(top = 14.dp, bottom = 4.dp),
                )
            }
            when (tab) {
                TAB_CAMERA -> CameraPage(Modifier.weight(1f), state, controller, onWirelessConnect = connectWireless)
                TAB_GALLERY -> GalleryPage(Modifier.weight(1f), state, controller,
                    onGoRecipe = { tab = TAB_RECIPE; controller.loadCards() })
                TAB_RECIPE -> RecipePage(Modifier.weight(1f), state, controller,
                    onRunStarted = { runSheetOpen = true },
                    onOpenSettings = { tab = TAB_SETTINGS; controller.loadSettings() })
                else -> SettingsPage(Modifier.weight(1f), state, controller)
            }
        }
        // 执行中/待保存：贴在 Tab 栏上方的状态条
        state.cardRun?.let { run ->
            if (!runSheetOpen) RunFloatingChip(run, onOpen = { runSheetOpen = true })
        }
        LuminaTabBar(tab) { next ->
            tab = next
            when (next) {
                TAB_CAMERA -> controller.emitCameraUiRefresh()
                TAB_GALLERY -> controller.loadGallery()
                TAB_RECIPE -> controller.loadCards()
                TAB_SETTINGS -> controller.loadSettings()
            }
        }
    }
    // 半屏执行/收尾弹层（数据源 = state.cardRun；任何 Tab 打开都看得见）
    state.cardRun?.let { run ->
        if (runSheetOpen) {
            ModalBottomSheet(
                onDismissRequest = { runSheetOpen = false },
                containerColor = CardBg,
            ) {
                CardRunSheetBody(state, run, controller)
            }
        }
    }
}

private fun tabTitle(key: String): String = when (key) {
    TAB_CAMERA -> "相机"
    TAB_GALLERY -> "图库"
    TAB_RECIPE -> "配方"
    else -> "设置"
}

/** 底部四标签：白底、细线、绿色指示；主操作永远落在下半屏。 */
@Composable
private fun LuminaTabBar(current: String, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().background(CardBg)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(DividerCream))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(
                TAB_CAMERA to LABEL_CAMERA,
                TAB_GALLERY to LABEL_GALLERY,
                TAB_RECIPE to LABEL_RECIPE,
                TAB_SETTINGS to LABEL_SETTINGS,
            ).forEach { (key, label) ->
                val active = key == current
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .luminaClickable(pressScale = 0.9f, haptic = LuminaHaptic.Tick) { onSelect(key) }
                        .padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    TabIcon(key, active)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        label,
                        fontSize = 10.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) Accent else CreamFaint,
                    )
                }
            }
        }
    }
}

/** 四个手绘图标（不引 icons-extended，保持包体小）。 */
@Composable
private fun TabIcon(kind: String, active: Boolean) {
    val color = if (active) Accent else CreamFaint
    Canvas(Modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val sw = 1.8.dp.toPx()
        val stroke = Stroke(width = sw, cap = StrokeCap.Round)
        when (kind) {
            TAB_CAMERA -> {
                drawRoundRect(color, Offset(w * 0.08f, h * 0.28f), Size(w * 0.84f, h * 0.58f), CornerRadius(w * 0.13f), style = stroke)
                drawCircle(color, radius = w * 0.15f, center = Offset(w * 0.5f, h * 0.57f), style = stroke)
                drawLine(color, Offset(w * 0.3f, h * 0.28f), Offset(w * 0.38f, h * 0.16f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.38f, h * 0.16f), Offset(w * 0.62f, h * 0.16f), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.62f, h * 0.16f), Offset(w * 0.7f, h * 0.28f), strokeWidth = sw, cap = StrokeCap.Round)
            }
            TAB_GALLERY -> {
                val s = w * 0.34f
                val g = w * 0.10f
                listOf(0f to 0f, 1f to 0f, 0f to 1f, 1f to 1f).forEach { (cx, cy) ->
                    drawRoundRect(color, Offset(w * 0.12f + cx * (s + g), h * 0.12f + cy * (s + g)), Size(s, s), CornerRadius(w * 0.06f), style = stroke)
                }
            }
            TAB_RECIPE -> {
                for (i in 0..2) {
                    val y = h * (0.24f + i * 0.22f)
                    drawLine(color, Offset(w * 0.18f, y), Offset(w * 0.5f, y + h * 0.14f), strokeWidth = sw, cap = StrokeCap.Round)
                    drawLine(color, Offset(w * 0.5f, y + h * 0.14f), Offset(w * 0.82f, y), strokeWidth = sw, cap = StrokeCap.Round)
                }
            }
            else -> {
                drawCircle(color, radius = w * 0.17f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                for (i in 0 until 8) {
                    val a = Math.PI * 2 * i / 8
                    val cx = w * 0.5f
                    val cy = h * 0.5f
                    drawLine(
                        color,
                        Offset(cx + (w * 0.27f) * Math.cos(a).toFloat(), cy + (h * 0.27f) * Math.sin(a).toFloat()),
                        Offset(cx + (w * 0.38f) * Math.cos(a).toFloat(), cy + (h * 0.38f) * Math.sin(a).toFloat()),
                        strokeWidth = sw, cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}

/** 全局浮标：执行进行中 → 深绿条；收尾待保存 → 同位提示。 */
@Composable
private fun RunFloatingChip(run: CardRunUi, onOpen: () -> Unit) {
    val total = run.targets.size
    val inFlight = if (run.phase == CardRunPhase.RUNNING && run.currentItem != null) 1 else 0
    val i = run.doneOk + run.doneFail + inFlight
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .luminaClickable(pressScale = 0.99f, haptic = LuminaHaptic.Tick) { onOpen() }
            .background(AccentDeep)
            .padding(horizontal = 20.dp, vertical = 10.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (run.phase == CardRunPhase.RUNNING) "⏳ ${run.cardName}（$i/$total）"
                    else "✓ ${run.cardName} 完成 · 待保存 · 点此继续",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = CardBg,
                )
            }
            if (run.phase == CardRunPhase.RUNNING && total > 0) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { i.toFloat() / total },
                    modifier = Modifier.fillMaxWidth(),
                    color = CardBg,
                    trackColor = Accent.copy(alpha = 0.35f),
                )
            }
        }
    }
}

/** 半屏弹层内容：RUNNING → 执行视图；AWAIT_SAVE → 保存收尾视图。 */
@Composable
private fun CardRunSheetBody(state: ProbeUiState, run: CardRunUi, controller: ProbeController) {
    if (run.phase == CardRunPhase.RUNNING) {
        RunSheetView(run, controller)
    } else {
        SaveSheetView(run, controller)
    }
}

/** 执行视图：整体进度 + 逐张结果清单 + 取消。收起弹层后由顶部浮标接管进度。 */
@Composable
private fun RunSheetView(run: CardRunUi, controller: ProbeController) {
    val total = run.targets.size
    val done = run.doneOk + run.doneFail
    Column(modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 20.dp)) {
        Text("正在处理 · ${run.cardName}", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = InkTeal)
        Spacer(Modifier.height(4.dp))
        Text(
            if (run.cancelRequested) "已请求取消：在途的这一张跑完即停，未处理项留队列（补跑横幅会接管）"
            else "可先收起去干别的，执行在后台继续（顶部浮标可见）",
            fontSize = 12.sp, color = SageText,
        )
        Spacer(Modifier.height(10.dp))
        LinearProgressIndicator(
            progress = { if (total > 0) done.toFloat() / total else 0f },
            modifier = Modifier.fillMaxWidth(),
            color = InkTeal, trackColor = DividerCream,
        )
        Text("$done/$total", fontSize = 11.sp, color = CreamFaint, modifier = Modifier.padding(top = 4.dp))
        Spacer(Modifier.height(10.dp))
        Column(
            modifier = Modifier
                .heightIn(max = 300.dp)
                .verticalScroll(rememberScrollState())
                .fillMaxWidth(),
        ) {
            run.targets.forEach { name ->
                val st = run.itemStatus[name]
                val current = run.currentItem == name
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        when {
                            st == com.lumina.probe.ItemOutcome.OK -> "✓"
                            st == com.lumina.probe.ItemOutcome.FAIL -> "✗"
                            current -> "⏳"
                            else -> "·"
                        },
                        fontSize = 13.sp,
                        color = when {
                            st == com.lumina.probe.ItemOutcome.OK -> SageText
                            st == com.lumina.probe.ItemOutcome.FAIL -> WarnBrown
                            else -> CreamFaint
                        },
                        modifier = Modifier.width(24.dp),
                    )
                    Text(
                        name,
                        fontSize = 13.sp,
                        color = if (current) InkTeal else SageText,
                        fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        PillButton(
            label = if (run.cancelRequested) "已请求取消…" else "取消执行",
            filled = false,
            danger = true,
            enabled = !run.cancelRequested,
        ) { controller.cancelCardRun() }
    }
}

/** 保存收尾视图（对标 Snapseed「保存 / 保存副本」双分支）：另存 Work（推荐）或覆盖 Master。 */
@Composable
private fun SaveSheetView(run: CardRunUi, controller: ProbeController) {
    var saveMode by remember { mutableStateOf<SaveMode?>(null) }
    Column(modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 20.dp)) {
        Text("${run.cardName}", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = InkTeal)
        Spacer(Modifier.height(6.dp))
        Text(
            "成功 ${run.doneOk} · 失败 ${run.doneFail}　成片已暂存为 Work 预览",
            fontSize = 13.sp, color = SageText,
        )
        Spacer(Modifier.height(14.dp))
        Text("保存方式", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkTeal)
        Spacer(Modifier.height(6.dp))
        SaveOptionRow(
            title = "另存副本（推荐）",
            desc = "Master 保留不动；Work 成片入库，与 Master 并存",
            tag = "无损", tagColor = SageText,
            selected = saveMode == SaveMode.COPY_WORK,
        ) { saveMode = SaveMode.COPY_WORK }
        SaveOptionRow(
            title = "覆盖 Master（原 JPEG）",
            desc = "把 Work 成片写入 Master 位置；不可恢复（仅 JPEG，NEF 会跳过）",
            tag = "谨慎", tagColor = WarnBrown,
            selected = saveMode == SaveMode.OVERWRITE,
        ) { saveMode = SaveMode.OVERWRITE }
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "暂不保存",
                fontSize = 14.sp, color = SageText, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .luminaClickable(haptic = LuminaHaptic.Tap) { controller.dismissCardRun() }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
            Spacer(Modifier.weight(1f))
            val picked = saveMode
            PillButton(
                label = if (picked == SaveMode.OVERWRITE) "确认覆盖 ${run.doneOk} 张" else "保存 ${run.doneOk} 张",
                filled = true,
                enabled = picked != null,
            ) { picked?.let { controller.finalizeCardRun(it) } }
        }
    }
}

/** 收尾的两个单选项行（圆点单选 + 右侧意图标签）。 */
@Composable
private fun SaveOptionRow(
    title: String,
    desc: String,
    tag: String,
    tagColor: Color,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .luminaClickable(pressScale = 0.985f, haptic = LuminaHaptic.Tap) { onSelect() }
            .background(if (selected) PillActive else DividerCream.copy(alpha = 0.4f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(18.dp)) {
            if (selected) Text("●", fontSize = 13.sp, color = InkTeal)
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkTeal)
            Text(desc, fontSize = 11.5.sp, color = SageText)
        }
        Text(tag, fontSize = 11.sp, color = tagColor, modifier = Modifier.padding(start = 8.dp))
    }
}

/** 药丸按钮（执行/收尾 CTA 用）。 */
@Composable
internal fun PillButton(
    label: String,
    filled: Boolean,
    enabled: Boolean = true,
    danger: Boolean = false,
    onClick: () -> Unit,
) {
    val bg = when {
        !enabled -> DividerCream
        danger -> PillActive
        filled -> Accent
        else -> PillActive
    }
    val fg = when {
        !enabled -> CreamFaint
        danger -> WarnBrown
        filled -> CardBg
        else -> AccentDeep
    }
    Box(
        modifier = Modifier
            .defaultMinSize(minHeight = 48.dp)
            .luminaClickable(
                enabled = enabled,
                pressScale = if (filled) 0.94f else 0.96f,
                haptic = LuminaHaptic.Tap,
                magnetic = filled && enabled,
                shape = RoundedCornerShape(22.dp),
                rippleColor = if (filled) CardBg else AccentDeep,
            ) { onClick() }
            .background(bg, RoundedCornerShape(22.dp))
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = fg)
    }
}

/** 小号选择药丸（构图/参考图模式三选一）。 */
@Composable
private fun ChoicePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .luminaClickable(
                pressScale = 0.9f,
                haptic = LuminaHaptic.Tick,
                magnetic = true,
                shape = RoundedCornerShape(999.dp),
                rippleColor = if (selected) CardBg else AccentDeep,
            ) { onClick() }
            .background(if (selected) Accent else PillActive, RoundedCornerShape(999.dp))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) CardBg else AccentDeep,
        )
    }
}

@Composable
private fun GalleryPage(
    modifier: Modifier = Modifier,
    state: ProbeUiState,
    controller: ProbeController,
    onGoRecipe: () -> Unit = {},
) {
    // 查看/多选状态放函数体层：查看器覆盖层在 Column 收口后仍要能给整页上盖
    var viewerStart by remember { mutableStateOf<Int?>(null) }
    var viewFeed by remember { mutableStateOf(false) }
    var stackRawPairs by remember { mutableStateOf(false) }
    val hasBothRawAndJpg = remember(state.galleryItems) {
        state.galleryItems.any { isJpegName(it.name) } && state.galleryItems.any { !isJpegName(it.name) }
    }
    val visibleCells = remember(state.galleryItems, stackRawPairs) {
        if (stackRawPairs) GalleryStack.stack(state.galleryItems)
        else state.galleryItems.map { StackedGalleryItem(it) }
    }
    // M3-06：多选删除待确认清单（查看器有自己的同款弹窗）
    var deleteTargets by remember { mutableStateOf<List<GalleryItem>>(emptyList()) }
    val albumLauncher = rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri: android.net.Uri? -> uri?.let { controller.importFromAlbum(it) } }
    Column(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    "图库",
                    fontFamily = FontFamily.Serif,
                    fontSize = 27.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = InkTeal,
                    modifier = Modifier.padding(top = 14.dp),
                )
                Text(
                    if (state.galleryItems.isEmpty()) "还没有照片"
                    else "${state.galleryItems.maxOfOrNull { it.dateKey } ?: ""} · 共 ${state.galleryItems.size} 张",
                    fontSize = 11.5.sp, color = CreamFaint,
                    modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
                )
            }
            RoundIcon("↥") {
                albumLauncher.launch(
                    androidx.activity.result.PickVisualMediaRequest(
                        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly,
                    ),
                )
            }
            Spacer(Modifier.width(6.dp))
            RoundIcon("↯") { controller.loadSmartFeed(); viewFeed = !viewFeed }
        }
        if (state.galleryLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(),
                color = InkTeal, trackColor = DividerCream)
            Text("图库加载中…", fontSize = 12.sp, color = SageText,
                modifier = Modifier.padding(top = 4.dp))
        }
        if (state.galleryStatus.isNotBlank() || state.canUndoSmartSelect) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.galleryStatus.isNotBlank()) {
                    Text(
                        state.galleryStatus,
                        fontSize = 12.sp,
                        color = CreamFaint,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (state.canUndoSmartSelect) {
                    Text(
                        "撤销选片",
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Accent,
                        modifier = Modifier
                            .luminaClickable(pressScale = 0.92f, haptic = LuminaHaptic.Tick) {
                                controller.undoSmartSelect()
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (state.galleryItems.isEmpty()) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Master 图库还没有内容", fontSize = 16.sp, color = SageText)
                Spacer(Modifier.height(4.dp))
                Text("先切到相机 Tab 勾选并导出", fontSize = 12.sp, color = CreamFaint)
            }
            return@Column
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (viewFeed) "← 返回图库" else "⚡ 智能结果全文",
                fontSize = 12.sp,
                color = AccentDeep,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .luminaClickable(pressScale = 0.94f, haptic = LuminaHaptic.Tick) {
                        controller.loadSmartFeed(); viewFeed = !viewFeed
                    }
                    .background(PillActive, RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
            Modifier.weight(1f).let { Spacer(modifier = it) }
            if (hasBothRawAndJpg) {
                Text(
                    if (stackRawPairs) "✓ 合并RAW" else "合并RAW",
                    fontSize = 11.sp,
                    color = if (stackRawPairs) CardBg else AccentDeep,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .luminaClickable(pressScale = 0.92f, haptic = LuminaHaptic.Tick) {
                            stackRawPairs = !stackRawPairs
                        }
                        .background(if (stackRawPairs) Accent else PillActive, RoundedCornerShape(999.dp))
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                )
            }
            Text(
                "✦ 智能选片",
                fontSize = 11.sp,
                color = AccentDeep,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .luminaClickable(pressScale = 0.92f, haptic = LuminaHaptic.Tick) {
                        controller.smartSelect(selectedOnly = state.passSelectedNames.isNotEmpty())
                    }
                    .background(PillActive, RoundedCornerShape(999.dp))
                    .padding(horizontal = 9.dp, vertical = 5.dp),
            )
            Text(
                "${state.galleryItems.count { isJpegName(it.name) }} JPEG · " +
                    "${state.galleryItems.count { !isJpegName(it.name) }} NEF",
                fontSize = 11.sp, color = CreamFaint,
            )
        }
        if (viewFeed) {
            SmartFeedPage(Modifier.weight(1f), state)
            return@Column
        }
        // M3-01：3 列网格墙（日期=整行头），勾选圈进多选，点格开全屏查看器
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.weight(1f).padding(top = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            visibleCells.groupBy { it.primary.dateKey }.forEach { (dateKey, items) ->
                item(key = "gday-$dateKey", span = { GridItemSpan(3) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            dateKey,
                            fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = Accent,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                        )
                        Text(
                            "  ${items.size} 张",
                            fontSize = 11.sp, color = CreamFaint,
                            modifier = Modifier.padding(bottom = 4.dp),
                        )
                        if (items.any { it.primary.smartCount > 0 }) {
                            Text(
                                "  ⚡",
                                fontSize = 11.sp, color = CreamFaint,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )
                        }
                    }
                }
                items.forEach { stacked ->
                    val gi = stacked.primary
                    item(key = "g-${gi.relPath}") {
                        GalleryCell(
                            gi = gi,
                            rawPlusJpg = stacked.isRawPlusJpg,
                            checked = state.passSelectedNames.contains(gi.name),
                            onCheck = { controller.togglePassSelection(gi.name) },
                            onOpen = {
                                viewerStart = state.galleryItems
                                    .indexOfFirst { it.relPath == gi.relPath }
                                    .takeIf { idx -> idx >= 0 }
                            },
                        )
                    }
                }
            }
        }
        // 多选底部固定操作栏（相册类 App 习惯：选中即起）
        if (!viewFeed && state.passSelectedNames.isNotEmpty()) {
            GallerySelectBar(
                state = state,
                controller = controller,
                onGo = onGoRecipe,
                onDelete = {
                    deleteTargets = state.galleryItems.filter { it.name in state.passSelectedNames }
                },
            )
        }
    } // Column
    deleteTargets.takeIf { it.isNotEmpty() }?.let { targets ->
        ConfirmDeleteMastersDialog(
            items = targets,
            onDismiss = { deleteTargets = emptyList() },
            onConfirm = {
                controller.deleteGalleryItems(targets.map { it.relPath })
                deleteTargets = emptyList()
            },
        )
    }
    viewerStart?.let { start ->
        Dialog(
            onDismissRequest = { viewerStart = null },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
        ) {
            GalleryViewerOverlay(
                state = state,
                startIndex = start,
                controller = controller,
                onClose = { viewerStart = null },
            )
        }
    }
}

/** 圆形图标按钮（图库右上角导入/智能）。 */
@Composable
private fun RoundIcon(icon: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .luminaClickable(
                pressScale = 0.88f,
                haptic = LuminaHaptic.Tick,
                magnetic = true,
                shape = RoundedCornerShape(50),
            ) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .background(CardBg, RoundedCornerShape(50))
                .border(1.dp, DividerCream, RoundedCornerShape(50)),
            contentAlignment = Alignment.Center,
        ) {
            Text(icon, fontSize = 15.sp, color = InkTeal)
        }
    }
}

/** 智能结果全文页（一条 = 一卡一步对一 Master）。 */
@Composable
private fun SmartFeedPage(modifier: Modifier = Modifier, state: ProbeUiState) {
    if (state.smartFeed.isEmpty()) {
        Column(modifier = modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text("还没有智能结果", fontSize = 15.sp, color = SageText)
            Text("先在配方 Tab 执行一张卡", fontSize = 12.sp, color = CreamFaint)
        }
        return
    }
    LazyColumn(modifier = modifier.padding(top = 8.dp)) {
        items(state.smartFeed, key = { "${it.name}|${it.kind}|${it.createdAtMs}" }) { item ->
            Column(
                modifier = Modifier.fillMaxWidth()
                    .background(CardBg)
                    .padding(horizontal = 4.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkTeal)
                    Spacer(Modifier.weight(1f))
                    Text("[${item.kind}]", fontSize = 11.sp, color = CreamFaint)
                }
                Text(item.text, fontSize = 13.sp, color = InkTeal, modifier = Modifier.padding(top = 4.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(DividerCream))
            }
        }
    }
}

/** 图库缩略/查看器的一张图加载态：NEF 走内嵌预览，失败不再无限转圈。 */
private sealed interface ThumbLoad {
    data object Loading : ThumbLoad
    data class Ready(val bitmap: android.graphics.Bitmap) : ThumbLoad
    data object Missing : ThumbLoad
}

/** 网格方格卡：缩略/RAW 占位 + Work/⚡ 徽标 + 勾选圈（M3-01）。 */
@Composable
private fun GalleryCell(
    gi: GalleryItem,
    rawPlusJpg: Boolean = false,
    checked: Boolean,
    onCheck: () -> Unit,
    onOpen: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val isRaw = gi.name.uppercase().let { it.endsWith(".NEF") || it.endsWith(".NRW") }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .luminaClickable(
                pressScale = 0.985f,
                haptic = LuminaHaptic.None,
                pressOverlay = Color.Black.copy(alpha = 0.08f),
            ) { onOpen() }
            .background(CardBg),
    ) {
        val src = gi.workRelPath ?: gi.fallbackRelPath ?: gi.relPath
        val cacheKey = ThumbCache.thumbKey(src)
        val load by produceState<ThumbLoad>(ThumbLoad.Loading, key1 = cacheKey, key2 = gi.workRev) {
            val hit = ThumbCache.get<android.graphics.Bitmap>(cacheKey)
            if (hit != null) {
                value = ThumbLoad.Ready(hit)
                return@produceState
            }
            val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                ThumbDecode.sampledCached(context.cacheDir, java.io.File(context.filesDir, src), target = 256)
            }
            value = if (bmp != null) {
                ThumbCache.put(cacheKey, bmp, bmp.byteCount.toLong())
                ThumbLoad.Ready(bmp)
            } else {
                ThumbLoad.Missing
            }
        }
        when (val state = load) {
            is ThumbLoad.Ready -> Image(
                bitmap = state.bitmap.asImageBitmap(),
                contentDescription = gi.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            ThumbLoad.Loading -> CircularProgressIndicator(
                modifier = Modifier
                    .size(24.dp)
                    .align(Alignment.Center),
                color = InkTeal, trackColor = DividerCream, strokeWidth = 2.dp,
            )
            ThumbLoad.Missing -> Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(if (isRaw) "RAW" else "无法预览", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = InkTeal)
                Text(if (isRaw) "无内嵌预览" else "格式不支持", fontSize = 10.sp, color = SageText)
            }
        }
        // 徽标：Work 成片 / 智能结果（沿用 M2 数据层语义，视觉口径对齐 mockup v3）
        if (gi.workRelPath != null) {
            Text(
                "Work ✓",
                fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                color = FilmBackground,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .background(Accent)
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        if (gi.smartCount > 0) {
            Text(
                "⚡${gi.smartCount}",
                fontSize = 10.sp, color = FilmBackground,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(Color(0xCC1B231C))
                    .padding(horizontal = 3.dp, vertical = 1.dp),
            )
        }
        if (rawPlusJpg) {
            Text(
                "RAW+JPG",
                fontSize = 9.sp, fontWeight = FontWeight.SemiBold,
                color = Accent,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .background(Color(0xCC141414))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        // 勾选圈（顶左；圈可点，格身打开查看器）。选片是正向动作：金色粒子在圈心迸发一次。
        LuminaCheck(
            checked = checked,
            onCheckedChange = { onCheck() },
            burst = true,
            visualSize = 22.dp,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(2.dp),
        )
    }
}

/** 多选底部固定操作栏（相册类 App 习惯：选中即起；CTA 去滤镜页承接确认弹层，删除走二次确认）。 */
@Composable
private fun GallerySelectBar(
    state: ProbeUiState,
    controller: ProbeController,
    onGo: () -> Unit,
    onDelete: () -> Unit,
) {
    val totalJpeg = state.galleryItems.count { isJpegName(it.name) }
    val selectedNames = state.passSelectedNames
    // 勾选通道键是文件名（同名跨日期会同时打勾）：展示/删除按可见条目计数，滤镜队列按 JPEG 名计数
    val selectedCount = state.galleryItems.count { it.name in selectedNames }
    val selectedJpegCount = selectedNames.count { isJpegName(it) }
    val allSelected = totalJpeg > 0 &&
        state.galleryItems.filter { isJpegName(it.name) }.all { it.name in selectedNames }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardBg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "已选 $selectedCount 张",
                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = InkTeal,
            )
            if (state.lastStudioRecipeSummary != null) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "✦ 套用调色",
                    fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = AccentDeep,
                    modifier = Modifier
                        .luminaClickable(
                            pressScale = 0.92f,
                            haptic = LuminaHaptic.Tap,
                            shape = RoundedCornerShape(10.dp),
                        ) { controller.applyLastStudioRecipeToSelected() }
                        .background(PillActive, RoundedCornerShape(10.dp))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                "取消",
                fontSize = 13.sp, color = SageText, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .luminaClickable(haptic = LuminaHaptic.Tick) { controller.clearPassSelection() }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            )
            Text(
                if (allSelected) "清空全选" else "全选 JPEG",
                fontSize = 12.sp, color = InkTeal, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .luminaClickable(haptic = LuminaHaptic.Tick) {
                        if (allSelected) {
                            controller.clearPassSelection()
                        } else {
                            state.galleryItems.filter { isJpegName(it.name) }.forEach { gi ->
                                if (!selectedNames.contains(gi.name)) {
                                    controller.togglePassSelection(gi.name)
                                }
                            }
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 危险动作给足 48dp 触控区（与 PillButton 同高，拇指点得中但视觉上仍是次级键）
            Box(
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .luminaClickable(
                        pressScale = 0.94f,
                        haptic = LuminaHaptic.Reject,
                        shape = RoundedCornerShape(999.dp),
                    ) { onDelete() }
                    .border(1.dp, WarnBrown.copy(alpha = 0.45f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "删除 $selectedCount 张",
                    fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = WarnBrown,
                )
            }
            Spacer(Modifier.weight(1f))
            PillButton(
                label = "用配方处理 $selectedJpegCount 张 →",
                filled = true,
            ) { onGo() }
        }
    }
}

/** M3-06 删除确认：显示张数 + 合计体积 + 不可恢复警示（Master 是锚点，默认不手滑）。 */
@Composable
private fun ConfirmDeleteMastersDialog(
    items: List<GalleryItem>,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val totalBytes = items.sumOf { it.sizeBytes }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardBg,
        title = {
            Text(
                "删除 ${items.size} 张 Master？",
                fontSize = 17.sp, fontWeight = FontWeight.Bold, color = InkTeal,
            )
        },
        text = {
            Column {
                Text(
                    "会永久删除原片，并一并清理其 Work 成片、智能结果与待处理队列。",
                    fontSize = 13.sp, color = SageText,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "合计 ${humanBytes(totalBytes)} · 此操作不可恢复",
                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = WarnBrown,
                )
            }
        },
        confirmButton = {
            Text(
                "删除",
                fontSize = 14.sp, fontWeight = FontWeight.Bold, color = WarnBrown,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .luminaClickable(haptic = LuminaHaptic.Reject) { onConfirm() }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        },
        dismissButton = {
            Text(
                "取消",
                fontSize = 14.sp, color = SageText,
                modifier = Modifier
                    .defaultMinSize(minHeight = 48.dp)
                    .luminaClickable(haptic = LuminaHaptic.Tap) { onDismiss() }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        },
    )
}

/** 全屏查看器：大图横滑 + 底部工具栏（M3-01；承接原详情弹窗的智能三步）。 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun GalleryViewerOverlay(
    state: ProbeUiState,
    startIndex: Int,
    controller: ProbeController,
    onClose: () -> Unit,
) {
    val items = state.galleryItems
    var shareItem by remember { mutableStateOf<GalleryItem?>(null) }
    // M3-07：滤镜台（查看器底栏「滤镜」进入；盖在整个查看器之上）
    var studioItem by remember { mutableStateOf<GalleryItem?>(null) }
    // M3-06：查看器内的单张删除（与多选底栏同款确认弹窗）
    var deleteTarget by remember { mutableStateOf<GalleryItem?>(null) }
    // 查看器拍摄参数 + 亮度直方图浮层
    var infoItem by remember { mutableStateOf<GalleryItem?>(null) }
    val pagerState = rememberPagerState(initialPage = startIndex, pageCount = { items.size })
    var viewerZoomed by remember { mutableStateOf(false) }
    LaunchedEffect(pagerState.currentPage) { viewerZoomed = false }
    Box(modifier = Modifier.fillMaxSize().background(Lightbox)) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    "✕",
                    fontSize = 18.sp, color = InkTeal, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .luminaClickable(haptic = LuminaHaptic.Tap) { onClose() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
                Text(
                    "${pagerState.currentPage + 1} / ${items.size}",
                    fontSize = 12.sp, color = CreamFaint,
                    modifier = Modifier.align(Alignment.Center),
                )
                var menuOpen by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "ⓘ",
                        fontSize = 17.sp, color = InkTeal,
                        modifier = Modifier
                            .luminaClickable(haptic = LuminaHaptic.Tick) {
                                infoItem = items.getOrNull(pagerState.currentPage)
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                    Box {
                        Text(
                            "⋯",
                            fontSize = 18.sp, color = InkTeal,
                            modifier = Modifier
                                .luminaClickable(haptic = LuminaHaptic.Tick) { menuOpen = true }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                        androidx.compose.material3.DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                        ) {
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text("拍摄参数与直方图") },
                                onClick = {
                                    menuOpen = false
                                    infoItem = items.getOrNull(pagerState.currentPage)
                                },
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text("分享成片") },
                                onClick = {
                                    menuOpen = false
                                    shareItem = items.getOrNull(pagerState.currentPage)
                                },
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text("删除这张", color = WarnBrown) },
                                onClick = {
                                    menuOpen = false
                                    deleteTarget = items.getOrNull(pagerState.currentPage)
                                },
                            )
                            androidx.compose.material3.DropdownMenuItem(
                                text = { Text("关闭") },
                                onClick = { menuOpen = false; onClose() },
                            )
                        }
                    }
                }
            }
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = !viewerZoomed,
                modifier = Modifier.weight(1f),
            ) { page ->
                ViewerImage(
                    gi = items.getOrNull(page) ?: return@HorizontalPager,
                    onZoomChanged = { zoomed ->
                        if (page == pagerState.currentPage) viewerZoomed = zoomed
                    },
                )
            }
            ViewerToolbar(
                gi = items.getOrNull(pagerState.currentPage),
                passStatus = state.passStatus,
                onShare = { shareItem = items.getOrNull(pagerState.currentPage) },
                onFilter = { studioItem = items.getOrNull(pagerState.currentPage) },
            )
        }
        studioItem?.let { gi ->
            FilterStudioOverlay(gi = gi, controller = controller, onClose = { studioItem = null })
        }
    }
    infoItem?.let { gi ->
        ModalBottomSheet(
            onDismissRequest = { infoItem = null },
            containerColor = CardBg,
        ) {
            PhotoInfoSheetBody(gi = gi)
        }
    }
    shareItem?.let { gi ->
        ModalBottomSheet(
            onDismissRequest = { shareItem = null },
            containerColor = CardBg,
        ) {
            ShareSheetBody(gi = gi, controller = controller)
        }
    }
    deleteTarget?.let { gi ->
        ConfirmDeleteMastersDialog(
            items = listOf(gi),
            onDismiss = { deleteTarget = null },
            onConfirm = {
                deleteTarget = null
                // 真正删掉后再关查看器：文件删不掉时留在大图，toast 说原因
                controller.deleteGalleryItems(listOf(gi.relPath)) { removed ->
                    if (removed > 0) onClose()
                }
            },
        )
    }
}

/** 拍摄参数 + 64 档 Rec.709 亮度直方图信息浮层（纯离线读取本地 Master EXIF 与预览像素）。 */
@Composable
private fun PhotoInfoSheetBody(gi: GalleryItem) {
    val context = LocalContext.current
    val info by produceState<Pair<com.lumina.work.PhotoExifSummary, FloatArray>?>(null, gi.relPath, gi.workRev) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val masterFile = java.io.File(context.filesDir, gi.relPath)
            val summary = com.lumina.work.ExifMetadata.readSummary(masterFile)
            val previewPath = gi.workRelPath ?: gi.fallbackRelPath ?: gi.relPath
            val bmp = ThumbDecode.sampled(java.io.File(context.filesDir, previewPath).absolutePath, target = 256)
            val hist = if (bmp != null) {
                val h = com.lumina.work.ExifMetadata.bitmapHistogram(bmp, bins = 64)
                bmp.recycle()
                h
            } else {
                FloatArray(64)
            }
            summary to hist
        }
    }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 26.dp)) {
        Text(gi.name, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = InkTeal)
        Spacer(Modifier.height(4.dp))
        Text(
            if (gi.workRelPath != null) "已生成 Work 成片（非破坏性，Master 原片保留）" else "原片 Master",
            fontSize = 11.5.sp,
            color = if (gi.workRelPath != null) Accent else CreamFaint,
        )
        Spacer(Modifier.height(14.dp))

        val loaded = info
        if (loaded == null) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Accent, trackColor = DividerCream)
            Spacer(Modifier.height(12.dp))
        } else {
            val (exif, hist) = loaded
            // 亮度直方图
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .background(FilmBackground, RoundedCornerShape(10.dp))
                    .border(1.dp, DividerCream, RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    // 三分参考线（暗部/中间调/高光）
                    val gridColor = DividerCream.copy(alpha = 0.5f)
                    drawLine(gridColor, Offset(w * 0.25f, 0f), Offset(w * 0.25f, h), strokeWidth = 1f)
                    drawLine(gridColor, Offset(w * 0.50f, 0f), Offset(w * 0.50f, h), strokeWidth = 1f)
                    drawLine(gridColor, Offset(w * 0.75f, 0f), Offset(w * 0.75f, h), strokeWidth = 1f)
                    if (hist.isNotEmpty()) {
                        val barW = w / hist.size
                        for (i in hist.indices) {
                            val barH = (hist[i].coerceIn(0f, 1f) * h).coerceAtLeast(1f)
                            drawRect(
                                color = Accent.copy(alpha = 0.82f),
                                topLeft = Offset(i * barW, h - barH),
                                size = androidx.compose.ui.geometry.Size(
                                    (barW - 0.6f).coerceAtLeast(1f),
                                    barH,
                                ),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            val expLine = exif.exposureLine()
            if (expLine.isNotBlank()) {
                Text(
                    expLine,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = InkTeal,
                )
                Spacer(Modifier.height(8.dp))
            }
            val rows = buildList {
                if (exif.camera.isNotBlank()) add("设备" to exif.camera)
                if (exif.dateTime.isNotBlank()) add("拍摄时间" to exif.dateTime)
                else add("日期" to gi.dateKey)
                if (exif.dimensions.isNotBlank()) add("分辨率" to exif.dimensions)
                add("原片大小" to humanBytes(if (exif.fileSizeBytes > 0L) exif.fileSizeBytes else gi.sizeBytes))
                add("存储路径" to gi.relPath)
            }
            rows.forEach { (k, v) ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(k, fontSize = 12.sp, color = CreamFaint, modifier = Modifier.width(72.dp))
                    Text(v, fontSize = 12.5.sp, color = SageText)
                }
            }
        }
    }
}

/** 分享屏（M3-03）：两档预览（4:5 zine 海报 / 原比例）+ 配文编辑 + FileProvider 分享/存相册。 */
@Composable
private fun ShareSheetBody(gi: GalleryItem, controller: ProbeController) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var mode by remember { mutableStateOf(ShareMode.POSTER) }
    var saveMsg by remember { mutableStateOf("") }
    val captionPrefill = gi.smartTexts.firstOrNull { it.startsWith("caption：") }
        ?.substringAfter("caption：") ?: ""
    var caption by remember { mutableStateOf(captionPrefill) }

    val workPath = gi.workRelPath
    val preview by produceState<android.graphics.Bitmap?>(initialValue = null, key1 = "${gi.relPath}-$mode") {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val path = workPath ?: gi.fallbackRelPath ?: gi.relPath
            val bmp = ThumbCache.get<android.graphics.Bitmap>("share-$path-$mode")
                ?: ThumbDecode.sampled(java.io.File(context.filesDir, path).absolutePath, target = 2048)
                    ?.also { ThumbCache.put("share-$path-$mode", it, it.byteCount.toLong()) }
                ?: return@withContext null
            when (mode) {
                ShareMode.POSTER ->
                    ZinePosterRenderer.render(bmp, "${gi.dateKey} · 行山记")
                ShareMode.ORIGINAL -> bmp
            }
        }
    }

    Column(modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("分享输出", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = InkTeal)
            Spacer(Modifier.weight(1f))
            Text(
                if (mode == ShareMode.POSTER) "原比例档 →" else "4:5 zine 海报 →",
                fontSize = 13.sp, color = InkTeal, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .luminaClickable(pressScale = 0.94f, haptic = LuminaHaptic.Tick) {
                        mode = if (mode == ShareMode.POSTER) ShareMode.ORIGINAL else ShareMode.POSTER
                    }
                    .background(PillActive, RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp)
                .background(PillActive, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val pv = preview
            if (pv != null) {
                Image(
                    bitmap = pv.asImageBitmap(),
                    contentDescription = "预览",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(8.dp),
                )
            } else {
                CircularProgressIndicator(color = InkTeal, trackColor = DividerCream, modifier = Modifier.size(28.dp))
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = caption,
            onValueChange = { caption = it },
            placeholder = { Text("写一句这次徒步…") },
            modifier = Modifier.fillMaxWidth(),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp, color = InkTeal),
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PillButton(
                label = "存相册（${if (mode == ShareMode.POSTER) "4:5 海报" else "原比例"}）",
                filled = false,
            ) {
                val pv = preview
                if (pv != null) {
                    val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
                    val f = java.io.File(dir, "lumina_${gi.name.substringBeforeLast('.')}${if (mode == ShareMode.POSTER) "_zine" else ""}.jpg")
                    f.outputStream().use { pv.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
                    saveMsg = if (controller.exportToSystemGallery(f, f.name)) "已存相册 Pictures/Lumina：${f.name}" else "导出失败（API 版本或存储异常）"
                }
            }
            Spacer(Modifier.width(12.dp))
            PillButton(
                label = "分享 →",
                filled = true,
            ) {
                val pv = preview
                if (pv != null) {
                    val dir = java.io.File(context.cacheDir, "share").apply { mkdirs() }
                    val f = java.io.File(dir, "lumina_${gi.name.substringBeforeLast('.')}${if (mode == ShareMode.POSTER) "_zine" else ""}.jpg")
                    f.outputStream().use { pv.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) }
                    val uri = androidx.core.content.FileProvider.getUriForFile(
                        context, "${context.packageName}.fileprovider", f,
                    )
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "image/jpeg"
                        putExtra(android.content.Intent.EXTRA_STREAM, uri)
                        if (caption.isNotBlank()) putExtra(android.content.Intent.EXTRA_TEXT, PosterLayout.sanitizeTitle(caption))
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(android.content.Intent.createChooser(send, "分享 Lumina 成片"))
                }
            }
        }
        if (saveMsg.isNotBlank()) {
            Text(saveMsg, fontSize = 12.sp, color = Accent, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** 两档（规格 §3.7）。 */
enum class ShareMode { POSTER, ORIGINAL }

/** 查看器大图：按屏宽 downsample 解码；支持双指捏合缩放、拖动平移、双击 2.5× 验焦与按住对比原片。 */
@Composable
private fun ViewerImage(
    gi: GalleryItem,
    onZoomChanged: (Boolean) -> Unit = {},
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val cfg = LocalConfiguration.current
    val isRaw = gi.name.uppercase().let { it.endsWith(".NEF") || it.endsWith(".NRW") }
    val hasWork = gi.workRelPath != null
    var compareMaster by remember(gi.relPath) { mutableStateOf(false) }
    var scale by remember(gi.relPath) { mutableStateOf(1f) }
    var offset by remember(gi.relPath) { mutableStateOf(Offset.Zero) }
    var boxSize by remember { mutableStateOf(IntSize.Zero) }

    val src = if (compareMaster && hasWork) {
        gi.fallbackRelPath ?: gi.relPath
    } else {
        gi.workRelPath ?: gi.fallbackRelPath ?: gi.relPath
    }
    val viewerKey = ThumbCache.viewerKey(src)
    val load by produceState<ThumbLoad>(ThumbLoad.Loading, key1 = viewerKey, key2 = gi.workRev) {
        val hit = ThumbCache.get<android.graphics.Bitmap>(viewerKey)
        if (hit != null) {
            value = ThumbLoad.Ready(hit)
            return@produceState
        }
        // 渐进占位：先出已缓存的 256px 缩略图，避免翻页黑屏；随后用屏宽高清图替换
        val thumbPlaceholder = ThumbCache.get<android.graphics.Bitmap>(ThumbCache.thumbKey(src))
        if (thumbPlaceholder != null) {
            value = ThumbLoad.Ready(thumbPlaceholder)
        }
        val target = (cfg.screenWidthDp * context.resources.displayMetrics.density).toInt()
        val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            ThumbDecode.sampled(java.io.File(context.filesDir, src).absolutePath, target = target)
        }
        value = if (bmp != null) {
            ThumbCache.put(viewerKey, bmp, bmp.byteCount.toLong())
            ThumbLoad.Ready(bmp)
        } else if (thumbPlaceholder != null) {
            ThumbLoad.Ready(thumbPlaceholder)
        } else {
            ThumbLoad.Missing
        }
    }

    fun clampOffset(raw: Offset, s: Float): Offset {
        if (s <= 1.01f || boxSize.width <= 0 || boxSize.height <= 0) return Offset.Zero
        val maxX = (s - 1f) * boxSize.width / 2f
        val maxY = (s - 1f) * boxSize.height / 2f
        return Offset(raw.x.coerceIn(-maxX, maxX), raw.y.coerceIn(-maxY, maxY))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { boxSize = it },
    ) {
        when (val state = load) {
            is ThumbLoad.Ready -> Image(
                bitmap = state.bitmap.asImageBitmap(),
                contentDescription = gi.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .pointerInput(gi.relPath) {
                        detectTapGestures(
                            onDoubleTap = { tap ->
                                if (scale > 1.05f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                    onZoomChanged(false)
                                } else {
                                    val targetScale = 2.5f
                                    val cx = boxSize.width / 2f
                                    val cy = boxSize.height / 2f
                                    val raw = Offset(
                                        (cx - tap.x) * (targetScale - 1f),
                                        (cy - tap.y) * (targetScale - 1f),
                                    )
                                    scale = targetScale
                                    offset = clampOffset(raw, targetScale)
                                    onZoomChanged(true)
                                }
                            },
                        )
                    }
                    .pointerInput(gi.relPath) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                val pointerCount = event.changes.count { it.pressed }
                                if (pointerCount >= 2 || scale > 1.01f) {
                                    val zoom = event.calculateZoom()
                                    val pan = event.calculatePan()
                                    val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                    val nextOffset = if (nextScale <= 1.01f) {
                                        Offset.Zero
                                    } else {
                                        clampOffset(offset + pan, nextScale)
                                    }
                                    scale = nextScale
                                    offset = nextOffset
                                    onZoomChanged(nextScale > 1.01f)
                                    if (pointerCount >= 2 || nextScale > 1.01f) {
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
            ThumbLoad.Loading -> Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator(color = InkTeal, trackColor = DividerCream)
            }
            ThumbLoad.Missing -> Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    if (isRaw) "RAW 无内嵌预览" else "图片无法解码",
                    fontSize = 15.sp, color = SageText,
                )
                Text(
                    if (isRaw) "这张 NEF 没有相机写入的 JPEG 预览" else "文件可能损坏或格式不支持",
                    fontSize = 11.sp, color = CreamFaint,
                )
            }
        }
        if (compareMaster && hasWork) {
            Text(
                "原片 Master",
                fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = AccentDeep,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 18.dp, top = 12.dp)
                    .background(PillActive.copy(alpha = 0.92f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        if (scale > 1.05f) {
            Text(
                String.format(java.util.Locale.US, "%.1f×", scale),
                fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = InkTeal,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 18.dp, top = 12.dp)
                    .luminaClickable(pressScale = 0.92f, haptic = LuminaHaptic.Tick) {
                        scale = 1f
                        offset = Offset.Zero
                        onZoomChanged(false)
                    }
                    .background(CardBg.copy(alpha = 0.85f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
        if (hasWork) {
            Text(
                if (compareMaster) "原片" else "按住比原片",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (compareMaster) AccentDeep else InkTeal,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 18.dp, bottom = 12.dp)
                    .background(
                        if (compareMaster) PillActive.copy(alpha = 0.95f) else CardBg.copy(alpha = 0.82f),
                        RoundedCornerShape(14.dp),
                    )
                    .pointerInput(gi.relPath) {
                        detectTapGestures(
                            onPress = {
                                compareMaster = true
                                tryAwaitRelease()
                                compareMaster = false
                            },
                        )
                    }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

/** 查看器底栏：文件信息 + 滤镜建议 / 分享（2026-11-15 起标注、文案、智能结果收合条停用）。 */
@Composable
private fun ViewerToolbar(
    gi: GalleryItem?,
    passStatus: String = "",
    onShare: () -> Unit = {},
    onFilter: () -> Unit = {},
) {
    if (gi == null) return
    // 只显示单步滤镜建议的状态；别的页面写进 passStatus 的文案（补跑横幅等）不在这里冒头
    val filterStatus = passStatus.takeIf { it.startsWith("滤镜建议") }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardBg)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(gi.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = InkTeal)
            if (gi.workRelPath != null) {
                Text(
                    "  Work ✓",
                    fontSize = 10.sp, color = Accent, fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.weight(1f))
            Text(
                "${humanBytes(gi.sizeBytes)} · ${gi.dateKey}",
                fontSize = 11.sp, color = CreamFaint,
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            // M3-07：滤镜台（原来这里直接跑一次 AI 滤镜建议就出片，无法手动试）
            ViewerAction("滤镜", "filter") { onFilter() }
            ViewerAction("分享", "share") { onShare() }
        }
        if (filterStatus != null) {
            Text(
                "⏳ $filterStatus",
                fontSize = 11.sp, color = SageText, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/** 查看器工具项：图标在上、文字在下（对齐 v2 原型）。 */
@Composable
private fun ViewerAction(label: String, icon: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .luminaClickable(pressScale = 0.9f, haptic = LuminaHaptic.Tap) { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ViewerIcon(icon)
        Spacer(Modifier.height(4.dp))
        Text(label, fontSize = 9.5.sp, color = InkTeal)
    }
}

@Composable
private fun ViewerIcon(kind: String) {
    Canvas(Modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val sw = 1.6.dp.toPx()
        when (kind) {
            "tag" -> {
                drawRoundRect(
                    color = InkTeal,
                    topLeft = Offset(w * 0.18f, h * 0.18f),
                    size = Size(w * 0.64f, h * 0.64f),
                    cornerRadius = CornerRadius(w * 0.12f),
                    style = Stroke(width = sw, cap = StrokeCap.Round),
                )
                drawCircle(InkTeal, radius = w * 0.07f, center = Offset(w * 0.36f, h * 0.36f), style = Stroke(width = sw))
            }
            "text" -> {
                drawLine(InkTeal, Offset(w * 0.2f, h * 0.3f), Offset(w * 0.8f, h * 0.3f), sw, StrokeCap.Round)
                drawLine(InkTeal, Offset(w * 0.2f, h * 0.5f), Offset(w * 0.65f, h * 0.5f), sw, StrokeCap.Round)
                drawLine(InkTeal, Offset(w * 0.2f, h * 0.7f), Offset(w * 0.8f, h * 0.7f), sw, StrokeCap.Round)
            }
            "filter" -> {
                drawCircle(InkTeal, radius = w * 0.24f, center = Offset(w * 0.38f, h * 0.5f), style = Stroke(width = sw))
                drawCircle(InkTeal, radius = w * 0.24f, center = Offset(w * 0.62f, h * 0.5f), style = Stroke(width = sw))
            }
            else -> {
                drawLine(InkTeal, Offset(w * 0.5f, h * 0.75f), Offset(w * 0.5f, h * 0.2f), sw, StrokeCap.Round)
                drawLine(InkTeal, Offset(w * 0.5f, h * 0.2f), Offset(w * 0.34f, h * 0.36f), sw, StrokeCap.Round)
                drawLine(InkTeal, Offset(w * 0.5f, h * 0.2f), Offset(w * 0.66f, h * 0.36f), sw, StrokeCap.Round)
                drawLine(InkTeal, Offset(w * 0.25f, h * 0.55f), Offset(w * 0.25f, h * 0.8f), sw, StrokeCap.Round)
                drawLine(InkTeal, Offset(w * 0.25f, h * 0.8f), Offset(w * 0.75f, h * 0.8f), sw, StrokeCap.Round)
                drawLine(InkTeal, Offset(w * 0.75f, h * 0.8f), Offset(w * 0.75f, h * 0.55f), sw, StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun CameraPage(
    modifier: Modifier = Modifier,
    state: ProbeUiState,
    controller: ProbeController,
    onWirelessConnect: () -> Unit = {},
) {
    // 离开相机页（切 Tab）必须收掉 LiveView，别让相机一直停在取景
    DisposableEffect(Unit) {
        onDispose { controller.remoteStopLiveView() }
    }
    // 取景/间隔/包围运行时保持屏幕常亮（徒步拍摄手不碰屏）
    val activity = LocalContext.current as? Activity
    val remote = state.remote
    val keepScreenOn = remote?.liveViewOn == true ||
        remote?.interval?.running == true ||
        remote?.bracket?.running == true
    DisposableEffect(keepScreenOn) {
        if (keepScreenOn) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (keepScreenOn) {
                activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
    Column(modifier = modifier) {
        Spacer(Modifier.height(12.dp))
        if (state.busy) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = InkTeal,
                trackColor = DividerCream,
            )
            Spacer(Modifier.height(12.dp))
        }
        val remote = state.remote
        val header = when {
            remote?.stage == RemoteStage.READY -> "无线相机已连接"
            remote != null && remote.stage != RemoteStage.IDLE -> remote.status
            else -> state.connectionText
        }
        Text(header, fontSize = 13.sp, color = CreamFaint)
        Spacer(Modifier.height(10.dp))
        // M5：无线相机（Wi-Fi 参数 + 快门）直接嵌在相机页
        WirelessCameraCard(state.remote, controller, onWirelessConnect)
        if (state.cameraItems.isEmpty() && state.ingestProgress == null) {
            EmptyCameraCard(state, controller)
            return@Column
        }
        state.ingestProgress?.let { progress ->
            if (progress.running) {
                LinearProgressIndicator(
                    progress = {
                        if (progress.total > 0) progress.done.toFloat() / progress.total else 0f
                    },
                    modifier = Modifier.fillMaxWidth(),
                    color = InkTeal,
                    trackColor = DividerCream,
                )
                if (progress.currentName.isNotBlank()) {
                    Text(
                        "正在复制：${progress.currentName}",
                        fontSize = 12.sp,
                        color = SageText,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        if (state.pendingPermission) {
            Text(
                "重试授权",
                fontSize = 14.sp,
                color = InkTeal,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(top = 8.dp)
                    .luminaClickable(haptic = LuminaHaptic.Tick) { controller.retryPermission() },
            )
        }

        // 排序 + 分组展开/收缩（用户决定：纯图标、零文字）
        var newestFirst by remember { mutableStateOf(true) }
        var collapsedDays by remember { mutableStateOf(setOf<String>()) }

        val grouped = state.cameraItems.groupBy { it.dateKey }.let { m ->
            if (newestFirst) m.entries.sortedByDescending { it.key } else m.entries.sortedBy { it.key }
        }
        Log.i("Lumina.UI", "CameraPage recompose: items=${state.cameraItems.size} groups=${grouped.size} checked=${state.checkedNames.size}")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 排序图标：↓ 新→旧 / ↑ 旧→新（点按翻转）
            Text(
                if (newestFirst) "↓" else "↑",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = InkTeal,
                modifier = Modifier
                    .luminaClickable(haptic = LuminaHaptic.Tick) { newestFirst = !newestFirst }
                    .padding(6.dp),
            )
            Modifier.weight(1f).let { Spacer(modifier = it) }
            // 全部展开/收缩：单枚状态切换图标（▲=可展开 / ▼=可收缩）
            Text(
                if (collapsedDays.isNotEmpty()) "▲" else "▼",
                fontSize = 16.sp,
                color = InkTeal,
                modifier = Modifier
                    .luminaClickable(haptic = LuminaHaptic.Tick) {
                        collapsedDays =
                            if (collapsedDays.isNotEmpty()) emptySet()
                            else state.cameraItems.map { it.dateKey }.toSet()
                    }
                    .padding(6.dp),
            )
        }
        LazyColumn(modifier = Modifier.weight(1f).padding(top = 8.dp)) {
            grouped.forEach { (dateKey, items) ->
                val collapsed = dateKey in collapsedDays
                item(key = "day-$dateKey") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp, bottom = 4.dp)
                            .luminaClickable(pressScale = 1f, haptic = LuminaHaptic.Tick) {
                                collapsedDays =
                                    if (collapsed) collapsedDays - dateKey
                                    else collapsedDays + dateKey
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // 展开指示箭头
                        Text(
                            if (collapsed) "▸" else "▾",
                            fontSize = 12.sp,
                            color = SageText,
                            modifier = Modifier.padding(end = 6.dp),
                        )
                        Text(dateKey, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SageText)
                        Text(
                            "　${if (collapsed) "(${items.size} 张)" else ""}",
                            fontSize = 11.sp,
                            color = CreamFaint,
                        )
                        Modifier.weight(1f).let { Spacer(modifier = it) }
                        val dayAllChecked = items.all {
                            state.checkedNames.contains(it.name)
                        }
                        if (!collapsed) {
                            Text(
                                if (dayAllChecked) "清空本日" else "全选本日",
                                fontSize = 12.sp,
                                color = InkTeal,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.luminaClickable(haptic = LuminaHaptic.Tick) {
                                    controller.toggleDay(dateKey, !dayAllChecked)
                                },
                            )
                        }
                    }
                }
                if (!collapsed) {
                    val ordered = if (newestFirst) items.asReversed() else items
                    items(ordered, key = { "obj-${it.handle}:${it.name}" }) { obj ->
                        CameraRow(state, controller, obj,
                            checked = state.checkedNames.contains(obj.name),
                            onToggle = { controller.toggleCheck(obj) })
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        state.ingestStatus.let { status ->
            if (status.isNotBlank()) {
                Text(status, fontSize = 12.sp, color = SageText)
            }
        }
        // 底部固定：导出按钮
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val n = state.checkedNames.size
            val enabled = state.engineReady && n > 0
            Box(
                modifier = Modifier
                    .luminaClickable(
                        enabled = enabled,
                        pressScale = 0.94f,
                        haptic = LuminaHaptic.Tap,
                        magnetic = enabled,
                        shape = RoundedCornerShape(999.dp),
                        rippleColor = CardBg,
                    ) { controller.startIngest() }
                    .background(if (enabled) Accent else DividerCream, RoundedCornerShape(999.dp))
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (state.engineReady) "导出 $n 个" else "未连接相机",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) CardBg else CreamFaint,
                )
            }
            if (state.ingestStatus.contains("失败") && state.checkedNames.isNotEmpty()) {
                Text(
                    "重试失败",
                    fontSize = 14.sp,
                    color = InkTeal,
                    modifier = Modifier
                        .padding(start = 16.dp)
                        .luminaClickable(haptic = LuminaHaptic.Tick) { controller.retryFailed() },
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** 相机空态：三步引导 + 重新检测（不再是一屏空白加两个箭头）。 */
@Composable
private fun EmptyCameraCard(
    state: ProbeUiState,
    controller: ProbeController,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp)
            .background(CardBg, RoundedCornerShape(18.dp))
            .border(1.dp, DividerCream, RoundedCornerShape(18.dp))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "把 Z30 接上手机",
            fontFamily = FontFamily.Serif,
            fontSize = 19.sp,
            fontWeight = FontWeight.SemiBold,
            color = InkTeal,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            "插上 OTG 线后，这里会按拍摄日期列出卡内照片，勾选即可导出。",
            fontSize = 12.sp,
            color = CreamFaint,
            lineHeight = 18.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("1 插线", "2 允许访问", "3 勾选导出").forEach { s ->
                Text(
                    s,
                    fontSize = 10.sp,
                    color = AccentDeep,
                    modifier = Modifier
                        .background(PillActive, RoundedCornerShape(999.dp))
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        PillButton(
            label = if (state.pendingPermission) "重新授权" else "重新检测",
            filled = true,
        ) {
            if (state.pendingPermission) controller.retryPermission() else controller.emitCameraUiRefresh()
        }
    }
}

/** 对象行（勾选框 + 文件名 + 体积 + 状态/失败重试 + 分隔线）。 */
@Composable
private fun CameraRow(
    state: ProbeUiState,
    controller: ProbeController,
    obj: CameraItem,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().background(CardBg)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 相机页是批量勾选：只做视觉勾选动画，不振动，避免连点 20 张嗡嗡响。
            LuminaCheck(
                checked = checked,
                onCheckedChange = { onToggle() },
                hapticOnToggle = false,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(obj.name, fontSize = 14.sp, color = InkTeal)
                state.ingestProgress?.statuses?.get(obj.name)?.let { status ->
                    when {
                        status.startsWith("✗") -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(status, fontSize = 11.sp, color = SageText, modifier = Modifier.padding(end = 10.dp))
                                Text(
                                    "重试",
                                    fontSize = 11.sp,
                                    color = InkTeal,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.luminaClickable(haptic = LuminaHaptic.Tick) { controller.retryOne(obj) },
                                )
                            }
                        }
                        else -> Text(status, fontSize = 11.sp, color = SageText)
                    }
                }
            }
            Text(humanBytes(obj.sizeBytes), fontSize = 12.sp, color = SageText)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(DividerCream),
        )
    }
}

/** 配方库页（Skill Cards）：清晰页头 + 云状态 + 目标照片上下文 + 卡片列表（溢出菜单）→ 确认弹层。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecipePage(
    modifier: Modifier = Modifier,
    state: ProbeUiState,
    controller: ProbeController,
    onRunStarted: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
) {
    // 确认弹层（点卡片 → 应用范围决策）
    var confirmCard: CardUi? by remember { mutableStateOf<CardUi?>(null) }
    // M2-07：待确认删除的配方
    var pendingDelete by remember { mutableStateOf<CardUi?>(null) }
    // 导出双段流程：先记下要导的卡，launcher 回调再把 JSON 写 uri
    var pendingExport: CardUi? by remember { mutableStateOf<CardUi?>(null) }
    var importMenuOpen by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: android.net.Uri? ->
        pendingExport?.let { card -> uri?.let { u -> controller.exportCardTo(u, card.cardId) } }
        pendingExport = null
    }
    val importLauncher = rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri: android.net.Uri? -> uri?.let { controller.importCard(it) } }
    val skillLauncher = rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri: android.net.Uri? -> uri?.let { controller.importSkillCard(it) } }
    val albumLauncher = rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri: android.net.Uri? -> uri?.let { controller.importFromAlbum(it) } }

    val selJpeg = state.passSelectedNames.count { isJpegName(it) }
    val selNonJpeg = state.passSelectedNames.size - selJpeg
    val totalJpeg = state.galleryItems.count { isJpegName(it.name) }

    Column(modifier = modifier) {
        if (state.cardsLoading) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(),
                color = Accent,
                trackColor = DividerCream,
            )
            Spacer(Modifier.height(6.dp))
        }

        // 顶栏：数量 + 云状态徽章 + 统一「＋ 导入」胶囊菜单
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    if (state.cardsLoading) "正在盘点配方库…" else "共 ${state.cards.size} 个处理配方",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = SageText,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.cloudEnabled) {
                        Text(
                            "● 云处理已开启",
                            fontSize = 11.sp,
                            color = Accent,
                            fontWeight = FontWeight.Medium,
                        )
                    } else {
                        Text(
                            "⚠ 云处理已关闭 · 去开启 ›",
                            fontSize = 11.5.sp,
                            color = WarnBrown,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .luminaClickable(
                                    pressScale = 0.94f,
                                    haptic = LuminaHaptic.Tick,
                                    shape = RoundedCornerShape(8.dp),
                                ) { onOpenSettings() }
                                .background(WarnBrown.copy(alpha = 0.14f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }

            Box {
                Box(
                    modifier = Modifier
                        .luminaClickable(
                            pressScale = 0.94f,
                            haptic = LuminaHaptic.Tap,
                            shape = RoundedCornerShape(999.dp),
                            rippleColor = CardBg,
                        ) { importMenuOpen = true }
                        .background(Accent, RoundedCornerShape(999.dp))
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "＋ 导入",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CardBg,
                    )
                }
                androidx.compose.material3.DropdownMenu(
                    expanded = importMenuOpen,
                    onDismissRequest = { importMenuOpen = false },
                ) {
                    androidx.compose.material3.DropdownMenuItem(
                        text = {
                            Column {
                                Text("导入 JSON 配方", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = InkTeal)
                                Text("标准 Lumina Skill Card (.json)", fontSize = 11.sp, color = CreamFaint)
                            }
                        },
                        onClick = {
                            importMenuOpen = false
                            importLauncher.launch(arrayOf("application/json", "text/*"))
                        },
                    )
                    androidx.compose.material3.DropdownMenuItem(
                        text = {
                            Column {
                                Text("导入 SKILL.md", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = InkTeal)
                                Text("从 Markdown 技能说明转为配方", fontSize = 11.sp, color = CreamFaint)
                            }
                        },
                        onClick = {
                            importMenuOpen = false
                            skillLauncher.launch(arrayOf("text/*", "text/markdown"))
                        },
                    )
                    androidx.compose.material3.DropdownMenuItem(
                        text = {
                            Column {
                                Text("从系统相册引入照片", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = InkTeal)
                                Text("导入一张照片到图库供配方测试", fontSize = 11.sp, color = CreamFaint)
                            }
                        },
                        onClick = {
                            importMenuOpen = false
                            albumLauncher.launch(
                                androidx.activity.result.PickVisualMediaRequest(
                                    androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly,
                                ),
                            )
                        },
                    )
                }
            }
        }

        if (state.cardStatus.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                state.cardStatus,
                fontSize = 12.sp,
                color = InkTeal,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(PillActive, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            )
        }

        Spacer(Modifier.height(10.dp))

        // 目标照片上下文条：清晰告知当前会作用于哪些照片，支持一键清空勾选
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CardBg, RoundedCornerShape(12.dp))
                .border(
                    1.dp,
                    if (state.passSelectedNames.isNotEmpty()) Accent.copy(alpha = 0.45f) else DividerCream,
                    RoundedCornerShape(12.dp),
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (state.passSelectedNames.isNotEmpty()) {
                    Text(
                        "已选 $selJpeg 张 JPEG" + if (selNonJpeg > 0) "（另有 $selNonJpeg 张非 JPEG 将跳过）" else "",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Accent,
                    )
                    Text(
                        "点击下方任意配方即可应用到已选照片",
                        fontSize = 11.sp,
                        color = CreamFaint,
                    )
                } else {
                    Text(
                        if (totalJpeg > 0) "图库共 $totalJpeg 张 JPEG 可处理" else "图库暂无 JPEG 照片",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium,
                        color = InkTeal,
                    )
                    Text(
                        if (totalJpeg > 0) "点击配方可处理全部，或先去图库勾选部分照片"
                        else "先从相机导出或点击右上角「＋ 导入」引入照片",
                        fontSize = 11.sp,
                        color = CreamFaint,
                    )
                }
            }
            if (state.passSelectedNames.isNotEmpty()) {
                Text(
                    "清空",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = SageText,
                    modifier = Modifier
                        .luminaClickable(pressScale = 0.92f, haptic = LuminaHaptic.Tick) {
                            controller.clearPassSelection()
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        if (state.cards.isEmpty() && !state.cardsLoading) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp)
                    .background(CardBg, RoundedCornerShape(18.dp))
                    .border(1.dp, DividerCream, RoundedCornerShape(18.dp))
                    .padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "还没有处理配方",
                    fontFamily = FontFamily.Serif,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = InkTeal,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "配方（Skill Card）把智能选滤镜与生成式排版串成可复用的自动流程。",
                    fontSize = 12.sp,
                    color = CreamFaint,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                PillButton(label = "导入 JSON 配方", filled = true) {
                    importLauncher.launch(arrayOf("application/json", "text/*"))
                }
            }
            return@Column
        }

        LazyColumn(modifier = Modifier.weight(1f)) {
            items(state.cards, key = { it.cardId }) { card ->
                CardTile(
                    card = card,
                    onClick = { confirmCard = card },
                    onExport = {
                        pendingExport = card
                        exportLauncher.launch("${card.name}.json")
                    },
                    onDelete = { pendingDelete = card },
                )
            }
            item { Spacer(Modifier.height(12.dp)) }
        }
    }
    confirmCard?.let { card ->
        ModalBottomSheet(
            onDismissRequest = { confirmCard = null },
            containerColor = CardBg,
        ) {
            CardConfirmSheet(
                card = card,
                selectedCount = selJpeg,
                totalJpeg = totalJpeg,
                hintCount = selNonJpeg,
                cloudEnabled = state.cloudEnabled,
                onConfirm = { selectedOnly ->
                    controller.startCardRun(card.cardId, selectedOnly = selectedOnly)
                    confirmCard = null
                    onRunStarted()
                },
                onOpenSettings = {
                    confirmCard = null
                    onOpenSettings()
                },
            )
        }
    }
    pendingDelete?.let { card ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = CardBg,
            title = {
                Text(
                    "删除配方「${card.name}」？",
                    fontSize = 17.sp, fontWeight = FontWeight.Bold, color = InkTeal,
                )
            },
            text = {
                Column {
                    Text(
                        "待处理队列里这张卡的任务会一并移除；已产出的智能结果与 Work 保留。",
                        fontSize = 13.sp, color = SageText,
                    )
                    if (!card.imported) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "内置示例卡删除后不会再自动补回（重装或清应用数据才恢复）。",
                            fontSize = 12.sp, color = CreamFaint,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "此操作不可恢复",
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = WarnBrown,
                    )
                }
            },
            confirmButton = {
                Text(
                    "删除",
                    fontSize = 14.sp, fontWeight = FontWeight.Bold, color = WarnBrown,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .luminaClickable(haptic = LuminaHaptic.Reject) {
                            controller.deleteCard(card.cardId)
                            pendingDelete = null
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            },
            dismissButton = {
                Text(
                    "取消",
                    fontSize = 14.sp, color = SageText,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .luminaClickable(haptic = LuminaHaptic.Tap) { pendingDelete = null }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            },
        )
    }
}

/** 确认弹层：配方摘要 + 编号步骤标签 + 动态主次范围 CTA（有勾选时优先主推「应用到已选」）。 */
@Composable
private fun CardConfirmSheet(
    card: CardUi,
    selectedCount: Int,
    totalJpeg: Int,
    hintCount: Int = 0,
    cloudEnabled: Boolean = true,
    onConfirm: (selectedOnly: Boolean) -> Unit,
    onOpenSettings: () -> Unit = {},
) {
    Column(modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                card.name,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = InkTeal,
                modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "v${card.version}",
                fontSize = 11.sp,
                color = SageText,
                modifier = Modifier
                    .background(DividerCream.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
            if (card.imported) {
                Spacer(Modifier.width(6.dp))
                Text(
                    "导入",
                    fontSize = 10.5.sp,
                    color = AccentDeep,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .background(PillActive, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            card.steps.forEachIndexed { idx, step ->
                Text(
                    "${idx + 1}. $step",
                    fontSize = 11.5.sp,
                    color = InkTeal,
                    modifier = Modifier
                        .background(DividerCream.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "对所选照片逐张串行执行；可随时收起弹层，后台继续运行。",
            fontSize = 12.sp,
            color = CreamFaint,
        )
        if (card.skippedSteps > 0) {
            Spacer(Modifier.height(6.dp))
            Text(
                "⚠ 卡内 ${card.skippedSteps} 个旧版标注/文案步骤已停用，执行时会自动跳过。",
                fontSize = 11.sp,
                color = WarnBrown,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(18.dp))
        if (!cloudEnabled) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(WarnBrown.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                    .border(1.dp, WarnBrown.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(14.dp),
            ) {
                Text(
                    "云处理总开关尚未开启",
                    fontSize = 13.5.sp,
                    color = WarnBrown,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "请先到「设置」开启云处理并确认模型 Key 已配置，返回后即可执行。",
                    fontSize = 12.sp,
                    color = SageText,
                )
                Spacer(Modifier.height(12.dp))
                PillButton(label = "去设置开启云处理", filled = true) { onOpenSettings() }
            }
            return@Column
        }
        // 主次自适应：用户从图库勾选过来时，把「应用到已选」升为金色主 CTA，避免误触「应用到全部」
        val prioritizeSelected = selectedCount > 0
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (prioritizeSelected) {
                PillButton(
                    label = "全部 $totalJpeg 张",
                    filled = false,
                    enabled = totalJpeg > 0,
                ) { onConfirm(false) }
                Spacer(Modifier.weight(1f))
                PillButton(
                    label = "应用到已选 $selectedCount 张",
                    filled = true,
                    enabled = true,
                ) { onConfirm(true) }
            } else {
                PillButton(
                    label = "已选 0 张",
                    filled = false,
                    enabled = false,
                ) { onConfirm(true) }
                Spacer(Modifier.weight(1f))
                PillButton(
                    label = "应用到全部 $totalJpeg 张",
                    filled = true,
                    enabled = totalJpeg > 0,
                ) { onConfirm(false) }
            }
        }
        if (selectedCount == 0) {
            Text(
                "图库尚未勾选 JPEG，可直接处理全部或返回图库勾选。",
                fontSize = 11.sp,
                color = CreamFaint,
                modifier = Modifier.padding(top = 8.dp),
            )
        } else if (hintCount > 0) {
            Text(
                "勾选中另有 $hintCount 张非 JPEG（NEF 等），执行时会自动跳过。",
                fontSize = 11.sp,
                color = CreamFaint,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** 配方卡片：字母徽章封面 + 类型标签 + 步骤胶囊 + 右侧 48dp「⋯」溢出菜单（避免误触删除）。 */
@Composable
private fun CardTile(
    card: CardUi,
    onClick: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
) {
    val palettes = listOf(
        listOf(0xFF4F665B, 0xFF1F2B25),   // 山雾松绿
        listOf(0xFF9C7847, 0xFF3A2716),   // 胶片暖金
        listOf(0xFF4A6073, 0xFF1E2934),   // 暮蓝石板
    )
    val pair = palettes[card.cardId.hashCode().mod(palettes.size)]
    val cover1 = Color(pair[0])
    val cover2 = Color(pair[1])
    val typeLabel = when {
        card.steps.any { it.contains("海报") || it.contains("生成") || it.contains("风格") } -> "生成式"
        card.steps.any { it.contains("滤镜") } -> "智能滤镜"
        card.imported -> "自定义"
        else -> "配方"
    }
    val monogram = card.name.trim().firstOrNull()?.uppercase() ?: "Z"
    var menuOpen by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
            .luminaClickable(
                pressScale = 0.985f,
                haptic = LuminaHaptic.Tick,
                shape = RoundedCornerShape(16.dp),
            ) { onClick() }
            .background(CardBg, RoundedCornerShape(16.dp))
            .border(1.dp, DividerCream, RoundedCornerShape(16.dp))
            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .background(Brush.linearGradient(listOf(cover1, cover2)), RoundedCornerShape(12.dp)),
        ) {
            Text(
                monogram,
                fontFamily = FontFamily.Serif,
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xE6F7F1E5),
                modifier = Modifier.align(Alignment.Center),
            )
            Text(
                "v${card.version}",
                fontSize = 8.5.sp,
                color = Color(0xB3FFFFFF),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 5.dp, bottom = 3.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    card.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = InkTeal,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    typeLabel,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AccentDeep,
                    modifier = Modifier
                        .background(PillActive, RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
                if (card.imported) {
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "导入",
                        fontSize = 10.sp,
                        color = SageText,
                        modifier = Modifier
                            .background(DividerCream.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            if (card.steps.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    card.steps.forEachIndexed { idx, step ->
                        Text(
                            "${idx + 1} $step",
                            fontSize = 10.5.sp,
                            color = SageText,
                            modifier = Modifier
                                .background(DividerCream.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
            } else {
                Text("${card.stepsCount} 个步骤", fontSize = 11.sp, color = CreamFaint)
            }
            if (card.skippedSteps > 0) {
                Text(
                    "含 ${card.skippedSteps} 个已停用步骤",
                    fontSize = 10.sp,
                    color = WarnBrown,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        Box {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .luminaClickable(
                        pressScale = 0.88f,
                        haptic = LuminaHaptic.Tick,
                        shape = RoundedCornerShape(999.dp),
                    ) { menuOpen = true },
                contentAlignment = Alignment.Center,
            ) {
                Text("⋯", fontSize = 18.sp, color = SageText, fontWeight = FontWeight.Bold)
            }
            androidx.compose.material3.DropdownMenu(
                expanded = menuOpen,
                onDismissRequest = { menuOpen = false },
            ) {
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("导出 JSON", fontSize = 13.5.sp, color = InkTeal) },
                    onClick = {
                        menuOpen = false
                        onExport()
                    },
                )
                androidx.compose.material3.DropdownMenuItem(
                    text = { Text("删除配方", fontSize = 13.5.sp, color = WarnBrown) },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    },
                )
            }
        }
    }
}

/** 人类可读体积（M0 简单四段式；Locale.US 钉死小数点）。 */
internal fun humanBytes(bytes: Long): String {
    val GB = 1L shl 30
    val MB = 1L shl 20
    val KB = 1L shl 10
    return when {
        bytes >= GB -> String.format(java.util.Locale.US, "%.2f GB", bytes.toDouble() / GB)
        bytes >= MB -> String.format(java.util.Locale.US, "%.1f MB", bytes.toDouble() / MB)
        bytes >= KB -> String.format(java.util.Locale.US, "%.0f KB", bytes.toDouble() / KB)
        else -> "$bytes B"
    }
}

// ---------- 设置页（M2 工单 01） ----------

/** 设置分节白卡。 */
@Composable
private fun SettingsPanel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardBg, RoundedCornerShape(16.dp))
            .border(1.dp, DividerCream, RoundedCornerShape(16.dp))
            .padding(16.dp),
        content = content,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsPage(
    modifier: Modifier = Modifier,
    state: ProbeUiState,
    controller: ProbeController,
) {
    val cfg = state.llmConfig
    var baseUrl by remember(cfg) { mutableStateOf(cfg?.baseUrl ?: "") }
    var apiKey by remember(cfg) { mutableStateOf(cfg?.apiKey ?: "") }
    var model by remember(cfg) { mutableStateOf(cfg?.model ?: "") }
    var templateName by remember(cfg) { mutableStateOf(cfg?.templateName ?: "") }
    var saved by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val versionName = remember(ctx) {
        @Suppress("DEPRECATION")
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: ""
    }

    Column(modifier = modifier.verticalScroll(rememberScrollState())) {
        Row(
            verticalAlignment = Alignment.Bottom,
            modifier = Modifier.padding(top = 14.dp),
        ) {
            Text(
                "设置",
                fontFamily = FontFamily.Serif,
                fontSize = 27.sp,
                fontWeight = FontWeight.SemiBold,
                color = InkTeal,
            )
            Spacer(Modifier.weight(1f))
            Text("v$versionName", fontSize = 10.sp, color = CreamFaint)
        }
        Text(
            "自用构建 · 云端与备份",
            fontSize = 11.5.sp, color = CreamFaint,
            modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
        )

        SettingsPanel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("触感反馈", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkTeal)
                    Text(
                        "按钮、开关与选片的轻触反馈；关闭后不影响任何操作",
                        fontSize = 11.5.sp, color = CreamFaint,
                    )
                }
                LuminaSwitch(
                    checked = LuminaUiPrefs.hapticsEnabled,
                    onCheckedChange = { LuminaUiPrefs.updateHaptics(it) },
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("减弱动效", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkTeal)
                    Text(
                        "关闭按压回弹、粒子与磁吸；系统动画时长为 0 时同样生效",
                        fontSize = 11.5.sp, color = CreamFaint,
                    )
                }
                LuminaSwitch(
                    checked = LuminaUiPrefs.reducedMotion,
                    onCheckedChange = { LuminaUiPrefs.updateReducedMotion(it) },
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        SettingsPanel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("云处理总开关", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkTeal)
                    Text(
                        if (state.cloudEnabled) "开启中：联网模型仅用于你配置的 API 域" else "关闭中：所有云端请求挂起（回网也不跑）",
                        fontSize = 11.5.sp,
                        color = if (state.cloudEnabled) Accent else CreamFaint,
                    )
                }
                LuminaSwitch(
                    checked = state.cloudEnabled,
                    onCheckedChange = { controller.setCloudEnabled(it) },
                )
            }

            Spacer(Modifier.height(16.dp))
            Text("平台模板", fontSize = 11.sp, color = Accent)
            Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            com.lumina.llm.LlmTemplates.presets.forEach { t ->
                val active = templateName == t.name
                Text(
                    t.name,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (active) CardBg else AccentDeep,
                    modifier = Modifier
                        .luminaClickable(
                            pressScale = 0.9f,
                            haptic = LuminaHaptic.Tick,
                            shape = RoundedCornerShape(999.dp),
                            rippleColor = if (active) CardBg else AccentDeep,
                        ) {
                            templateName = t.name
                            baseUrl = t.baseUrl
                            model = t.model
                        }
                        .background(if (active) Accent else CardBg, RoundedCornerShape(999.dp))
                        .border(1.dp, if (active) Accent else DividerCream, RoundedCornerShape(999.dp))
                        .padding(horizontal = 11.dp, vertical = 6.dp),
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = baseUrl,
            onValueChange = { baseUrl = it },
            label = { Text("base_url（OpenAI 兼容）") },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("api_key") },
            visualTransformation = if (showKey) androidx.compose.ui.text.input.VisualTransformation.None
                else androidx.compose.ui.text.input.PasswordVisualTransformation(),
            trailingIcon = {
                Text(
                    if (showKey) "隐藏" else "显示",
                    fontSize = 11.sp, color = Accent, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .luminaClickable(haptic = LuminaHaptic.Tick) { showKey = !showKey }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            label = { Text("model") },
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .luminaClickable(
                    pressScale = 0.94f,
                    haptic = LuminaHaptic.Tap,
                    magnetic = true,
                    shape = RoundedCornerShape(999.dp),
                    rippleColor = CardBg,
                ) {
                    if (baseUrl.isBlank() || model.isBlank()) {
                        saved = "base_url 与 model 不能为空"
                    } else {
                        controller.saveLlmConfig(baseUrl, apiKey, model, templateName, state.cloudEnabled)
                        saved = "已保存 ✓"
                    }
                }
                .background(Accent, RoundedCornerShape(999.dp))
                .padding(horizontal = 24.dp, vertical = 11.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("保存配置", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = CardBg)
        }
        if (saved.isNotBlank()) {
            Text(saved, fontSize = 12.sp, color = InkTeal, modifier = Modifier.padding(top = 8.dp))
        }

        Spacer(Modifier.height(16.dp))
        // 连接测试：真实 ping 一次 chat.completions（文本 only，无图）
        Box(
            modifier = Modifier
                .luminaClickable(
                    enabled = state.cloudEnabled,
                    pressScale = 0.94f,
                    haptic = LuminaHaptic.Tap,
                    shape = RoundedCornerShape(999.dp),
                ) { controller.testLlmConnection() }
                .background(
                    if (state.cloudEnabled) PillActive else DividerCream,
                    RoundedCornerShape(999.dp),
                )
                .padding(horizontal = 20.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (state.cloudEnabled) "测试连接 LLM" else "先开云处理总开关",
                fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                color = if (state.cloudEnabled) InkTeal else SageText,
            )
        }
        if (state.testResult.isNotBlank()) {
            Text(state.testResult, fontSize = 12.sp, color = SageText,
                modifier = Modifier.padding(top = 8.dp))
        }
        }

        Spacer(Modifier.height(20.dp))
        // ── WebDAV Master 备份（M3-04，ADR-0003） ──
        val wd = state.webdav
        Text("WebDAV 备份（Master 终点）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkTeal)
        Spacer(Modifier.height(6.dp))
        SettingsPanel {
        // 本地记录的 baseURL/用户名回显；密码永不回显（只显示"已存"）
        var davUrl by remember(cfg) { mutableStateOf(wd?.baseUrl ?: "") }
        var davUser by remember(cfg) { mutableStateOf(wd?.username ?: "") }
        var davPass by remember(cfg) { mutableStateOf("") }
        OutlinedTextField(value = davUrl, onValueChange = { davUrl = it },
            label = { Text("WebDAV 地址（含目录根，如 https://…/dav/）") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = davUser, onValueChange = { davUser = it },
            label = { Text("账号") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = davPass, onValueChange = { davPass = it },
            label = { Text(if (wd != null) "密码（已保存，重填即覆盖）" else "密码") }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            PillButton(
                label = "保存 WebDAV",
                filled = true,
            ) { controller.saveWebDavConfig(davUrl, davUser, davPass) }
            Spacer(Modifier.width(12.dp))
            PillButton(
                label = "测试连接",
                filled = false,
            ) { if (wd == null && davPass.isBlank())
                    controller.saveWebDavConfig(davUrl, davUser, davPass)
                else if (wd != null && davPass.isBlank()) controller.testWebDavConnection()
                else { controller.saveWebDavConfig(davUrl, davUser, davPass); controller.testWebDavConnection() } }
        }
        if (wd != null && davPass.isBlank()) {
            Text(
                "已配置：${wd.baseUrl}（${wd.username}）",
                fontSize = 11.sp, color = CreamFaint, modifier = Modifier.padding(top = 6.dp),
            )
        }
        state.backup?.let { bk ->
            Spacer(Modifier.height(10.dp))
            when (bk.phase) {
                BackupPhase.RUNNING -> {
                    Text("备份中：${bk.done + bk.fail}/${bk.total}" +
                        (bk.currentItem?.let { " —— $it" } ?: ""), fontSize = 12.sp, color = SageText)
                    LinearProgressIndicator(
                        progress = { if (bk.total > 0) (bk.done + bk.fail).toFloat() / bk.total else 0f },
                        modifier = Modifier.fillMaxWidth(),
                        color = InkTeal, trackColor = DividerCream,
                    )
                }
                BackupPhase.VERIFIED -> {
                    Text(
                        "✓ ${bk.summary}　已核验可清出 ${bk.deletableNames.size} 项" +
                            "（eq. 远端存在且字节一致的 Master）",
                        fontSize = 12.sp, color = InkTeal, fontWeight = FontWeight.SemiBold,
                    )
                    if (bk.deletableNames.size > 0) {
                        Text(
                            "样本：${bk.deletableNames.take(3).joinToString(" · ")}" +
                                (if (bk.deletableNames.size > 3) " …" else ""),
                            fontSize = 11.sp, color = CreamFaint,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PillButton(label = "都留着，不删", filled = false) { controller.dismissWebDavCleanup() }
                        Spacer(Modifier.width(12.dp))
                        PillButton(label = "确认清出 ${bk.deletableNames.size} 张", filled = true) {
                            controller.confirmWebDavCleanup()
                        }
                    }
                    Text(
                        "清出 = 把已核验（上云比对通过）的 Master 从手机删除；NEF 体积大，先行清能腾很多空间。",
                        fontSize = 11.sp, color = CreamFaint, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "备份语义：全部 Master（JPEG+NEF）→ <base>/Lumina/Master/<日期>/；远端同名同大小即跳过（幂等）。",
            fontSize = 11.sp, color = CreamFaint,
        )
        }
        Spacer(Modifier.height(20.dp))
        // ── 图像生成端点（M4-01，合并进平台模板：选模板/保存 LLM 时一键并配，无独立表单） ──
        Text(
            "生成式卡出图（并入平台模板）",
            fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkTeal,
        )
        Spacer(Modifier.height(6.dp))
        val ig = state.imagegen
        var refMode by remember { mutableStateOf(com.lumina.imagegen.ImageGenPrefs.referenceMode(ctx)) }
        if (ig != null) {
            Text(
                "已并配：${ig.model} · ${ig.size} · ${ig.baseUrl.substringBeforeLast('/')}",
                fontSize = 12.sp, color = Accent,
            )
        } else {
            Text(
                "选择【智谱 GLM】模板并保存后，生图端点（glm-image · 3:5）自动一并配好（key 同平台两用）。",
                fontSize = 11.sp, color = CreamFaint,
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PillButton(label = "测试生图一次", filled = false) { controller.testImageGenConfig() }
            PillButton(label = "测试参考图", filled = false) { controller.testImageGenReference() }
        }
        Spacer(Modifier.height(10.dp))
        var watermarkOff by remember { mutableStateOf(!com.lumina.imagegen.ImageGenPrefs.watermarkEnabled(ctx)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("关闭 AI 生成水印", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = InkTeal)
                Text(
                    "需先在智谱控制台签署去水印声明；未签署时接口可能仍带「AI生成」水印（以控制台为准）",
                    fontSize = 10.5.sp, lineHeight = 15.sp, color = CreamFaint,
                )
            }
            LuminaSwitch(
                checked = watermarkOff,
                onCheckedChange = {
                    watermarkOff = it
                    com.lumina.imagegen.ImageGenPrefs.setWatermarkEnabled(ctx, !it)
                },
            )
        }
        Spacer(Modifier.height(6.dp))
        var hybrid by remember { mutableStateOf(com.lumina.imagegen.HybridPrefs.enabled(ctx)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("混合渲染（照片为锚）", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = InkTeal)
                Text(
                    "AI 只出纸面底图，真实照片本地贴回并做手撕边；glm-image 也能保住原图",
                    fontSize = 10.5.sp, lineHeight = 15.sp, color = CreamFaint,
                )
            }
            LuminaSwitch(
                checked = hybrid,
                onCheckedChange = {
                    hybrid = it
                    com.lumina.imagegen.HybridPrefs.setEnabled(ctx, it)
                },
            )
        }
        Spacer(Modifier.height(10.dp))
        var composition by remember { mutableStateOf(com.lumina.imagegen.HybridPrefs.composition(ctx)) }
        Text("底图构图", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = InkTeal)
        Text(
            "色场在哪一侧，照片就贴另一侧；“自动”按第 N 幕左右交替，整卷更有节奏",
            fontSize = 10.5.sp, lineHeight = 15.sp, color = CreamFaint,
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                com.lumina.work.HybridComposition.AUTO to "自动",
                com.lumina.work.HybridComposition.FIELD_LEFT to "色场在左",
                com.lumina.work.HybridComposition.FIELD_RIGHT to "色场在右",
            ).forEach { (value, label) ->
                ChoicePill(label = label, selected = composition == value) {
                    composition = value
                    com.lumina.imagegen.HybridPrefs.setComposition(ctx, value)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("参考图端点", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = InkTeal)
        Text(
            "图生图走 /images/edits：单图 image、多图 image[]；兼容 url 与 b64_json 返回",
            fontSize = 10.5.sp, lineHeight = 15.sp, color = CreamFaint,
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                com.lumina.imagegen.ReferenceMode.AUTO to "自动",
                com.lumina.imagegen.ReferenceMode.FORCE to "强制",
                com.lumina.imagegen.ReferenceMode.OFF to "关闭",
            ).forEach { (value, label) ->
                ChoicePill(label = label, selected = refMode == value) {
                    refMode = value
                    com.lumina.imagegen.ImageGenPrefs.setReferenceMode(ctx, value)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        val editLikely = ig != null && com.lumina.imagegen.ImageGenProtocol.isEditEndpoint(ig.baseUrl)
        Text(
            when (refMode) {
                com.lumina.imagegen.ReferenceMode.OFF -> "已关闭：只走文生图，不上传参考图。"
                com.lumina.imagegen.ReferenceMode.FORCE -> "强制：按 /images/edits 上传参考图；端点不支持会 404。"
                com.lumina.imagegen.ReferenceMode.AUTO ->
                    if (editLikely) "自动：当前端点/模型支持图生图，会带参考图上传。"
                    else "自动：当前 URL/模型看起来是纯文生图，不会上传参考图；支持图生图时选「强制」或换 /images/edits 地址。"
            },
            fontSize = 10.5.sp, lineHeight = 15.sp, color = CreamFaint,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "生成卡（scenes/pixel/gc-minimal 等）跑完标注/文案后，将按 SKILL 工作流出一张 3:5 纸刊海报存 Work 层；作者署名：Visual Skill by @Zeejay0（个人非商业）。",
            fontSize = 11.sp, color = CreamFaint,
        )
        Spacer(Modifier.height(16.dp))
        Text("明细日志（最近 200 内）", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = InkTeal)
        if (state.ledgerRecent.isEmpty()) {
            Text("还没有云端调用", fontSize = 12.sp, color = CreamFaint)
        } else {
            state.ledgerRecent.forEach { line ->
                Text(line, fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = SageText)
            }
        }
        Spacer(Modifier.height(20.dp))
        Text("关于", fontSize = 11.sp, color = Accent)
        Spacer(Modifier.height(6.dp))
        SettingsPanel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("版本", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = InkTeal)
                Spacer(Modifier.weight(1f))
                Text("v$versionName", fontSize = 11.sp, color = CreamFaint)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "联网仅指向你配置的模型 API 域；无自有服务器；无定位 / 相机 / 麦克风权限。",
                fontSize = 10.5.sp, lineHeight = 16.sp, color = CreamFaint,
            )
        }
        Spacer(Modifier.height(28.dp))
    }
}
