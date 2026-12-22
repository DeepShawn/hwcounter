@file:OptIn(ExperimentalMaterial3Api::class)

package com.deepshawn.hwcounter.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.Alignment
import com.deepshawn.hwcounter.ui.components.glass
import com.kyant.backdrop.backdrops.layerBackdrop
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.deepshawn.hwcounter.data.AppData
import com.deepshawn.hwcounter.data.AppViewModel
import com.deepshawn.hwcounter.data.Settings
import com.deepshawn.hwcounter.ui.components.Confetti
import com.deepshawn.hwcounter.ui.liquid.TextButton
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.MaterialTheme
import com.deepshawn.hwcounter.ui.screens.AssignmentScreen
import com.deepshawn.hwcounter.ui.screens.HomeScreen
import com.deepshawn.hwcounter.ui.screens.LiveScanScreen
import com.deepshawn.hwcounter.ui.screens.SeatingScreen
import com.deepshawn.hwcounter.ui.screens.RecognizeScreen
import com.deepshawn.hwcounter.ui.screens.ScoresScreen
import com.deepshawn.hwcounter.ui.screens.SettingsScreen
import com.deepshawn.hwcounter.ui.screens.PaperCountScreen
import com.deepshawn.hwcounter.ui.screens.SpineScreen
import com.deepshawn.hwcounter.ui.screens.StackCountScreen
import com.deepshawn.hwcounter.ui.screens.StatsScreen
import com.deepshawn.hwcounter.ui.screens.StudentDetailScreen
import com.deepshawn.hwcounter.ui.screens.StudentsScreen
import com.deepshawn.hwcounter.ui.screens.VoiceScreen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.io.File

sealed interface Route {
    data object Home : Route
    data object Students : Route
    data object Scores : Route
    data object Stats : Route
    data object Settings : Route
    /** 设置的二级页面 */
    data class SettingsPage(val key: String) : Route
    data class Assign(val id: String) : Route
    data class Grading(val assignmentId: String) : Route
    data class Recognize(val assignmentId: String, val uris: List<Uri>) : Route
    data class Live(val assignmentId: String) : Route
    data class Stack(val assignmentId: String?) : Route
    data class Spine(val assignmentId: String) : Route
    data class Paper(val assignmentId: String?) : Route
    data class Voice(val assignmentId: String) : Route
    data class StudentDetail(val id: String) : Route
    data object Seating : Route
    data class Draft(val id: String) : Route
    data object Drafts : Route
    data class StatTable(val draftId: String?) : Route
    data class Group(val name: String) : Route
    data object Exams : Route
    data class Exam(val id: String) : Route
    data class ExamReport(val id: String) : Route
    data class ExamImport(val examId: String?) : Route
    data class BatchScore(val ids: List<String> = emptyList(), val reason: String = "") : Route
    data class Ledger(val studentId: String? = null) : Route
    data object Settlement : Route
    /** 积分重置页：本轮进度、每月定期重置、立即重置 / 按作业重置、重置记录 */
    data object Reset : Route
    data class SettleRegister(val id: String) : Route
    data class Personal(val id: String) : Route
    /** 个股详情：metric 0 关注度、1 信誉分 */
    data class Stock(val id: String, val metric: Int = 0) : Route
    /** 小组个股：metric 0 小组关注度、1 小组信誉分、2 小组综合分 */
    data class GroupStock(val name: String, val metric: Int = 2) : Route
    /** 管理员：用户与邀请码 */
    data object Accounts : Route
    /** 登录 / 注册：mode 0 登录、1 注册 */
    data class Auth(val mode: Int = 0) : Route
    /** 炒股：选股与下单 */
    data class TradeOrder(val symbol: String? = null, val side: String = "buy") : Route
}

/** 截图测试用：启动时直接打开的页面 */
internal object ShotHooks { var start: List<Route>? = null }

