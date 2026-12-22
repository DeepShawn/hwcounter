package com.deepshawn.hwcounter.shots

import android.app.Application
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.core.app.ApplicationProvider
import com.deepshawn.hwcounter.data.AppData
import com.deepshawn.hwcounter.data.AppViewModel
import com.deepshawn.hwcounter.data.Assignment
import com.deepshawn.hwcounter.data.HomeworkIntensity
import com.deepshawn.hwcounter.prefs.HomeworkPresetStore
import com.deepshawn.hwcounter.data.MissingEscalation
import com.deepshawn.hwcounter.data.SchoolClass
import com.deepshawn.hwcounter.data.ScoreRules
import com.deepshawn.hwcounter.data.Settings
import com.deepshawn.hwcounter.data.Student
import com.deepshawn.hwcounter.ui.App
import com.deepshawn.hwcounter.ui.Route
import com.deepshawn.hwcounter.ui.ShotHooks
import com.deepshawn.hwcounter.ui.theme.HwTheme
import com.deepshawn.hwcounter.ui.theme.UiPrefs
import com.deepshawn.hwcounter.ui.theme.UiPrefsStore
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class HomeworkIntensityShotsTest {
    @get:Rule val rule = createComposeRule()

    @After fun reset() { ShotHooks.start = null }

    @Test fun settlementEditorClosesWhenSyncRemovesTheStudent() {
        val vm = start(Route.Settlement, liquid = true)
        val initial = vm.data.value
        val c = initial.classes.single().copy(assignments = (1..5).map { i ->
            Assignment(id = "a$i", title = "练习$i", createdAt = i.toLong(),
                statuses = mapOf("s1" to com.deepshawn.hwcounter.data.HwStatus.SUBMITTED))
        })
        rule.runOnIdle { seed(vm, "_data", initial.copy(classes = listOf(c))) }
        rule.onNode(hasScrollToIndexAction()).performScrollToKey("ls1")
        click("小林")
        rule.onNode(hasText("调整 小林 的结算分")).assertExists()
        rule.runOnIdle { seed(vm, "_data", initial.copy(classes = listOf(c.copy(students = emptyList())))) }
        rule.onNode(hasText("调整 小林 的结算分")).assertDoesNotExist()
        rule.onNode(hasText("结算明细", substring = true)).assertExists()
    }

    @Test fun assignmentMenuAndIntensityPresets() {
        val vm = start(Route.Assign("a1"), liquid = true)
        rule.onNode(hasContentDescription("更多") and hasClickAction()).performClick()
        save("assignment_opaque_menu")
        click("惩戒强度")

        intensity().performTouchInput {
            swipe(Offset(width * 0.24f, centerY), Offset(width * 0.94f, centerY), durationMillis = 460)
        }
        intensity().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Ultra"))
        save("homework_intensity_ultra")
        rule.runOnIdle { assertEquals(-2.0, vm.data.value.settings.rules.missing, 0.0) }

        pick(0)
        savePreset("提醒")
        rule.runOnIdle {
            vm.updateSettings { it.copy(rules = it.rules.copy(missing = -7.0)) }
        }
        pick(2)
        savePreset("严格")
        click("排列预设")
        rule.onNode(hasContentDescription("High 后移") and hasClickAction()).performClick()
        rule.runOnIdle {
            assertEquals("严格", vm.homeworkPresets.value.slots[HomeworkIntensity.EXTRA_HIGH]?.name)
        }
        click("完成")
        pick(0)
        rule.runOnIdle { assertEquals(-7.0, vm.data.value.settings.rules.missing, 0.0) }
        click("应用规则")
        rule.runOnIdle {
            assertEquals(-2.0, vm.data.value.settings.rules.missing, 0.0)
            assertEquals(88.0, vm.data.value.settings.rules.initial, 0.0)
            val app = vm.getApplication<Application>()
            assertEquals(vm.homeworkPresets.value, HomeworkPresetStore(app, AppViewModel.json).state.value)
        }
        save("homework_intensity_liquid")
    }

    @Test fun resetScaleInOriginalStylePreviewsWithoutResetting() {
        val vm = start(Route.Reset, liquid = false)
        click("每月")
        rule.onNode(hasText("设置每月重置") and hasClickAction()).assertExists()
        click("按作业或日期")
        rule.onNode(hasText("选择作业或日期") and hasClickAction()).assertExists()
        click("从今天")
        save("points_reset_scale_original")
        rule.runOnIdle { assertTrue(vm.data.value.classes.single().recharges.isEmpty()) }
        click("立即重置")
        click("确定")
        rule.runOnIdle {
            val saved = vm.data.value.classes.single()
            assertEquals(88.0, saved.recharges.single().target, 0.0)
            assertEquals("a1", saved.assignments.single().id)
        }
    }

    private fun intensity() = rule.onNode(
        hasContentDescription("惩戒强度") and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress),
    )

    private fun pick(level: Int) {
        intensity().performSemanticsAction(SemanticsActions.SetProgress) { it(level.toFloat()) }
        rule.waitForIdle()
    }

    private fun savePreset(name: String) {
        click("保存当前规则")
        rule.onNode(hasContentDescription("预设名称") and hasSetTextAction()).performTextReplacement(name)
        click("保存")
    }

    private fun start(route: Route, liquid: Boolean): AppViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = AppViewModel(app)
        val c = SchoolClass(
            id = "c1", name = "测试班", students = listOf(Student(id = "s1", name = "小林", no = "1")),
            assignments = listOf(Assignment(id = "a1", title = "化学练习", subject = "化学")),
        )
        seed(vm, "_readOnly", false)
        seed(vm, "_data", AppData(
            classes = listOf(c), currentClassId = c.id,
            settings = Settings(dark = if (liquid) 2 else 1, rules = ScoreRules(initial = 88.0, escalation = MissingEscalation(enabled = false))),
        ))
        UiPrefsStore.update(app) { UiPrefs(onboarded = true, native = liquid) }
        ShotHooks.start = listOf(Route.Home, route)
        rule.setContent {
            val model by vm.data.collectAsState()
            HwTheme(model.settings.theme, model.settings.dark, model.settings.shape, model.settings.compact, UiPrefsStore.prefs) {
                App(vm, model)
            }
        }
        return vm
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> seed(vm: AppViewModel, fieldName: String, value: T) {
        val field = AppViewModel::class.java.getDeclaredField(fieldName).apply { isAccessible = true }
        (field.get(vm) as MutableStateFlow<T>).value = value
    }

    private fun click(label: String) = rule.onAllNodes(hasText(label) and hasClickAction()).onFirst().performClick()

    @OptIn(ExperimentalRoborazziApi::class)
    private fun save(name: String) {
        val folder = File(System.getProperty("shots.dir") ?: "build/shots").apply { mkdirs() }
        rule.waitForIdle()
        captureScreenRoboImage(File(folder, "$name.png"))
    }
}
