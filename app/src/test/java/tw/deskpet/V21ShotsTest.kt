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

/** v2.1 的畫面：報告分頁、手電筒關燈鈕、像素風面板與重點卡（只在 -Dshots=1 時跑） */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class V21ShotsTest {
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

    @Test fun reportTab() {
        if (!on) return
        seed()
        val dark = mutableStateOf(false)
        rule.setContent {
            PetTheme(dark.value) {
                Box(Modifier.background(Color(0xFF5A7FA8))) {
                    androidx.compose.runtime.key(dark.value) {
                        PanelFrame(MenuItem.MEMO, host) { PetData.memoTab = MemoTabs.REPORT; MemoPanel(host) }
                    }
                }
            }
        }
        save(grab(), "v21_report")
        rule.runOnUiThread { dark.value = true }
        save(grab(), "v21_report_dark")
    }

    @Test fun torchButton() {
        if (!on) return
        val d = rule.activity.resources.displayMetrics.density
        rule.setContent {
            PetTheme(false) {
                Box(Modifier.size(393.dp, 90.dp).background(Color(0xFF30343C))) {
                    for (k in 0..3) {
                        AndroidView({ TorchOffView(it, d).apply { down = k == 3; dark = k == 2 } }, Modifier.offset((4 + k * 96).dp, 20.dp).size(92.dp, 50.dp))
                    }
                }
            }
        }
        save(grab(), "v21_torch_btn")
    }

    @Test fun pixelHandle() {
        if (!on) return
        val d = rule.activity.resources.displayMetrics.density
        rule.setContent {
            Box(Modifier.size(393.dp, 120.dp)) {
                Box(Modifier.offset(0.dp, 0.dp).size(130.dp, 120.dp).background(Color(0xFF8EC5E8)))
                Box(Modifier.offset(131.dp, 0.dp).size(130.dp, 120.dp).background(Color(0xFF1B2838)))
                Box(Modifier.offset(262.dp, 0.dp).size(131.dp, 120.dp).background(Color(0xFFF4F4F4)))
                for (k in 0..2) AndroidView({ HandleView(it, d).apply { hot = k == 2; right = k != 1 } },
                    Modifier.offset(if (k == 1) 131.dp else (130 + k * 131 - 24).dp, 28.dp).size(24.dp, 64.dp))
            }
        }
        save(grab(), "v21_handle")
    }

    @Test fun wheelGlanceReports() {
        if (!on) return
        seed()
        val d = rule.activity.resources.displayMetrics.density
        val cfg = PetConfig()
        val items = cfg.menuItems().filter { !it.needsPet }
        val r = cfg.handleRadius(); val show = r * 0.75f
        val pw = PetPainter.boxSize(cfg, d).first / d
        val cx = 393f - cfg.zoneSize * 0.5f - pw * 0.25f; val cy = 360f
        val today = LocalDate.now()
        val peek = mutableStateOf(false); val dk = mutableStateOf(false)
        val glance = WheelSideLogic.glance(PetData.notes, PetData.pinnedNote, emptyList(), PetData.homework, today, 0L, 1L, PetData.reports)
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
        save(grab(), "v21_wheel_glance")
        rule.runOnUiThread { peek.value = true }
        save(grab(), "v21_wheel_week")
        rule.runOnUiThread { dk.value = true }
        save(grab(), "v21_wheel_week_dark")
    }

    @Test fun pixelPanels() {
        if (!on) return
        seed()
        val which = mutableIntStateOf(0)
        val list = listOf(MenuItem.CALC, MenuItem.DECIDE, MenuItem.WATER, MenuItem.TIMETABLE)
        rule.setContent {
            PetTheme(false) {
                Box(Modifier.background(Color(0xFF5A7FA8))) {
                    androidx.compose.runtime.key(which.intValue) {
                        val it = list[which.intValue]
                        if (it == MenuItem.TIMETABLE) PanelFrame(it, host) { TimetablePanel(host, today = 3, nowMin = 9 * 60 + 20) }
                        else Panel(it, host, 8)
                    }
                }
            }
        }
        list.indices.forEach { i -> rule.runOnUiThread { which.intValue = i }; save(grab(), "v21_panel_${list[i].name.lowercase()}") }
    }
}