class Nav(private val stack: MutableList<Route>, private val canOpen: (Route) -> Boolean = { true }) {
    val current: Route get() = stack.last()
    val depth: Int get() = stack.size
    fun push(r: Route) { if (canOpen(r)) stack.add(r) }
    fun pop(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false
    fun replace(r: Route) { stack.removeAt(stack.lastIndex); stack.add(r) }
    fun tab(r: Route) { if (canOpen(r)) { stack.clear(); stack.add(r) } }
}

/** 全局 UI 工具：提示/撤销/彩带/反馈 */
class UiKit(
    val vm: AppViewModel,
    val nav: Nav,
    private val snack: SnackbarHostState,
    private val scope: CoroutineScope,
    private val ctx: Context,
    private val settings: () -> Settings,
    val celebrate: () -> Unit,
) {
    fun toast(msg: String) {
        scope.launch {
            snack.currentSnackbarData?.dismiss()
            snack.showSnackbar(msg, duration = SnackbarDuration.Short)
        }
    }

    /** 部分系统没有相册或文档提供程序，也可能限制第三方应用调起它们。 */
    fun openSystemUi(name: String = "文件选择器", open: () -> Unit) {
        try {
            open()
        } catch (_: android.content.ActivityNotFoundException) {
            toast("未找到可用的$name")
        } catch (_: SecurityException) {
            toast("无法打开${name}，请检查系统权限")
        } catch (_: IllegalArgumentException) {
            toast("系统不支持此操作，请更换$name")
        } catch (_: IllegalStateException) {
            toast("暂时无法打开${name}，请重试")
        }
    }

    fun undoable(msg: String) {
        scope.launch {
            snack.currentSnackbarData?.dismiss()
            val r = snack.showSnackbar(msg, actionLabel = "撤销", duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) vm.undo()
        }
    }

    fun haptic(strong: Boolean = false) {
        if (!settings().haptic) return
        try {
            val v: Vibrator = if (Build.VERSION.SDK_INT >= 31) {
                (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            v.vibrate(VibrationEffect.createOneShot(if (strong) 60 else 18, if (strong) 255 else 120))
        } catch (_: Exception) {
        }
    }

    private val tone by lazy { runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 70) }.getOrNull() }

    fun beep(ok: Boolean = true) {
        if (!settings().sound) return
        tone?.startTone(if (ok) ToneGenerator.TONE_PROP_BEEP else ToneGenerator.TONE_PROP_NACK, 120)
    }
}

val LocalKit = staticCompositionLocalOf<UiKit> { error("no kit") }

@Composable
fun App(vm: AppViewModel, data: AppData) {
    val stack = remember { mutableStateListOf<Route>().apply { addAll(ShotHooks.start ?: listOf(Route.Home)) } }
    val snack = remember { SnackbarHostState() }
    val readOnly by vm.readOnly.collectAsStateWithLifecycle()
    // 预览模式下，只用于登记/计数的页面不让进
    val nav = remember {
        Nav(stack) { r ->
            val editOnly = r is Route.Recognize || r is Route.Live || r is Route.Voice || r is Route.Spine || r is Route.Stack || r is Route.Paper || r is Route.Seating ||
                r is Route.Draft || r is Route.Drafts || r is Route.StatTable || r is Route.BatchScore
            when {
                editOnly && vm.readOnly.value -> { vm.notices.tryEmit("预览模式：登录后才能使用"); false }
                // 预览模式不显示名单页（统计/热力图照常显示）
                r is Route.Students && vm.readOnly.value -> { vm.notices.tryEmit("预览模式：登录后才能查看名单"); false }
                else -> true
            }
        }
    }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var confetti by remember { mutableIntStateOf(0) }
    val latestData by androidx.compose.runtime.rememberUpdatedState(data)
    val kit = remember {
        UiKit(vm, nav, snack, scope, ctx, { latestData.settings }) {
            if (latestData.settings.confetti) confetti++
        }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) { vm.notices.collect { kit.toast(it) } }

    BackHandler(enabled = stack.size > 1) { nav.pop() }
    // 回到根后再按返回：若不在首页则先回首页
    BackHandler(enabled = stack.size == 1 && stack[0] != Route.Home) { nav.tab(Route.Home) }

    // 退出登录回到预览时，如果正停在名单页，回首页
    androidx.compose.runtime.LaunchedEffect(readOnly) { if (readOnly && stack.any { it is Route.Students }) { stack.clear(); stack.add(Route.Home) } }

    val current = stack.last()
    val screenState = rememberSaveableStateHolder()
    // 已经返回（出栈）的二级页面不再保留状态，下次打开是新的
    val savedKeys = remember { mutableSetOf<String>() }
    stack.forEachIndexed { i, r -> if (i > 0) savedKeys += "${i + 1}|$r" }
    androidx.compose.runtime.LaunchedEffect(stack.toList()) {
        val live = stack.mapIndexed { i, r -> "${i + 1}|$r" }.toSet()
        savedKeys.filter { it !in live }.forEach { screenState.removeState(it); savedKeys -= it }
    }
    val topLevel = current is Route.Home || current is Route.Students || current is Route.Scores || current is Route.Stats || current is Route.Settings
    val ui = com.deepshawn.hwcounter.ui.theme.LocalUiPrefs.current
    val backdrop = com.kyant.backdrop.backdrops.rememberLayerBackdrop()
    val glassBg = com.kyant.backdrop.backdrops.rememberLayerBackdrop()
    val capturePage = ui.glassOn && (topLevel || !ui.native)
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // 底栏页面：内容从玻璃底栏下穿过，需要留出底栏高度；二级页面：整体避开系统导航条
    val navSpace = if (ui.native) 72.dp else 92.dp
    val bottomInset = (if (topLevel) navSpace + navBottom else 16.dp) + (if (readOnly) 44.dp else 0.dp)
    val surface = MaterialTheme.colorScheme.surface

    CompositionLocalProvider(LocalKit provides kit) {
        val appContent: @Composable BoxScope.() -> Unit = {
            // 页面内容：记录成玻璃的背景层（玻璃关闭时不记录，省一次绘制）
            Box(
                Modifier.fillMaxSize()
                    .then(if (capturePage) Modifier.layerBackdrop(backdrop) else Modifier)
                    .background(surface),
            ) {
                // 液态玻璃：页面背后铺柔光背景，卡片 / 选项卡从这一层取样做毛玻璃
                if (ui.glassOn) com.deepshawn.hwcounter.ui.components.GlassBackground(Modifier.fillMaxSize().layerBackdrop(glassBg))
                CompositionLocalProvider(
                    com.deepshawn.hwcounter.ui.components.LocalBottomInset provides bottomInset,
                    com.deepshawn.hwcounter.ui.components.LocalGlassBg provides (if (ui.glassOn) glassBg else null),
                ) {
                    // 每一层页面都保存状态（选项卡、子栏目、滚动位置）：进下一级再返回时停在原来的位置
                    val content: @Composable (Route, Int) -> Unit = { route, depth ->
                        if (route in listOf(Route.Home, Route.Students, Route.Scores, Route.Stats, Route.Settings)) {
                            screenState.SaveableStateProvider(if (depth <= 1) route.toString() else "$depth|$route") { RouteContent(route, vm, data) }
                        } else Box(Modifier.fillMaxSize().navigationBarsPadding()) {
                            screenState.SaveableStateProvider("$depth|$route") { RouteContent(route, vm, data) }
                        }
                    }
                    val ultra = ui.ultra
                    if (ui.motion) {
                        AnimatedContent(
                            targetState = Pair(current, stack.size),
                            transitionSpec = {
                                val forward = targetState.second > initialState.second
                                val back = targetState.second < initialState.second
                                // 固定时长的缓动曲线（约 0.3 秒，没有弹簧的长尾）；旧页面完全淡出，不留重影
                                val ease = androidx.compose.animation.core.FastOutSlowInEasing
                                val slide = tween<androidx.compose.ui.unit.IntOffset>(300, easing = ease)
                                // 性能模式：弹簧翻页，下层页面缩小后退形成纵深；切换底栏时轻微缩放淡入
                                val pageSpring = androidx.compose.animation.core.spring<androidx.compose.ui.unit.IntOffset>(dampingRatio = 0.86f, stiffness = 380f)
                                val scaleSpring = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.86f, stiffness = 380f)
                                val transition = when {
                                    ultra && forward -> (slideInHorizontally(pageSpring) { it } + fadeIn(tween(200, easing = ease))) togetherWith
                                        (slideOutHorizontally(pageSpring) { -it / 4 } + scaleOut(scaleSpring, 0.9f) + fadeOut(tween(260)))
                                    ultra && back -> (slideInHorizontally(pageSpring) { -it / 4 } + scaleIn(scaleSpring, 0.9f) + fadeIn(tween(240, easing = ease))) togetherWith
                                        (slideOutHorizontally(pageSpring) { it } + fadeOut(tween(260)))
                                    ultra -> (fadeIn(tween(240, delayMillis = 40, easing = ease)) + scaleIn(scaleSpring, 0.96f)) togetherWith (fadeOut(tween(140)) + scaleOut(scaleSpring, 1.02f))
                                    forward -> (slideInHorizontally(slide) { it } + fadeIn(tween(220, easing = ease))) togetherWith
                                        (slideOutHorizontally(slide) { -it / 3 } + fadeOut(tween(200)))
                                    back -> (slideInHorizontally(slide) { -it / 3 } + fadeIn(tween(240, easing = ease))) togetherWith
                                        (slideOutHorizontally(slide) { it } + fadeOut(tween(220)))
                                    else -> fadeIn(tween(200, delayMillis = 60, easing = ease)) togetherWith fadeOut(tween(110))
                                }
                                transition.apply { targetContentZIndex = if (back) -1f else 1f }.using(null)
                            },
                            label = "nav",
                        ) { (route, depth) -> content(route, depth) }
                    } else {
                        // 动效关闭：直接切换，不保留两份页面，切换最快
                        androidx.compose.runtime.key(current, stack.size) { content(current, stack.size) }
                    }
                }
            }
            // 悬浮层：提示、预览横幅、液态玻璃底栏（不在背景层内，避免自我采样）
            CompositionLocalProvider(com.deepshawn.hwcounter.ui.components.LocalBackdrop provides (if (capturePage) backdrop else null)) {
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (ui.native) com.deepshawn.hwcounter.ui.liquid.LiquidNoticeHost(snack)
                    else SnackbarHost(snack) { GlassSnackbar(it) }
                    if (readOnly && nav.current !is Route.Auth && nav.current !is Route.TradeOrder) { val mem = vm.sync.isMember; PreviewBanner(mem) { if (mem) nav.tab(Route.Stats) else nav.push(Route.Auth()) } }
                    if (topLevel) GlassTabBar(
                        tabs = tabs.filter { !(readOnly && it.route == Route.Students) },
                        current = current,
                    ) { t -> if (current != t.route) { kit.haptic(); nav.tab(t.route) } }
                }
            }
            if (!ui.lowPerf) Confetti(confetti)
            // 新手引导：第一次打开时显示，可跳过（设置 → 新手引导 可再看）
            if (!ui.onboarded) com.deepshawn.hwcounter.ui.components.Onboarding { com.deepshawn.hwcounter.ui.theme.UiPrefsStore.update(ctx) { it.copy(onboarded = true) } }
            com.deepshawn.hwcounter.ui.screens.CloudConflictDialog(vm)
            com.deepshawn.hwcounter.update.UpdateHost()
        }
        // 原样式的对话框和面板依赖根 Scaffold 登记并绘制弹层。
        top.yukonga.miuix.kmp.basic.Scaffold(containerColor = surface, contentWindowInsets = WindowInsets(0)) {
            Box(Modifier.fillMaxSize(), content = appContent)
        }
    }
}

