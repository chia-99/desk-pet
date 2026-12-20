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

/** v1.7 的畫面：課表、鞦韆提醒卡、音符、小遊戲（只在 -Dshots=1 時跑） */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h852dp-xxhdpi")
class V17ShotsTest {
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

    @Test fun timetable() {
        if (!on) return
        seedCourses()
        rule.setContent {
            PetTheme(false) {
                Box(Modifier.background(Color(0xFF5A7FA8))) {
                    PanelFrame(MenuItem.TIMETABLE, host) { TimetablePanel(host, today = 3, nowMin = 9 * 60 + 20) }
                }
            }
        }
        save(grab(), "v17_timetable")
    }

    /** 鞦韆＋掛卡片＋坐著的企鵝，畫在天空背景上 */
    @Test fun swingCards() {
        if (!on) return
        val ctx = rule.activity
        val d = ctx.resources.displayMetrics.density
        val cfg = PetConfig(species = "penguin", color = 0xFF29B6F6.toInt())
        val (pw, ph) = PetPainter.boxSize(cfg, d)
        val sw = (393 * d).toInt(); val sh = (520 * d).toInt()
        val shots = listOf(
            "v17_swing_cards" to (8f to listOf(SwingCard("第3節 數學 302", 610, 1), SwingCard("14:00 交報告", 840, 0), SwingCard("18:30 健身", 1110, 0))),
            "v17_swing_soon" to (-6f to listOf(SwingCard("第3節 數學 302", 610, 1), SwingCard("14:00 交報告", 840, 0), SwingCard("18:30 健身", 1110, 0))),
        )
        for ((name, pair) in shots) {
            val (angle, cards) = pair
            val bmp = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawRect(0f, 0f, sw.toFloat(), sh.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, 0f, sh.toFloat(), 0xFF8FB3D9.toInt(), 0xFF5A7FA8.toInt(), Shader.TileMode.CLAMP) })
            val ropeLen = ph + 28 * d; val seatW = pw * 0.95f
            val cx = sw - seatW / 2 - 22 * d
            val v = SwingView(ctx, d, ropeLen, seatW)
            v.cards = cards; v.nowMin = if (name.endsWith("soon")) 836 else 600; v.t = 0.17f
            val h = ropeLen + 10 * d + SwingView.cardsHeight(cards.size) * d
            val w = maxOf(seatW, (SwingView.CARD_W + 12) * d) + 2 * h * 0.14f + 24 * d
            val x = (cx - w / 2).coerceIn(0f, sw - w)
            v.pivot = cx - x; v.angle = angle
            v.measure(View.MeasureSpec.makeMeasureSpec(w.toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h.toInt(), View.MeasureSpec.EXACTLY))
            v.layout(0, 0, w.toInt(), h.toInt())
            c.save(); c.translate(x, 0f); v.draw(c); c.restore()
            val rad = Math.toRadians(angle.toDouble())
            val sx = cx - ropeLen * kotlin.math.sin(rad).toFloat(); val sy = ropeLen * kotlin.math.cos(rad).toFloat()
            c.save(); c.translate(sx - pw / 2, sy - ph * 0.98f)
            PetPainter.draw(c, cfg, null, Pose.SLEEP, pw.toFloat(), ph.toFloat(), -1, 1f, Deco(swing = angle, music = 2))
            c.restore()
            save(bmp, name)
        }
    }

    @Test fun musicNotes() {
        if (!on) return
        val d = rule.activity.resources.displayMetrics.density
        for ((i, sp) in listOf("crab", "penguin", "snowman").withIndex()) {
            val cfg = PetConfig(species = sp, color = listOf(0xFFE8743B, 0xFF29B6F6, 0xFFE53935)[i].toInt(), size = 7)
            val (pw, ph) = PetPainter.boxSize(cfg, d)
            val bmp = Bitmap.createBitmap(pw * 4, ph, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawColor(0xFF6F93BD.toInt())
            for (k in 0 until 4) {
                c.save(); c.translate((k * pw).toFloat(), 0f)
                PetPainter.draw(c, cfg, null, if (k % 2 == 0) Pose.WALK_A else Pose.IDLE_A, pw.toFloat(), ph.toFloat(), 1, k * 0.55f, Deco(music = k % 3 + 1))
                c.restore()
            }
            save(bmp, "v17_music_$sp")
        }
    }

    @Test fun game() {
        if (!on) return
        PetData.load(rule.activity)
        PetData.hiScores.clear(); PetData.hiScores += listOf(48, 31, 22)
        val cfg = PetConfig(species = "penguin", color = 0xFF29B6F6.toInt())
        val state = mutableStateOf("title")
        val demo = demoClimb(100f * 852 / 393, 14f)
        rule.setContent {
            Box(Modifier.size(393.dp, 852.dp)) {
                val s = state.value
                androidx.compose.runtime.key(s) {
                    GameScreen(cfg, null, mute = false, demo = if (s == "title") null else demo, startPhase = s, frozenTime = 0.2f, overResult = 0 to 4)
                }
            }
        }
        for (s in listOf("title", "play", "over")) { state.value = s; rule.waitForIdle(); save(grab(), "v17_game_$s") }
    }
}
