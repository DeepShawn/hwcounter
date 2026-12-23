package com.deepshawn.hwcounter.shots

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import com.deepshawn.hwcounter.cloud.Trade
import com.deepshawn.hwcounter.data.*
import com.deepshawn.hwcounter.ui.App
import com.deepshawn.hwcounter.ui.Route
import com.deepshawn.hwcounter.ui.ShotHooks
import com.deepshawn.hwcounter.ui.screens.TradeData
import com.deepshawn.hwcounter.ui.screens.tradeFake
import com.deepshawn.hwcounter.ui.theme.HwTheme
import com.deepshawn.hwcounter.ui.theme.UiPrefs
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 登录 / 注册页、选股下单页的截图（不连网：行情用假数据） */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class AuthTradeShotsTest {
    @get:Rule val rule = createComposeRule()
    private val out = File(System.getProperty("shots.dir") ?: "build/shots").apply { mkdirs() }

    private fun data(dark: Int): AppData {
        val names = listOf("张锦宇", "李子涵", "林静", "王芳", "冉浩", "周杰")
        val st = names.mapIndexed { i, n -> Student(id = "s$i", no = "%02d".format(i + 1), name = n, group = listOf("生物组", "化学组", "语文组")[i % 3]) }
        return AppData(classes = listOf(SchoolClass(id = "c1", name = "高二（2）班", students = st)), currentClassId = "c1", settings = Settings(onboarded = true, dark = dark))
    }

    private fun save(name: String) { rule.waitForIdle(); rule.onRoot().captureRoboImage(File(out, "$name.png").absolutePath) }
    private fun click(text: String) = rule.onAllNodes(hasText(text) and hasClickAction()).onFirst().performClick()
    private fun scroll() { rule.onRoot().performTouchInput { swipeUp(startY = bottom * 0.78f, endY = top + bottom * 0.2f, durationMillis = 400) }; rule.waitForIdle() }

    private fun start(dark: Int, routes: List<Route>, ui: UiPrefs = UiPrefs(onboarded = true)) {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = AppViewModel(app)
        com.deepshawn.hwcounter.ui.theme.UiPrefsStore.update(app) { ui }
        ShotHooks.start = routes
        val d = data(dark)
        rule.setContent { HwTheme(d.settings.theme, dark, 1, false, com.deepshawn.hwcounter.ui.theme.UiPrefsStore.prefs) { App(vm, d) } }
    }

    @After fun reset() { ShotHooks.start = null; tradeFake = null }

    private fun auth(prefix: String, dark: Int) {
        start(dark, listOf(Route.Settings, Route.Auth(0)))
        save("${prefix}_auth_login")
        click("去注册"); save("${prefix}_auth_register_invite")
        click("老师"); save("${prefix}_auth_register_teacher")
        click("学生 / 家长"); scroll(); save("${prefix}_auth_register_invite_2")
    }
    @Test fun authLight() = auth("light", 1)
    @Test fun authDark() = auth("dark", 2)
    @Test fun nativeAuthDark() {
        start(2, listOf(Route.Settings, Route.Auth(0)), UiPrefs(onboarded = true, native = true))
        save("native_auth_dark")
        click("去注册")
        click("老师")
        rule.onNode(hasContentDescription("邮箱") and hasSetTextAction()).performTextReplacement("teacher@example.org")
        rule.onNode(hasContentDescription("邮箱") and hasSetTextAction()).assertExists()
    }

    private fun trade(prefix: String, dark: Int) {
        val prices = listOf("生物组" to 24.09, "化学组" to 18.6, "语文组" to 16.44).map { (g, v) -> Trade.Price("GA:c1/$g", g, "GA", v) } +
            listOf("张锦宇" to 92.4, "李子涵" to 85.2, "林静" to 77.0, "王芳" to 64.3, "冉浩" to 58.1, "周杰" to 81.6).mapIndexed { i, (n, v) -> Trade.Price("C:s$i", n, "C", v) }
        tradeFake = TradeData(Trade.Me(role = "member", userId = "u1", username = "zhang", displayName = "张三家长", cash = 10_000.0), prices, listOf(Trade.Position("C:s1", 20, 80.0)))
        start(dark, listOf(Route.Stats, Route.TradeOrder(null, "buy")))
        save("${prefix}_trade_pick")
        click("小组关注"); save("${prefix}_trade_pick_groups")
        click("生物组"); save("${prefix}_trade_order"); scroll(); save("${prefix}_trade_order_2")
        click("限价单"); save("${prefix}_trade_order_limit")
    }
    @Test fun tradeLight() = trade("light", 1)

    @Test fun orderFormValidatesMarketAndLimitOrders() = checkOrderForm(UiPrefs(onboarded = true))

    @Test fun liquidUiOrderFormValidatesMarketAndLimitOrdersInLowPerformanceMode() =
        checkOrderForm(UiPrefs(onboarded = true, lowPerf = true, native = true))

    @Test fun largeShortSaleInOriginalStyle() = checkLargeShortSale(liquid = false)

    @Test fun largeShortSaleInLiquidUi() = checkLargeShortSale(liquid = true)

    private fun checkLargeShortSale(liquid: Boolean) {
        tradeFake = TradeData(
            me = Trade.Me(role = "member", userId = "u1", cash = 143_881_559.33),
            prices = listOf(Trade.Price("A:s0", "张锦宇", "A", price = 51.51)),
        )
        start(2, listOf(Route.Stats, Route.TradeOrder("A:s0", "sell")), UiPrefs(onboarded = true, native = liquid))
        val list = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex))
        list.performScrollToKey("form")
        rule.onNode(hasText("单笔上限", substring = true)).assertDoesNotExist()
        for ((label, qty) in listOf("1/4" to 349159, "1/2" to 698318, "最多" to 1396637)) {
            click(label)
            rule.onNode(hasText(qty.toString()) and hasSetTextAction()).assertExists()
        }
        list.performScrollToKey("go")
        rule.onNodeWithText("%,.2f".format(71_940_771.87)).assertExists()
        rule.onNodeWithText("%,.2f".format(215_822_331.20)).assertExists()
        rule.onNodeWithText("数量须为正整数").assertDoesNotExist()
        rule.onNode(hasText("卖出做空 1396637 股") and hasClickAction()).assertIsEnabled()
        if (liquid) save("native_short_sale_max")

        list.performScrollToKey("type")
        click("限价单")
        list.performScrollToKey("form")
        rule.onNode(hasContentDescription("限价") and hasSetTextAction()).performTextReplacement("100.00")
        rule.onNode(hasText("单笔上限", substring = true)).assertDoesNotExist()
        click("最多")
        list.performScrollToKey("go")
        rule.onNode(hasText("卖出做空 719407 股") and hasClickAction()).assertIsEnabled()
    }

    private fun checkOrderForm(ui: UiPrefs) {
        tradeFake = TradeData(
            me = Trade.Me(role = "member", userId = "u1", cash = 100.0),
            prices = listOf(Trade.Price("C:s0", "张锦宇", "C", price = 5.0)),
            positions = listOf(Trade.Position("C:s0", qty = 20, avgPrice = 5.0)),
        )
        start(1, listOf(Route.Stats, Route.TradeOrder(null, "buy")), ui)
        click("张锦宇")

        val list = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex))
        fun checkButton(label: String, enabled: Boolean) {
            list.performScrollToKey("go")
            val button = rule.onNode(hasText(label) and hasClickAction())
            if (enabled) button.assertIsEnabled() else button.assertIsNotEnabled()
        }

        checkButton("买入 10 股", true)
        list.performScrollToKey("type")
        click("限价单")
        rule.onNode(hasContentDescription("限价") and hasSetTextAction()).performTextReplacement("20.00")
        // 当前价 5 元、现金 100 元。限价 20 元的 10 股买单可按当前价成交。
        checkButton("买入 10 股", true)
        list.performScrollToKey("side")
        click("卖出")
        list.performScrollToKey("type")
        click("市价单")
        checkButton("卖出 10 股", true)
        list.performScrollToKey("form")
        rule.onNode(hasText("10") and hasSetTextAction()).performTextReplacement("1000001")
        checkButton("卖出并做空 1000001 股", true)
        list.performScrollToKey("form")
        rule.onNode(hasText("1000001") and hasSetTextAction()).performTextReplacement("0")
        list.performScrollToKey("go")
        rule.onAllNodes(hasText("卖出") and hasClickAction()).onLast().assertIsNotEnabled()
        val quantityError = rule.onNodeWithText("数量须为正整数")
        quantityError.assertExists()
        list.performScrollToKey("form")
        rule.onNode(hasText("0") and hasSetTextAction()).performTextReplacement("1")
        checkButton("卖出 1 股", true)
        quantityError.assertDoesNotExist()
        if (ui.lowPerf) save("native_trade_order_light")
    }

    @Test fun validTeacherEmailClearsErrorAndEnablesRegistration() {
        start(1, listOf(Route.Settings, Route.Auth(1)))
        click("老师")
        fun field(label: String) = rule.onNode(hasContentDescription(label) and hasSetTextAction())
        val submit = rule.onNode(hasText("注册老师账号") and hasClickAction())

        field("密码").performTextReplacement("Example7!")
        field("确认密码").performTextReplacement("Example7!")
        field("邮箱").performTextReplacement("student")
        rule.onNodeWithText("邮箱格式不对").assertExists()
        submit.assertIsNotEnabled()
        field("邮箱").performTextReplacement("student@example.org")
        rule.onNodeWithText("邮箱格式不对").assertDoesNotExist()
        submit.assertIsEnabled()
    }

    /** 多级页面返回：统计 → 股票 → 炒股 → 下一级页面 → 返回，仍停在“炒股”，不回到第一级 */
    private fun backKeepsLevel(prefix: String, ui: UiPrefs) {
        start(1, listOf(Route.Stats), ui)
        click("股票"); rule.waitForIdle(); click("炒股"); rule.waitForIdle()
        check(rule.onAllNodes(hasText("模拟炒股")).fetchSemanticsNodes().isNotEmpty()) { "没有进到炒股" }
        click("去登录 / 注册"); rule.waitForIdle(); rule.mainClock.advanceTimeBy(1500)
        check(rule.onAllNodes(hasText("欢迎回来")).fetchSemanticsNodes().isNotEmpty()) { "没有打开登录页" }
        click("去注册"); rule.waitForIdle()
        rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("返回")).onFirst().performClick()
        rule.waitForIdle(); rule.mainClock.advanceTimeBy(1500); rule.waitForIdle()
        save("${prefix}_back_keeps_trade")
        check(rule.onAllNodes(hasText("模拟炒股")).fetchSemanticsNodes().isNotEmpty()) { "返回后跳回了第一级（行情）" }
    }
    @Test fun backKeepsLevelPlain() = backKeepsLevel("plain", UiPrefs(onboarded = true))
    @Test fun backKeepsLevelPerf() = backKeepsLevel("perf", UiPrefs(onboarded = true, perf = true))

    /** 只读（未登录预览 / 普通用户）时不能改积分规则、科目、理由，但能改主题等显示设置 */
    @Test fun readOnlyCannotChangeRules() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val vm = AppViewModel(app)
        check(vm.readOnly.value) { "未登录时应为只读" }
        val before = vm.data.value.settings
        vm.updateSettings { it.copy(rules = it.rules.copy(initial = before.rules.initial + 7, escalation = it.rules.escalation.copy(enabled = !it.rules.escalation.enabled))) }
        vm.updateSettings { it.copy(subjects = listOf("不该改")) }
        vm.updateSettings { it.copy(quickReasons = emptyList()) }
        val after = vm.data.value.settings
        check(after.rules == before.rules && after.subjects == before.subjects && after.quickReasons == before.quickReasons) { "只读时规则被改了" }
        vm.updateSettings { it.copy(theme = "ocean", dark = 2) }
        check(vm.data.value.settings.theme == "ocean" && vm.data.value.settings.dark == 2) { "只读时应能改主题" }
    }

    /** 本机备份：立即备份、清空前自动备份、从备份恢复 */
    @Test fun localBackups() {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        java.io.File(app.filesDir, "backups").deleteRecursively()
        app.getSharedPreferences("local_backup", 0).edit().clear().commit()
        val vm = AppViewModel(app)
        @Suppress("UNCHECKED_CAST")
        (AppViewModel::class.java.getDeclaredField("_readOnly").apply { isAccessible = true }.get(vm) as kotlinx.coroutines.flow.MutableStateFlow<Boolean>).value = false
        // 在后台线程跑协程，主线程这边不停地处理消息（恢复时会切回主线程）
        fun <T> await(block: suspend () -> T): T {
            var out: Result<T>? = null
            kotlin.concurrent.thread { out = runCatching { kotlinx.coroutines.runBlocking { block() } } }
            repeat(400) { if (out == null) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) } }
            return out!!.getOrThrow()
        }
        fun pump() = repeat(30) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) }
        vm.update { data(1) }
        val first = await { vm.backupNow() }
        check(first != null && first.reason == com.deepshawn.hwcounter.data.LocalBackups.Reason.MANUAL && first.students == 6) { "立即备份失败：$first" }
        vm.update { it.copy(classes = it.classes.map { c -> c.copy(name = "改过的班") }) }
        pump()
        vm.resetAll()
        pump()
        check(vm.data.value.classes.isEmpty()) { "没有清空" }
        val l = vm.backups.list()
        check(l.size == 2 && l.first().reason == com.deepshawn.hwcounter.data.LocalBackups.Reason.BEFORE_RESET) { "清空前没有自动备份：${l.map { it.reason }}" }
        check(await { vm.restoreLocalBackup(l.first()) }) { "恢复失败" }
        pump()
        check(vm.data.value.classes.singleOrNull()?.name == "改过的班") { "恢复后数据不对" }
    }

    /** 性能模式下各页面能正常画出来 */
    @Test fun perfMode() {
        start(1, listOf(Route.Stats), UiPrefs(onboarded = true, perf = true))
        rule.mainClock.advanceTimeBy(2000); save("perf_stats")
        click("信誉"); rule.mainClock.advanceTimeBy(2000); save("perf_stats_credit")
    }
    @Test fun tradeDark() = trade("dark", 2)
}