/** 液态玻璃底部导航：悬浮胶囊，选中项的淡色胶囊会滑动；按住底栏左右拖动即可切换页面 */
@Composable
private fun GlassTabBar(tabs: List<Tab>, current: Route, onSelect: (Tab) -> Unit) {
    if (com.deepshawn.hwcounter.ui.liquid.liquidOn()) {
        // 原生 LiquidUI 样式：标签栏
        val sel = tabs.indexOfFirst { it.route == current }.coerceAtLeast(0)
        val items = androidx.compose.runtime.remember(tabs) { tabs.map { com.deepshawn.hwcounter.ui.liquid.LgTab(it.label, it.iconSel) } }
        com.deepshawn.hwcounter.ui.liquid.LgTabBar(
            items, sel, { i -> tabs.getOrNull(i)?.let(onSelect) },
            Modifier.padding(horizontal = 18.dp).widthIn(max = 520.dp).fillMaxWidth(),
        )
        return
    }
    val colors = top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(34.dp)
    val selected = tabs.indexOfFirst { it.route == current }.coerceAtLeast(0)
    com.deepshawn.hwcounter.ui.components.SlidingSegments(
        tabs.size, selected, { i -> tabs.getOrNull(i)?.let(onSelect) },
        Modifier.padding(horizontal = 18.dp).widthIn(max = 520.dp).fillMaxWidth().height(68.dp)
            .glass(shape = shape, refraction = 22.dp)
            .padding(6.dp),
        thumb = { m -> androidx.compose.foundation.layout.Box(m.clip(androidx.compose.foundation.shape.RoundedCornerShape(28.dp)).background(colors.primary.copy(alpha = 0.14f))) },
    ) { st ->
        androidx.compose.foundation.layout.Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            tabs.forEachIndexed { i, t ->
                val sel = i == st.hot
                val fg = if (sel) colors.primary else colors.onSurfaceVariantSummary
                androidx.compose.foundation.layout.Column(
                    Modifier.weight(1f).fillMaxSize()
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(28.dp))
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                        ) { onSelect(t) }
                        .semantics { this.selected = i == selected; this.role = androidx.compose.ui.semantics.Role.Tab },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                ) {
                    val bump by androidx.compose.animation.core.animateFloatAsState(if (sel) 1.12f else 1f, com.deepshawn.hwcounter.ui.components.Springs.bouncy, label = "tabIcon")
                    val tint by androidx.compose.animation.animateColorAsState(fg, label = "tabTint")
                    Icon(if (sel) t.iconSel else t.icon, t.label, tint = tint, modifier = Modifier.size(24.dp).graphicsLayer { scaleX = bump; scaleY = bump })
                    Text(t.label, color = fg, fontSize = 11.sp, fontWeight = if (sel) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal)
                }
            }
        }
    }
}

