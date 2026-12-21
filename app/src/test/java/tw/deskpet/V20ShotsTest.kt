package tw.deskpet

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** v2.0 的畫面：輪盤旁重點卡、課表預覽＋✏️、記事作業分頁、沒寵物的睡覺提醒（只在 -Dshots=1 時跑） */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class V20ShotsTest {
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

    private fun seed() {
        PetData.load(rule.activity)
        PetData.courses.clear()
        val week = listOf(
            listOf("國文", "數學", "英文", "物理", "體育", "歷史"),
            listOf("英文", "國文", "化學", "數學", "生物", "公民"),
            listOf("英文", "數學", "國文", "物理", "美術", ""),
            listOf("歷史", "英文", "地理", "國文", "", "化學"),
            listOf("化學", "物理", "英文", "數學", "國文", "班會"),
        )
        week.forEachIndexed { d, list -> list.forEachIndexed { p, n ->
            if (n.isNotEmpty()) PetData.courses[Timetable.key(d + 1, p + 1)] = Course(n, if (n == "數學") "302" else "", "", (n.hashCode() and 0x7fffffff) % 5)
        } }
        PetData.noClassDate = ""
        val today = LocalDate.now()
        PetData.homework.clear()
        PetData.homework += Homework(1, "國文", "作文〈我的家〉", today.minusDays(1))
        PetData.homework += Homework(2, "數學", "習作 p.32", today.plusDays(1))
        PetData.homework += Homework(3, "英文", "單字 L5", today.plusDays(2))
        PetData.homework += Homework(4, "物理", "實驗報告", today.minusDays(2), done = today)
        PetData.notes.clear(); PetData.notes += Note(3, "週五倒垃圾"); PetData.notes += Note(4, "買牛奶"); PetData.pinnedNote = 4
    }

    /** 從把手打開的輪盤：另一邊是重點卡；滑到課表：預覽＋✏️；滑到 ✏️ */
    @Test fun wheelSide() {
        if (!on) return
        seed()
        val d = rule.activity.resources.displayMetrics.density
        val cfg = PetConfig()
        val items = cfg.menuItems().filter { !it.needsPet }
        val ti = items.indexOf(MenuItem.TIMETABLE)
        val r = cfg.handleRadius(); val show = r * 0.75f
        val pw = PetPainter.boxSize(cfg, d).first / d
        val cx = 393f - cfg.zoneSize * 0.5f - pw * 0.25f; val cy = 360f
        val now = System.currentTimeMillis()
        val glance = Glance(
            listOf(GlanceLine("📌 買牛奶"), GlanceLine("週五倒垃圾")),
            listOf(GlanceLine("${Timestamps.hhmm(now + 30 * 60_000L)} 喝水"), GlanceLine("${Timestamps.hhmm(now + 3 * 3600_000L)} 健身")),
            listOf(GlanceLine("國文 作文〈我的家〉（過期）", true), GlanceLine("數學 習作 p.32 明天"), GlanceLine("英文 單字 L5 週五")),
        )
        val hover = mutableIntStateOf(-1); val peek = mutableStateOf(false); val edit = mutableStateOf(false)
        rule.setContent {
            PetTheme(false) {
                Box(Modifier.fillMaxSize().background(Color(0xFFFAFAFA))) {
                    Box(Modifier.size(393.dp, 48.dp).background(Color(0xFF4F7CC2)))
                    for (i in 0 until 20) Box(Modifier.offset(16.dp, (70 + i * 34).dp).size((150 + (i * 53) % 170).dp, 14.dp).background(Color(0xFFE2E2E2)))
                    Wheel(items, cx.dp, cy.dp, {}, {}, fanLeft = true, hover = hover.intValue)
                    WheelSide(items, cx.dp, cy.dp, true, hover.intValue, false, glance, peek.value, edit.value, 3, 9 * 60 + 20, {}, {})
                    AndroidView({ HandleView(it, d).apply { alpha = cfg.handleOpacity(); hot = true } }, Modifier.offset((393 - show).dp, (cy - r).dp).size(show.dp, (2 * r).dp))
                }
            }
        }
        save(grab(), "v20_wheel_glance")
        rule.runOnUiThread { hover.intValue = ti; peek.value = true; edit.value = true }
        save(grab(), "v20_wheel_peek")
        rule.runOnUiThread { hover.intValue = WheelSideLogic.EDIT }
        save(grab(), "v20_wheel_edit")
    }

    @Test fun memoHomeworkAndEdit() {
        if (!on) return
        seed()
        val mode = mutableIntStateOf(0)
        rule.setContent {
            PetTheme(false) {
                Box(Modifier.background(Color(0xFF5A7FA8))) {
                    androidx.compose.runtime.key(mode.intValue) {
                        if (mode.intValue == 0) PanelFrame(MenuItem.MEMO, host) { PetData.memoTab = MemoTabs.HOMEWORK; MemoPanel(host) }
                        else PanelFrame(MenuItem.TIMETABLE, host) { TimetablePanel(host, today = 3, nowMin = 9 * 60 + 20, edit = true) }
                    }
                }
            }
        }
        save(grab(), "v20_memo_homework")
        rule.runOnUiThread { mode.intValue = 1 }
        save(grab(), "v20_timetable_edit")
    }

    @Test fun sleepMoon() {
        if (!on) return
        rule.setContent {
            PetTheme(false) {
                Box(Modifier.size(393.dp, 760.dp).background(Color(0xFFFAFAFA))) {
                    SleepAlert("23:30 了，該睡覺囉 🌙", 260.dp, 380.dp, 15, false, {}, {}, {}, moon = true)
                }
            }
        }
        save(grab(), "v20_sleep_moon")
    }
}
