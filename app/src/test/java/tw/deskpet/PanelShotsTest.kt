package tw.deskpet

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** 只在設了 -Dshots=1 時跑：每個功能面板、輪盤、配件一覽 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class PanelShotsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val dir get() = File(System.getProperty("shotsDir") ?: "build/shots").apply { mkdirs() }
    /** 把畫面畫下來，再裁成內容的大小 */
    private fun grab(): Bitmap {
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val full = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(full)) }
        val b = rule.onRoot().fetchSemanticsNode().boundsInWindow
        return Bitmap.createBitmap(full, b.left.toInt(), b.top.toInt(), b.width.toInt().coerceAtMost(full.width - b.left.toInt()), b.height.toInt().coerceAtMost(full.height - b.top.toInt()))
    }

    private fun save(bmp: Bitmap, name: String) =
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

    private val host = object : PanelHost {
        override fun say(text: String) = Unit
        override fun cheer() = Unit
        override fun close() = Unit
        override fun dragBy(dx: Float, dy: Float) = Unit
    }

    private fun seed() {
        PetData.load(rule.activity)
        val now = System.currentTimeMillis()
        PetData.reminders.clear(); PetData.notes.clear(); PetData.countdowns.clear()
        PetData.reminders += Reminder(1, "喝水", now + 15 * 60_000L, Reminder.ONCE, 15)
        PetData.reminders += Reminder(2, "站起來伸展", now + 60 * 60_000L, Reminder.EVERY, 60)
        PetData.notes += Note(3, "買牛奶"); PetData.notes += Note(4, "回覆小美的訊息")
        PetData.pinnedNote = 3
        val today = LocalDate.now()
        PetData.countdowns += Countdown(5, "旅行", today.plusDays(12), false)
        PetData.countdowns += Countdown(6, "生日", today.plusDays(80), true)
        PetData.waterDate = PetData.today(); PetData.waterCupsRaw = 3
        PetData.affection = 72; PetData.hat = "party"; PetData.scarf = true
    }

    @Test fun panels() {
        if (System.getProperty("shots") == null) return
        seed()
        val itemState = androidx.compose.runtime.mutableStateOf(MenuItem.REMIND)
        val darkState = androidx.compose.runtime.mutableStateOf(false)
        rule.setContent {
            PetTheme(darkState.value) {
                Box(Modifier.background(androidx.compose.ui.graphics.Color(if (darkState.value) 0xFF3A4050 else 0xFFB9B3D8)).padding(8.dp)) {
                    androidx.compose.runtime.key(itemState.value, darkState.value) { Panel(itemState.value, host, 8) }
                }
            }
        }
        for (dark in listOf(false, true)) {
            darkState.value = dark
            MenuItem.entries.forEach {
                itemState.value = it
                rule.waitForIdle()
                save(grab(), "panel_${it.id}" + if (dark) "_dark" else "")
            }
        }
    }

    @Test fun wheel() = wheelShot(false)
    @Test fun wheelDark() = wheelShot(true)

    private fun wheelShot(dark: Boolean) {
        if (System.getProperty("shots") == null) return
        rule.setContent {
            PetTheme(dark) {
                Box(Modifier.size(393.dp, 600.dp).background(androidx.compose.ui.graphics.Color(if (dark) 0xFF20242C else 0xFF9EC5E8))) {
                    Wheel(MenuItem.entries, 340.dp, 300.dp, {}, {}, dark = dark)
                }
            }
        }
        rule.mainClock.advanceTimeBy(1500)
        save(grab(), if (dark) "wheel_dark" else "wheel")
    }

    @Test fun decoSheet() {
        if (System.getProperty("shots") == null) return
        val cfg = PetConfig()
        data class Cell(val name: String, val pose: Pose = Pose.IDLE_A, val d: Deco = Deco(), val facing: Int = -1, val t: Float = 0f, val sp: String = "crab")
        val cells = listOf(
            Cell("原本"), Cell("圍巾", d = Deco(scarf = true)), Cell("派對帽", d = Deco(hat = "party")),
            Cell("墨鏡", d = Deco(glasses = true)), Cell("皇冠", d = Deco(hat = "crown", glasses = true)),
            Cell("下雨", d = Deco(umbrella = true)), Cell("很熱", d = Deco(fan = true)),
            Cell("便利貼", d = Deco(board = "買牛奶", boardColor = 0xFFFFF59D.toInt())), Cell("倒數日", d = Deco(board = "旅行 12天")),
            Cell("口渴", d = Deco(thirsty = true)), Cell("打字 A", Pose.TYPE_A), Cell("打字 B", Pose.TYPE_B),
            Cell("思考 1", Pose.THINK, Deco(thought = 1)), Cell("思考 2", Pose.THINK, Deco(thought = 2)), Cell("思考 3", Pose.THINK, Deco(thought = 3)),
            Cell("拎著 A", Pose.DANGLE_A), Cell("拎著 B", Pose.DANGLE_B), Cell("往左拖", Pose.DANGLE_A, Deco(tilt = -20f)),
            Cell("往右拖", Pose.DANGLE_B, Deco(tilt = 20f)), Cell("甩出去", Pose.DANGLE_A, Deco(tilt = 130f)), Cell("頭暈", Pose.DIZZY, t = 0.3f),
            Cell("爬右牆 A", Pose.CLIMB_A, facing = 1), Cell("爬右牆 B", Pose.CLIMB_B, facing = 1), Cell("掛著看你", Pose.CLIMB_LOOK, facing = 1),
            Cell("揮鉗子", Pose.CLIMB_WAVE, facing = 1), Cell("打瞌睡", Pose.CLIMB_SLEEP, facing = 1), Cell("爬左牆", Pose.CLIMB_A, facing = -1),
            Cell("手電筒", d = Deco(torch = true)), Cell("手電筒（右）", d = Deco(torch = true), facing = 1),
            Cell("降落傘", Pose.PARA), Cell("往左飄", Pose.PARA, Deco(tilt = -12f)), Cell("往右飄", Pose.PARA, Deco(tilt = 12f)),
            Cell("開燈 舉起", Pose.HAPPY, Deco(torch = true, torchT = 0.15f)), Cell("開燈 喀", Pose.HAPPY, Deco(torch = true, torchT = 0.4f)),
            Cell("開燈 閃", Pose.HAPPY, Deco(torch = true, torchT = 0.54f)), Cell("開燈 亮！", Pose.HAPPY, Deco(torch = true, torchT = 1.1f)),
            Cell("開燈 光芒", Pose.HAPPY, Deco(torch = true, torchT = 1.35f)), Cell("照著", Pose.IDLE_A, Deco(torch = true, torchT = 5f)),
            Cell("落地收傘", Pose.PARA_LAND), Cell("傘＋派對帽", Pose.PARA, Deco(hat = "party", board = "買牛奶")),
            Cell("甩甩", Pose.DANGLE_A, Deco(tilt = -30f, shake = true)), Cell("繞圈", Pose.DANGLE_B, Deco(tilt = 120f, swirl = 210f)),
            Cell("鞦韆", Pose.SLEEP, Deco(swing = 7f)),
        ) + listOf(
            Cell("企鵝", sp = "penguin"), Cell("眨眼", Pose.IDLE_B, sp = "penguin"), Cell("走路", Pose.WALK_A, sp = "penguin"),
            Cell("走路", Pose.WALK_B, sp = "penguin"), Cell("睡覺", Pose.SLEEP, sp = "penguin"), Cell("開心", Pose.HAPPY, sp = "penguin"),
            Cell("打字", Pose.TYPE_A, sp = "penguin"), Cell("思考", Pose.THINK, Deco(thought = 3), sp = "penguin"), Cell("拎起來", Pose.DANGLE_A, sp = "penguin"),
            Cell("甩甩", Pose.DANGLE_B, Deco(tilt = 30f, shake = true), sp = "penguin"), Cell("繞圈", Pose.DANGLE_A, Deco(tilt = 200f, swirl = 300f), sp = "penguin"), Cell("頭暈", Pose.DIZZY, t = 0.3f, sp = "penguin"),
            Cell("爬牆", Pose.CLIMB_A, facing = 1, sp = "penguin"), Cell("揮翅膀", Pose.CLIMB_WAVE, facing = 1, sp = "penguin"), Cell("降落傘", Pose.PARA, Deco(tilt = -10f), sp = "penguin"),
            Cell("落地", Pose.PARA_LAND, sp = "penguin"), Cell("手電筒", Pose.HAPPY, Deco(torch = true), sp = "penguin"), Cell("派對帽＋墨鏡", d = Deco(hat = "party", glasses = true), sp = "penguin"),
            Cell("皇冠", d = Deco(hat = "crown"), sp = "penguin"), Cell("下雨", d = Deco(umbrella = true), sp = "penguin"), Cell("鞦韆", Pose.SLEEP, Deco(swing = -7f), sp = "penguin"),
        ) + listOf(
            Cell("雪人", sp = "snowman"), Cell("走路", Pose.WALK_A, sp = "snowman"), Cell("開心", Pose.HAPPY, sp = "snowman"),
            Cell("打字", Pose.TYPE_A, sp = "snowman"), Cell("甩甩", Pose.DANGLE_B, Deco(tilt = 30f, shake = true), sp = "snowman"), Cell("頭暈", Pose.DIZZY, t = 0.3f, sp = "snowman"),
            Cell("爬牆", Pose.CLIMB_LOOK, facing = 1, sp = "snowman"), Cell("降落傘", Pose.PARA, Deco(tilt = 8f), sp = "snowman"), Cell("手電筒", Pose.HAPPY, Deco(torch = true), sp = "snowman"),
            Cell("派對帽＋墨鏡", d = Deco(hat = "party", glasses = true), sp = "snowman"), Cell("睡覺", Pose.SLEEP, sp = "snowman"), Cell("鞦韆", Pose.SLEEP, Deco(swing = 7f), sp = "snowman"),
        )
        val px = 10f
        val cw = (PetPainter.GW + 2) * px; val ch = (PetPainter.GH + 4) * px
        val cols = 6
        val rows = (cells.size + cols - 1) / cols
        val bmp = Bitmap.createBitmap((cw * cols).toInt(), (ch * rows).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(Color.rgb(241, 236, 228))
        val label = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 22f; color = Color.DKGRAY; textAlign = android.graphics.Paint.Align.CENTER }
        val frame = android.graphics.Paint().apply { style = android.graphics.Paint.Style.STROKE; color = 0x33000000 }
        cells.forEachIndexed { i, cell ->
            val x = (i % cols) * cw; val y = (i / cols) * ch
            c.save(); c.translate(x + px, y + px)
            c.drawRect(0f, 0f, PetPainter.GW * px, PetPainter.GH * px, frame)
            PetPainter.draw(c, cfg.copy(species = cell.sp, color = when (cell.sp) { "penguin" -> 0xFF29B6F6.toInt(); "snowman" -> 0xFFE53935.toInt(); else -> cfg.color }), null, cell.pose, PetPainter.GW * px, PetPainter.GH * px, cell.facing, cell.t, cell.d)
            c.restore()
            c.drawText(cell.name, x + cw / 2, y + ch - px * 0.8f, label)
        }
        save(bmp, "deco")
    }

    @Test fun wheelHover() {
        if (System.getProperty("shots") == null) return
        rule.setContent {
            PetTheme(false) {
                Box(Modifier.size(393.dp, 700.dp).background(androidx.compose.ui.graphics.Color(0xFF9EC5E8))) {
                    Wheel(MenuItem.entries, 340.dp, 350.dp, {}, {}, hover = 3)
                }
            }
        }
        rule.mainClock.advanceTimeBy(1500)
        save(grab(), "wheel_hover")
    }

    @Test fun marquee() {
        if (System.getProperty("shots") == null) return
        val styles = listOf(
            MarqueeStyle("我在這裡！👋", 0xFFFFE100.toInt(), 0xFF000000.toInt(), 1, "glow"),
            MarqueeStyle("接機 Amy", 0xFFFFFFFF.toInt(), 0xFF1B2A6B.toInt(), 3, "rainbow"),
        )
        val st = androidx.compose.runtime.mutableStateOf(styles[0])
        rule.setContent {
            Box(Modifier.size(700.dp, 330.dp)) {
                androidx.compose.runtime.key(st.value) { MarqueeScreen(st.value, {}, startPaused = true, fixedTime = 0.2f) }
            }
        }
        styles.forEachIndexed { i, s -> st.value = s; rule.waitForIdle(); save(grab(), "marquee_$i") }
    }

    @Test fun sleepAlert() {
        if (System.getProperty("shots") == null) return
        val cfg = PetConfig(species = "penguin", color = 0xFF29B6F6.toInt())
        val darkState = androidx.compose.runtime.mutableStateOf(false)
        rule.setContent {
            val dark = darkState.value
                PetTheme(dark) {
                    Box(Modifier.size(393.dp, 800.dp).background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(
                        androidx.compose.ui.graphics.Color(0xFF2C3550), androidx.compose.ui.graphics.Color(0xFF141A2B))))) {
                        androidx.compose.runtime.key(dark) { SleepAlert("23:30 了，該睡覺囉 🌙", 301.dp, 411.dp, 15, dark, {}, {}, {}) }
                        androidx.compose.foundation.Canvas(Modifier.padding(start = 96.5.dp, top = 261.dp).size(200.dp, 150.dp)) {
                            drawIntoCanvas { PetPainter.draw(it.nativeCanvas, cfg, null, Pose.IDLE_A, size.width, size.height, -1, 0f, Deco()) }
                        }
                    }
                }
        }
        for (dark in listOf(false, true)) {
            darkState.value = dark
            rule.mainClock.advanceTimeBy(1500)
            save(grab(), if (dark) "sleep_alert_dark" else "sleep_alert")
        }
    }
}
