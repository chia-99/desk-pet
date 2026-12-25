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
import android.view.View
import android.view.WindowManager
import org.junit.Assert.assertEquals

/** v2.2：重點卡的倒數、側邊固定；截圖隱身（截圖只在 -Dshots=1 時跑） */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class V22ShotsTest {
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
        PetData.reports.clear()
        PetData.reports += Report(11, "自然", "植物觀察報告", today.plusDays(3))
        PetData.reports += Report(12, "社會", "社區訪問", today.minusDays(1))
        PetData.reports += Report(13, "國文", "讀書心得", today.plusDays(9), today)
        PetData.notes.clear(); PetData.notes += Note(3, "週五倒垃圾"); PetData.notes += Note(4, "買牛奶"); PetData.pinnedNote = 4
    }

    @Test fun hidingWindowManagerRestoresAlpha() {
        val base = rule.activity.getSystemService(WindowManager::class.java)
        val wm = HidingWindowManager(base)
        val a = View(rule.activity); val b = View(rule.activity)
        val la = WindowManager.LayoutParams(10, 10, WindowManager.LayoutParams.TYPE_APPLICATION, 0, 0)
        val lb = WindowManager.LayoutParams(10, 10, WindowManager.LayoutParams.TYPE_APPLICATION, 0, 0).apply { alpha = 0.8f }
        rule.runOnUiThread {
            wm.addView(a, la); wm.addView(b, lb)
            wm.setHidden(true)
            assertEquals(0f, la.alpha); assertEquals(0f, lb.alpha)
            // 藏起來時新開的視窗也是透明
            val c = View(rule.activity); val lc = WindowManager.LayoutParams(10, 10, WindowManager.LayoutParams.TYPE_APPLICATION, 0, 0)
            wm.addView(c, lc); assertEquals(0f, lc.alpha)
            wm.updateViewLayout(b, lb); assertEquals(0f, lb.alpha)
            wm.setHidden(false)
            assertEquals(1f, la.alpha); assertEquals(0.8f, lb.alpha); assertEquals(1f, lc.alpha)
            wm.removeView(a); wm.removeView(b); wm.removeView(c)
        }
    }

    @Test fun wheelCountdownAndFixedSide() {
        if (!on) return
        seed()
        val today = LocalDate.now()
        PetData.countdowns.clear()
        PetData.countdowns += Countdown(1, "段考", today.plusDays(5), false)
        PetData.countdowns += Countdown(2, "生日", today.plusDays(23), true)
        PetData.countdowns += Countdown(3, "畢業", today.plusDays(120), false)
        val d = rule.activity.resources.displayMetrics.density
        val cfg = PetConfig()
        val items = cfg.menuItems().filter { !it.needsPet }
        val r = cfg.handleRadius(); val show = r * 0.75f
        val pw = PetPainter.boxSize(cfg, d).first / d
        val cx = 393f - cfg.zoneSize * 0.5f - pw * 0.25f; val cy = 360f
        val peek = mutableStateOf(false); val dk = mutableStateOf(false)
        val glance = WheelSideLogic.glance(PetData.notes, PetData.pinnedNote, emptyList(), PetData.homework, today, 0L, 1L, PetData.reports, PetData.countdowns)
        rule.setContent {
            PetTheme(dk.value) {
                Box(Modifier.fillMaxSize().background(Color(0xFFFAFAFA))) {
                    Box(Modifier.size(393.dp, 48.dp).background(Color(0xFF4F7CC2)))
                    Wheel(items, cx.dp, cy.dp, {}, {}, fanLeft = true, hover = if (peek.value) items.indexOf(MenuItem.TIMETABLE) else -1, dark = dk.value)
                    WheelSide(items, cx.dp, cy.dp, true, -1, dk.value, glance, peek.value, true, 3, 9 * 60 + 20, {}, {})
                    AndroidView({ HandleView(it, d).apply { alpha = cfg.handleOpacity() } }, Modifier.offset((393 - show).dp, (cy - r).dp).size(show.dp, (2 * r).dp))
                }
            }
        }
        save(grab(), "v22_wheel_glance")
        rule.runOnUiThread { peek.value = true }
        save(grab(), "v22_wheel_week")
        rule.runOnUiThread { dk.value = true }
        save(grab(), "v22_wheel_week_dark")
    }

    @Test fun glanceDatesAndScale() {
        if (!on) return
        seed()
        val today = LocalDate.now()
        PetData.countdowns.clear()
        PetData.countdowns += Countdown(1, "段考", today.plusDays(5), false)
        PetData.countdowns += Countdown(2, "生日", today.plusDays(23), true)
        val d = rule.activity.resources.displayMetrics.density
        val cfg = PetConfig()
        val items = cfg.menuItems().filter { !it.needsPet }
        val pw = PetPainter.boxSize(cfg, d).first / d
        val cx = 393f - cfg.zoneSize * 0.5f - pw * 0.25f; val cy = 360f
        val sc = mutableStateOf(1f)
        val now = System.currentTimeMillis()
        val glance = WheelSideLogic.glance(PetData.notes, PetData.pinnedNote, listOf(now + 3_600_000L to "喝水"), PetData.homework, today, now, now + 4 * 3_600_000L, PetData.reports, PetData.countdowns)
        rule.setContent {
            PetTheme(false) {
                Box(Modifier.fillMaxSize().background(Color(0xFFFAFAFA))) {
                    Wheel(items, cx.dp, cy.dp, {}, {}, fanLeft = true, hover = -1, dark = false)
                    androidx.compose.runtime.key(sc.value) {
                        WheelSide(items, cx.dp, cy.dp, true, -1, false, glance, false, true, 3, 9 * 60 + 20, {}, {}, scale = sc.value, onScale = {})
                    }
                }
            }
        }
        save(grab(), "v23_glance_100")
        rule.runOnUiThread { sc.value = 1.5f }
        save(grab(), "v23_glance_150")
    }

    @Test fun memoDates() {
        if (!on) return
        seed()
        val today = LocalDate.now()
        PetData.countdowns.clear()
        PetData.countdowns += Countdown(1, "段考", today.plusDays(5), false)
        PetData.countdowns += Countdown(2, "生日", today.plusDays(23), true)
        val tab = mutableIntStateOf(MemoTabs.HOMEWORK)
        rule.setContent {
            PetTheme(false) {
                Box(Modifier.background(Color(0xFF5A7FA8))) {
                    androidx.compose.runtime.key(tab.intValue) {
                        PetData.memoTab = tab.intValue
                        Panel(MenuItem.MEMO, host, 8)
                    }
                }
            }
        }
        listOf(MemoTabs.HOMEWORK, MemoTabs.REPORT, MemoTabs.COUNTDOWN).forEach { t ->
            rule.runOnUiThread { tab.intValue = t }
            save(grab(), "v23_memo_$t")
        }
    }
}
