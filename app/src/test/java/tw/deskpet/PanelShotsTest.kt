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
        val decos = listOf(
            "原本" to Deco(), "圍巾" to Deco(scarf = true), "派對帽" to Deco(hat = "party"),
            "墨鏡" to Deco(glasses = true), "皇冠" to Deco(hat = "crown", glasses = true),
            "下雨" to Deco(umbrella = true), "很熱" to Deco(fan = true),
            "便利貼" to Deco(board = "買牛奶", boardColor = 0xFFFFF59D.toInt()), "倒數日" to Deco(board = "旅行 12天"),
            "口渴" to Deco(thirsty = true), "打字 A" to Deco(), "打字 B" to Deco(),
            "思考 1" to Deco(thought = 1), "思考 2" to Deco(thought = 2), "思考 3" to Deco(thought = 3),
        )
        val px = 10f
        val cw = (PetPainter.GW + 2) * px; val ch = (PetPainter.GH + 4) * px
        val cols = 6
        val bmp = Bitmap.createBitmap((cw * cols).toInt(), (ch * 3).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(Color.rgb(241, 236, 228))
        val label = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { textSize = 22f; color = Color.DKGRAY; textAlign = android.graphics.Paint.Align.CENTER }
        decos.forEachIndexed { i, (name, d) ->
            val x = (i % cols) * cw; val y = (i / cols) * ch
            val pose = when (name) { "打字 A" -> Pose.TYPE_A; "打字 B" -> Pose.TYPE_B; "思考 1", "思考 2", "思考 3" -> Pose.THINK; else -> Pose.IDLE_A }
            c.save(); c.translate(x + px, y + px)
            PetPainter.draw(c, cfg, null, pose, PetPainter.GW * px, PetPainter.GH * px, -1, 0f, d)
            c.restore()
            c.drawText(name, x + cw / 2, y + ch - px * 0.8f, label)
        }
        save(bmp, "deco")
    }
}
