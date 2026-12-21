package tw.deskpet

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.viewinterop.AndroidView
import java.time.LocalDate
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** v1.9 的畫面：記事、作業、輪盤把手（只在 -Dshots=1 時跑） */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class V19ShotsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val dir get() = File(System.getProperty("shotsDir") ?: "build/shots").apply { mkdirs() }
    private fun save(bmp: Bitmap, name: String) = File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    private fun grab(): Bitmap {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val full = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(full)) }
        val b = rule.onRoot().fetchSemanticsNode().boundsInWindow
        return Bitmap.createBitmap(full, b.left.toInt(), b.top.toInt(), b.width.toInt().coerceAtMost(full.width - b.left.toInt()), b.height.toInt().coerceAtMost(full.height - b.top.toInt()))
    }
    private val host = object : PanelHost {
        override fun say(text: String) = Unit
        override fun cheer() = Unit
        override fun close() = Unit
        override fun dragBy(dx: Float, dy: Float) = Unit
    }
    private val on get() = System.getProperty("shots") != null

    private fun seedCourses() {
        PetData.load(rule.activity)
        PetData.courses.clear()
        val week = listOf(
            listOf("國文", "數學", "英文", "物理", "體育", "歷史"),
            listOf("英文", "國文", "化學", "數學", "生物", "公民"),
            listOf("數學", "數學", "國文", "英文", "物理", "美術"),
            listOf("歷史", "英文", "地理", "國文", "", "化學"),
            listOf("化學", "物理", "英文", "數學", "國文", "班會"),
        )
        week.forEachIndexed { d, list -> list.forEachIndexed { p, n ->
            if (n.isNotEmpty()) PetData.courses[Timetable.key(d + 1, p + 1)] = Course(n, if (n == "數學") "302" else "", "", (n.hashCode() and 0x7fffffff) % 5)
        } }
        PetData.noClassDate = ""
    }

    private fun seedHomework() {
        val today = LocalDate.now()
        PetData.homework.clear()
        PetData.homework += Homework(1, "國文", "作文〈我的家〉", today.minusDays(1))
        PetData.homework += Homework(2, "數學", "習作 p.32", today.plusDays(1))
        PetData.homework += Homework(3, "英文", "單字 L5", today.plusDays(2))
        PetData.homework += Homework(4, "物理", "實驗報告", today.minusDays(2), done = today)
    }

    @Test fun memo() {
        if (!on) return
        PetData.load(rule.activity)
        val now = System.currentTimeMillis()
        PetData.reminders.clear(); PetData.notes.clear(); PetData.countdowns.clear()
        PetData.reminders += Reminder(1, "喝水", now + 15 * 60_000L, Reminder.ONCE, 15)
        PetData.reminders += Reminder(2, "站起來伸展", now + 60 * 60_000L, Reminder.EVERY, 60)
        PetData.notes += Note(3, "買牛奶"); PetData.notes += Note(4, "回覆小美的訊息"); PetData.notes += Note(5, "週五倒垃圾")
        PetData.pinnedNote = 3
        PetData.countdowns += Countdown(6, "旅行", LocalDate.now().plusDays(12), false)
        PetData.countdowns += Countdown(7, "生日", LocalDate.now().plusDays(80), true)
        val dark = mutableStateOf(false)
        rule.setContent {
            PetTheme(dark.value) {
                Box(Modifier.background(Color(if (dark.value) 0xFF3A4050 else 0xFF5A7FA8))) {
                    androidx.compose.runtime.key(PetData.memoTab, dark.value) { PanelFrame(MenuItem.MEMO, host) { MemoPanel(host) } }
                }
            }
        }
        for (t in 0..2) {
            rule.runOnUiThread { PetData.memoTab = t }
            save(grab(), "v19_memo_$t")
        }
        rule.runOnUiThread { dark.value = true; PetData.memoTab = 0 }
        save(grab(), "v19_memo_dark")
    }

    @Test fun homework() {
        if (!on) return
        seedCourses(); seedHomework()
        val mode = mutableStateOf(0)
        rule.setContent {
            PetTheme(false) {
                Box(Modifier.background(Color(0xFF5A7FA8))) {
                    androidx.compose.runtime.key(mode.value) {
                        PanelFrame(MenuItem.TIMETABLE, host) {
                            when (mode.value) {
                                0 -> TimetablePanel(host, today = 3, nowMin = 9 * 60 + 20)
                                1 -> HomeworkList {}
                                else -> CourseEditor(1, 2, 9 * 60 + 10, 5) {}
                            }
                        }
                    }
                }
            }
        }
        listOf("v19_timetable", "v19_homework", "v19_course_hw").forEachIndexed { i, n ->
            rule.runOnUiThread { mode.value = i }
            save(grab(), n)
        }
    }

    /** 寵物收起來：側邊的把手；按住往內滑展開輪盤 */
    @Test fun handle() {
        if (!on) return
        val d = rule.activity.resources.displayMetrics.density
        val open = mutableStateOf(false)
        val cfg = PetConfig()
        val r = cfg.handleRadius(); val show = r * 0.75f
        val items = cfg.menuItems().filter { !it.needsPet }
        rule.setContent {
            PetTheme(false) {
                Box(Modifier.size(393.dp, 700.dp).background(Color(0xFFFAFAFA))) {
                    Box(Modifier.size(393.dp, 48.dp).background(Color(0xFF4F7CC2)))
                    for (i in 0 until 9) Box(Modifier.offset(16.dp, (70 + i * 34).dp).size((150 + (i * 53) % 170).dp, 14.dp).background(Color(0xFFE2E2E2)))
                    if (open.value) Wheel(items, (393 - show + r).dp, 380.dp, {}, {}, fanLeft = true, hover = 3)
                    AndroidView({ HandleView(it, d).apply { alpha = cfg.handleOpacity() } }, Modifier.offset((393 - show).dp, (380 - r).dp).size(show.dp, (2 * r).dp),
                        update = { it.hot = open.value })
                }
            }
        }
        save(grab(), "v19_handle")
        rule.runOnUiThread { open.value = true }
        save(grab(), "v19_handle_wheel")
    }
}