@Composable
private fun GlassSnackbar(data: androidx.compose.material3.SnackbarData) {
    val colors = MaterialTheme.colorScheme
    androidx.compose.foundation.layout.Row(
        Modifier.padding(horizontal = 24.dp, vertical = 8.dp).widthIn(max = 520.dp)
            .glass(shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp), tint = colors.surfaceContainerHighest, refraction = 10.dp)
            .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(data.visuals.message, Modifier.weight(1f, fill = false).padding(vertical = 8.dp), fontSize = 14.sp, color = colors.onSurface, maxLines = 3)
        data.visuals.actionLabel?.let { label ->
            TextButton(onClick = { data.performAction() }) { Text(label, color = colors.primary, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold) }
        } ?: Spacer(Modifier.width(12.dp))
    }
}

@Composable
private fun RouteContent(route: Route, vm: AppViewModel, data: AppData) {
    when (route) {
        Route.Home -> HomeScreen(vm, data)
        Route.Students -> StudentsScreen(vm, data)
        Route.Scores -> ScoresScreen(vm, data)
        Route.Stats -> StatsScreen(vm, data)
        Route.Settings -> SettingsScreen(vm, data)
        is Route.SettingsPage -> SettingsScreen(vm, data, route.key)
        is Route.Assign -> AssignmentScreen(vm, data, route.id)
        is Route.Grading -> com.deepshawn.hwcounter.ui.screens.GradingScreen(vm, data, route.assignmentId)
        is Route.Recognize -> RecognizeScreen(vm, data, route.assignmentId, route.uris)
        is Route.Live -> LiveScanScreen(vm, data, route.assignmentId)
        is Route.Stack -> StackCountScreen(vm, data, route.assignmentId)
        is Route.Spine -> SpineScreen(vm, data, route.assignmentId)
        is Route.Paper -> PaperCountScreen(vm, data, route.assignmentId)
        is Route.Voice -> VoiceScreen(vm, data, route.assignmentId)
        is Route.StudentDetail -> StudentDetailScreen(vm, data, route.id)
        Route.Seating -> SeatingScreen(vm, data)
        is Route.Draft -> com.deepshawn.hwcounter.ui.screens.DraftScreen(vm, data, route.id)
        Route.Drafts -> com.deepshawn.hwcounter.ui.screens.DraftListScreen(vm, data)
        is Route.StatTable -> com.deepshawn.hwcounter.ui.screens.StatTableScreen(vm, data, route.draftId)
        is Route.Group -> com.deepshawn.hwcounter.ui.screens.GroupDetailScreen(vm, data, route.name)
        Route.Exams -> com.deepshawn.hwcounter.ui.screens.ExamListScreen(vm, data)
        is Route.ExamReport -> com.deepshawn.hwcounter.ui.screens.ExamAnalysisScreen(vm, data, route.id)
        is Route.Exam -> com.deepshawn.hwcounter.ui.screens.ExamDetailScreen(vm, data, route.id)
        is Route.ExamImport -> com.deepshawn.hwcounter.ui.screens.ExamImportScreen(vm, data, route.examId)
        is Route.BatchScore -> com.deepshawn.hwcounter.ui.screens.BatchScoreScreen(vm, data, route.ids, route.reason)
        is Route.Ledger -> com.deepshawn.hwcounter.ui.screens.LedgerScreen(vm, data, route.studentId)
        Route.Settlement -> com.deepshawn.hwcounter.ui.screens.SettlementScreen(vm, data)
        Route.Reset -> com.deepshawn.hwcounter.ui.screens.ResetScreen(vm, data)
        is Route.SettleRegister -> com.deepshawn.hwcounter.ui.screens.SettleRegisterScreen(vm, data, route.id)
        is Route.Personal -> com.deepshawn.hwcounter.ui.screens.PersonalReportScreen(vm, data, route.id)
        is Route.Stock -> com.deepshawn.hwcounter.ui.screens.StockDetailScreen(vm, data, route.id, route.metric)
        is Route.GroupStock -> com.deepshawn.hwcounter.ui.screens.GroupStockDetailScreen(vm, data, route.name, route.metric)
        is Route.Accounts -> com.deepshawn.hwcounter.ui.screens.AccountsScreen(vm, data)
        is Route.Auth -> com.deepshawn.hwcounter.ui.screens.AuthScreen(vm, route.mode)
        is Route.TradeOrder -> com.deepshawn.hwcounter.ui.screens.TradeOrderScreen(vm, data, route.symbol, route.side)
    }
}

