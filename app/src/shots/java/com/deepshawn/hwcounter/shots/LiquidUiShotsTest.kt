package com.deepshawn.hwcounter.shots

import android.app.Application
import android.content.Context
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.deepshawn.hwcounter.data.AppData
import com.deepshawn.hwcounter.data.AppViewModel
import com.deepshawn.hwcounter.data.Assignment
import com.deepshawn.hwcounter.data.Exam
import com.deepshawn.hwcounter.data.SchoolClass
import com.deepshawn.hwcounter.data.Settings
import com.deepshawn.hwcounter.data.Student
import com.deepshawn.hwcounter.data.fmtDay
import com.deepshawn.hwcounter.ui.App
import com.deepshawn.hwcounter.ui.Route
import com.deepshawn.hwcounter.ui.ShotHooks
import com.deepshawn.hwcounter.ui.liquid.DatePicker
import com.deepshawn.hwcounter.ui.liquid.LgSegmentedControl
import com.deepshawn.hwcounter.ui.liquid.LgSlider
import com.deepshawn.hwcounter.ui.liquid.LiquidBottomPanel
import com.deepshawn.hwcounter.ui.theme.HwTheme
import com.deepshawn.hwcounter.ui.theme.UiPrefs
import com.deepshawn.hwcounter.ui.theme.UiPrefsStore
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class LiquidUiShotsTest {
    @get:Rule val rule = createComposeRule()

    @After fun reset() { ShotHooks.start = null }

    @Test fun segmentedControlPassesVerticalSwipeToPage() {
        var selected by mutableIntStateOf(0)
        lateinit var scroll: ScrollState
        rule.setContent {
            HwTheme("hyper", 1, 1, false, UiPrefs(native = true, lowPerf = true)) {
                scroll = rememberScrollState()
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    Spacer(Modifier.height(240.dp))
                    LgSegmentedControl(
                        listOf("第一项", "第二项", "第三项"), selected, { selected = it },
                        Modifier.fillMaxWidth().testTag("segments"),
                    )
                    Spacer(Modifier.height(1000.dp))
                }
            }
        }
        val segments = rule.onNodeWithTag("segments")
        segments.performTouchInput {
            swipe(Offset(width * 0.14f, centerY), Offset(width * 0.85f, centerY), durationMillis = 320)
        }
        rule.onNodeWithText("第三项").assertIsSelected()
        segments.performTouchInput { swipeUp(startY = centerY, endY = centerY - 155.dp.toPx(), durationMillis = 420) }
        rule.runOnIdle {
            assertEquals(2, selected)
            assertTrue(scroll.value > 0)
        }
    }

    @Test fun liquidSliderSnapsWithoutTakingVerticalScroll() {
        var value by androidx.compose.runtime.mutableFloatStateOf(5f)
        lateinit var scroll: ScrollState
        rule.setContent {
            HwTheme("hyper", 1, 1, false, UiPrefs(native = true, lowPerf = true)) {
                scroll = rememberScrollState()
                Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                    Spacer(Modifier.height(240.dp))
                    LgSlider(value, { value = it }, Modifier.testTag("liquid-slider"), valueRange = 2f..10f, steps = 7)
                    Spacer(Modifier.height(1000.dp))
                }
            }
        }
        val slider = rule.onNodeWithTag("liquid-slider")
        slider.performTouchInput { swipe(Offset(centerX, centerY), Offset(width - 1f, centerY), durationMillis = 300) }
        rule.runOnIdle { assertEquals(10f, value) }
        slider.performTouchInput { swipeUp(startY = centerY, endY = centerY - 130.dp.toPx(), durationMillis = 360) }
        rule.runOnIdle { assertEquals(10f, value); assertTrue(scroll.value > 0) }
        slider.performSemanticsAction(SemanticsActions.SetProgress) { it(5.5f) }
        rule.runOnIdle { assertEquals(6f, value) }
    }

    @Test fun liquidBottomPanelScrollsInsideAndDismissesFromItsHandle() {
        var open by androidx.compose.runtime.mutableStateOf(true)
        lateinit var scroll: ScrollState
        rule.setContent {
            HwTheme("hyper", 2, 1, false, UiPrefs(native = true, lowPerf = true)) {
                if (open) LiquidBottomPanel(onDismiss = { open = false }) {
                    scroll = rememberScrollState()
                    Column(Modifier.fillMaxWidth().height(240.dp).testTag("sheet-body").verticalScroll(scroll)) {
                        androidx.compose.material3.Text("面板内容")
                        Spacer(Modifier.height(440.dp))
                    }
                }
            }
        }
        rule.onNodeWithTag("sheet-body").performTouchInput { swipeUp(durationMillis = 350) }
        rule.runOnIdle { assertTrue(open); assertTrue(scroll.value > 0) }
        rule.onNode(hasContentDescription("面板拖动条")).performTouchInput {
            swipeDown(startY = centerY, endY = centerY + 100.dp.toPx(), durationMillis = 400)
        }
        rule.runOnIdle { assertFalse(open) }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Test fun calendarPreservesUtcDatesAndUnavailableDays() {
        val december = Instant.parse("2026-12-01T00:00:00Z").toEpochMilli()
        val unavailable = Instant.parse("2027-01-14T00:00:00Z").toEpochMilli()
        val january = Instant.parse("2027-01-15T00:00:00Z").toEpochMilli()
        lateinit var state: DatePickerState
        rule.setContent {
            HwTheme("hyper", 1, 1, false, UiPrefs(native = true)) {
                state = rememberDatePickerState(
                    initialDisplayedMonthMillis = december,
                    selectableDates = object : SelectableDates {
                        override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis != unavailable
                    },
                )
                DatePicker(state)
            }
        }
        rule.onNode(hasContentDescription("下个月") and hasClickAction()).performClick()
        rule.onNode(hasContentDescription("2027年1月14日")).assertIsNotEnabled()
        val day = rule.onNode(hasContentDescription("2027年1月15日") and hasClickAction())
        day.performClick().assertIsSelected()
        rule.runOnIdle { assertEquals(january, state.selectedDateMillis) }
    }

    @Test fun restoresPreviouslyEnabledLiquidUiOnUpgrade() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("display", Context.MODE_PRIVATE).edit().putBoolean("native", true).apply()
        assertTrue(UiPrefsStore.load(app).native)
    }

    @Test fun styleSwitchAppliesToNestedMenusDialogsAndPages() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app)
        val c = SchoolClass(
            id = "c1", name = "期末测试班",
            students = List(24) { Student(id = "s$it", name = "同学 $it", no = "$it") },
            assignments = List(24) { Assignment(id = "a$it", title = "课堂练习 $it", subject = "数学", createdAt = 1_765_000_000_000L + it * 86_400_000L) },
        )
        seed(vm, AppData(classes = listOf(c), currentClassId = c.id, settings = Settings(dark = 1, layout = "list")))
        UiPrefsStore.update(app) { UiPrefs(onboarded = true) }
        app.getSharedPreferences("display", Context.MODE_PRIVATE).edit().putBoolean("native", false).apply()
        ShotHooks.start = listOf(Route.Home, Route.SettingsPage("look"))
        rule.setContent {
            val model by vm.data.collectAsState()
            HwTheme(model.settings.theme, model.settings.dark, model.settings.shape, model.settings.compact, UiPrefsStore.prefs) {
                App(vm, model)
            }
        }
        val list = SemanticsMatcher.keyIsDefined(SemanticsActions.ScrollToIndex)
        val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        rule.onNode(list).performScrollToKey("appearance")
        rule.runOnIdle { assertFalse(UiPrefsStore.prefs.native) }
        click("原生 LiquidUI 样式")
        rule.runOnIdle {
            assertTrue(UiPrefsStore.prefs.native)
            assertTrue(app.getSharedPreferences("display", Context.MODE_PRIVATE).getBoolean("native", false))
        }
        rule.onNode(list).performScrollToKey("appearance")
        click("深色模式")
        rule.onNode(hasText("深色") and radio).performClick()
        rule.runOnIdle { assertEquals(2, vm.data.value.settings.dark) }
        save("native_settings_dark")

        rule.onAllNodes(hasContentDescription("返回") and hasClickAction()).onFirst().performClick()
        rule.onNode(list).performScrollToKey("a18")
        click("课堂练习 18")
        rule.onAllNodes(hasContentDescription("更多") and hasClickAction()).onFirst().performClick()
        rule.onNode(hasText("编辑作业信息") and button).performClick()
        val editor = rule.onNodeWithText("编辑作业")
        editor.assertIsDisplayed()
        rule.onNode(hasText("数学") and radio).assertIsSelected()
        save("native_assignment_dark")
        click("取消")
        editor.assertDoesNotExist()
        rule.onAllNodes(hasContentDescription("返回") and hasClickAction()).onFirst().performClick()

        val tab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
        rule.onNode(hasText("名单") and tab).performClick()
        rule.onNode(list).performScrollToKey("search")
        save("native_roster_dark")
        rule.onNode(hasText("积分") and tab).performClick()
        rule.onNode(list).performScrollToKey("tabs")
        rule.onNode(hasText("个人榜") and tab).assertIsSelected()
        save("native_scores_dark")

        rule.onNode(hasText("设置") and tab).performClick()
        click("主题与显示")
        rule.onNode(list).performScrollToKey("appearance")
        click("原生 LiquidUI 样式")
        rule.runOnIdle {
            assertFalse(UiPrefsStore.prefs.native)
            assertFalse(app.getSharedPreferences("display", Context.MODE_PRIVATE).getBoolean("native", true))
        }
        rule.onAllNodes(hasText("外观与体验")).onFirst().assertExists()
    }

    @Test fun saveFirstExamInOriginalStyle() = saveNewExam(prior = 0, liquid = false)

    @Test fun saveFourthExamAndOpenItsReportInLiquidUi() = saveNewExam(prior = 3, liquid = true)

    private fun saveNewExam(prior: Int, liquid: Boolean) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app)
        val history = (1..prior).map { i ->
            Exam(title = "月考$i", subject = "数学", date = i * 86_400_000L, scores = mapOf("s1" to 80.0))
        }
        val c = SchoolClass(id = "c1", name = "测试班", students = listOf(Student(id = "s1", no = "1", name = "小林")), exams = history)
        showExams(vm, c, liquid)
        rule.onNode(hasContentDescription("新建考试") and hasClickAction()).performClick()
        rule.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement("数学周测")
        click("数学")
        click("保存")
        rule.onNode(hasText("录入成绩后", substring = true)).assertExists()
        val saved = rule.runOnIdle { vm.data.value.classes.single().exams }
        assertEquals(history, saved.dropLast(1))
        assertEquals("数学周测", saved.last().title)
        assertEquals("数学", saved.last().subject)
        assertTrue(saved.last().scores.isEmpty())
        rule.onNode(hasText("比上次", substring = true)).assertDoesNotExist()
        click("考试分析")
        rule.onNode(hasText("导出") and hasClickAction()).assertExists()
        rule.onNode(hasText("还没有有效成绩", substring = true)).assertExists()

        val file = File(app.filesDir, "hwcounter.json")
        rule.waitUntil(timeoutMillis = 5_000) { file.exists() }
        val reloaded = AppViewModel.json.decodeFromString(AppData.serializer(), file.readText())
        assertEquals(saved, reloaded.classes.single().exams)
    }

    private fun showExams(vm: AppViewModel, c: SchoolClass, liquid: Boolean, detail: Exam? = null) {
        val app = vm.getApplication<Application>()
        seed(vm, AppData(classes = listOf(c), currentClassId = c.id, settings = Settings(dark = 1)))
        UiPrefsStore.update(app) { UiPrefs(onboarded = true, native = liquid) }
        ShotHooks.start = listOfNotNull(Route.Settings, Route.Exams, detail?.let { Route.Exam(it.id) })
        rule.setContent {
            val model by vm.data.collectAsState()
            HwTheme(model.settings.theme, model.settings.dark, model.settings.shape, model.settings.compact, UiPrefsStore.prefs) {
                App(vm, model)
            }
        }
    }

    @Test fun thirdLevelExamUsesLiquidSheetEditorAndCalendar() {
        val vm = AppViewModel(ApplicationProvider.getApplicationContext())
        val exam = Exam(id = "e1", title = "期末考试", subject = "数学", date = Instant.parse("2026-12-05T12:00:00Z").toEpochMilli())
        val c = SchoolClass(id = "c1", name = "测试班", exams = listOf(exam))
        showExams(vm, c, liquid = true, detail = exam)
        val button = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button)
        val radio = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        rule.onNode(hasContentDescription("更多") and button).performClick()
        rule.onNode(hasText("编辑考试信息") and button).performClick()
        rule.onNode(hasText("数学") and radio).assertIsSelected()
        rule.onNode(hasText(fmtDay(exam.date)) and button).performClick()
        rule.onNode(hasContentDescription("2026年12月5日") and radio).assertIsSelected()
        rule.onNode(hasContentDescription("下个月") and button).performClick()
        rule.onNode(hasContentDescription("2027年1月6日") and radio).performClick().assertIsSelected()
    }

    private fun seed(vm: AppViewModel, data: AppData) {
        @Suppress("UNCHECKED_CAST")
        fun <T> set(name: String, value: T) {
            val field = AppViewModel::class.java.getDeclaredField(name).apply { isAccessible = true }
            (field.get(vm) as MutableStateFlow<T>).value = value
        }
        set("_readOnly", false)
        set("_data", data)
    }

    private fun click(label: String) = rule.onAllNodes(hasText(label) and hasClickAction()).onFirst().performClick()

    private fun save(name: String) {
        val folder = File(System.getProperty("shots.dir") ?: "build/shots").apply { mkdirs() }
        rule.onRoot().captureRoboImage(File(folder, "$name.png").absolutePath)
    }
}