private data class Tab(val route: Route, val label: String, val icon: ImageVector, val iconSel: ImageVector)

private val tabs = listOf(
    Tab(Route.Home, "首页", Icons.Outlined.Home, Icons.Filled.Home),
    Tab(Route.Students, "名单", Icons.Outlined.People, Icons.Filled.People),
    Tab(Route.Scores, "积分", Icons.Outlined.EmojiEvents, Icons.Filled.EmojiEvents),
    Tab(Route.Stats, "统计", Icons.Outlined.Insights, Icons.Filled.Insights),
    Tab(Route.Settings, "设置", Icons.Outlined.Settings, Icons.Filled.Settings),
)

/** 拍照 / 相册多选 */
class PhotoLauncher(val takePhoto: () -> Unit, val pickGallery: () -> Unit)

@Composable
fun rememberPhotoLauncher(onPhotos: (List<Uri>) -> Unit): PhotoLauncher {
    val ctx = LocalContext.current
    val kit = LocalKit.current
    var pending by remember { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = pending
        pending = null
        if (ok && u != null) onPhotos(listOf(u))
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(20)) { list ->
        if (list.isNotEmpty()) onPhotos(list)
    }
    fun launchCamera() = kit.openSystemUi("相机") {
        val dir = File(ctx.cacheDir, "photos")
        if (!dir.isDirectory && !dir.mkdirs()) {
            kit.toast("无法创建照片目录，请检查存储空间")
            return@openSystemUi
        }
        val f = File(dir, "hw_${System.currentTimeMillis()}.jpg")
        val u = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
        pending = u
        camera.launch(u)
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera() else kit.toast("需要相机权限才能拍照")
    }
    return remember(camera, gallery, perm) {
        PhotoLauncher(
            takePhoto = {
                if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchCamera()
                else kit.openSystemUi("相机授权") { perm.launch(Manifest.permission.CAMERA) }
            },
            pickGallery = {
                kit.openSystemUi("相册") { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            },
        )
    }
}

/** 预览模式横幅：未登录时只读 */
@Composable
private fun PreviewBanner(member: Boolean = false, onLogin: () -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier.padding(bottom = 8.dp)
            .glass(shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp), tint = androidx.compose.ui.graphics.Color(0xFFFFF4E5), refraction = 8.dp, elevated = false)
            .clickable { onLogin() }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Text(if (member) "普通用户 · 只读　" else "预览模式 · 只读　", color = androidx.compose.ui.graphics.Color(0xFF6B4300), fontSize = 13.sp)
        Text(if (member) "统计 → 股票 → 炒股 ›" else "登录后可修改 ›", color = androidx.compose.ui.graphics.Color(0xFF6B4300), fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    }
}
