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

    @Test fun games() {
        if (!on) return
        val ctx = rule.activity
        val d = ctx.resources.displayMetrics.density
        val cfg = PetConfig(species = "penguin", color = 0xFF29B6F6.toInt())
        val sw = (393 * d).toInt(); val sh = (852 * d).toInt()
        fun bg(): Pair<Bitmap, Canvas> {
            val bmp = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawRect(0f, 0f, sw.toFloat(), sh.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, 0f, sh.toFloat(), 0xFF8FB3D9.toInt(), 0xFF5A7FA8.toInt(), Shader.TileMode.CLAMP) })
            // 假的 App 圖示，看得出背景透明
            val ic = Paint(Paint.ANTI_ALIAS_FLAG)
            for (i in 0 until 4) for (j in 0 until 5) { ic.color = listOf(0xFFE57373, 0xFF81C784, 0xFF64B5F6, 0xFFFFD54F)[(i + j) % 4].toInt(); c.drawRoundRect(android.graphics.RectF((30 + i * 90) * d, (120 + j * 110) * d, (90 + i * 90) * d, (180 + j * 110) * d), 16 * d, 16 * d, ic) }
            return bmp to c
        }
        fun put(c: Canvas, v: View, x: Int, y: Int, w: Int, h: Int, alpha: Float = 1f) {
            v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            v.layout(0, 0, w, h)
            c.saveLayerAlpha(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat(), (alpha * 255).toInt())
            c.translate(x.toFloat(), y.toFloat()); v.draw(c); c.restore()
        }
        // 快跑：準備、跑到一半、撞到
        val rw = (sw * 0.5f).toInt(); val rh = (sh * 0.7f).toInt(); val rx = (sw - rw) / 2; val ry = (sh * 0.12f).toInt()
        for (ph in RunnerView.Phase.entries) {
            val (bmp, c) = bg()
            val v = RunnerView(ctx, d, cfg, null)
            v.top = listOf(1240, 820, 482)
            if (ph != RunnerView.Phase.READY) {
                val g = RunnerGame(11)
                var t = 0f
                while (t < 9f) { g.tick(1 / 60f); if (g.over) break; t += 1 / 60f
                    val danger = { l: Int -> g.things.any { !it.taken && it.kind.blocks && it.lane == l && it.y < 3f && it.y + it.kind.len > -0.2f } }
                    if (ph == RunnerView.Phase.PLAY && danger(g.lane)) (0 until 3).firstOrNull { !danger(it) && kotlin.math.abs(it - g.lane) == 1 }?.let { g.move(it - g.lane) }
                }
                if (ph == RunnerView.Phase.OVER) { while (!g.over) g.tick(1 / 60f); v.result = 0 to 2 }
                v.game = g; v.t = 0.3f
            }
            v.phase = ph
            put(c, v, rx, ry, rw, rh)
            save(bmp, "v18_runner_${ph.name.lowercase()}")
        }
        // 掛機：戰鬥中、升級面板、收起
        val (bmp, c) = bg()
        val g = IdleGame(4)
        g.load("level=12;exp=300;gold=1240;stage=26;kills=300;ups=8,5,3,1")
        repeat(40) { g.tick(0.05f) }
        val iv = IdleView(ctx, d, cfg, null).apply { game = g; t = 0.4f }
        iv.measure(View.MeasureSpec.makeMeasureSpec(sw, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((100 * d).toInt(), View.MeasureSpec.EXACTLY)); iv.layout(0, 0, sw, (100 * d).toInt())
        iv.feed(listOf(IdleGame.Event.Hit(71, true, true), IdleGame.Event.Hit(38, false, true), IdleGame.Event.Hit(12, false, false)))
        iv.age(0.3f)
        val stripY = sh - (100 * d).toInt() - (24 * d).toInt()
        put(c, iv, 0, stripY, sw, (100 * d).toInt(), 0.8f)
        val bw = (IdleButtons.widthDp(false) * d).toInt(); val bh = (IdleButtons.heightDp(false) * d).toInt()
        iv.buttonsW = bw.toFloat()
        put(c, IdleButtons(ctx, d), sw - bw - (4 * d).toInt(), stripY + (2 * d).toInt(), bw, bh)
        save(bmp, "v18_idle")
        val (bmp2, c2) = bg()
        val tab = IdleButtons(ctx, d).apply { collapsed = true; level = 12 }
        put(c2, tab, sw - (54 * d).toInt(), sh - (150 * d).toInt(), (54 * d).toInt(), (38 * d).toInt())
        iv.banner = "你不在的 2 小時 14 分：打倒 312 隻、金幣 +2480"; iv.bannerT = 5f
        put(c2, iv, 0, stripY, sw, (100 * d).toInt(), 0.8f)
        save(bmp2, "v18_idle_back")
        // 升級面板和遊戲選單（Compose）
        rule.setContent {
            Box(Modifier.background(Color(0xFF5A7FA8))) {
                androidx.compose.foundation.layout.Column {
                    PetTheme(false) { PanelFrame(MenuItem.GAME, host) { GamePanel(host, idleRunning = false) } }
                    IdleUpgradePanel(g, 0, {}, {})
                }
            }
        }
        save(grab(), "v18_menus")
    }

    @Test fun swingPositions() {
        if (!on) return
        val ctx = rule.activity
        val d = ctx.resources.displayMetrics.density
        val cfg0 = PetConfig(species = "penguin", color = 0xFF29B6F6.toInt())
        val (pw, ph) = PetPainter.boxSize(cfg0, d)
        val sw = (393 * d).toInt(); val sh = (852 * d).toInt()
        for ((name, cfg) in listOf("top30" to cfg0.copy(swingX = 30), "pole_right" to cfg0.copy(swingPole = true, swingY = 30), "pole_left" to cfg0.copy(swingPole = true, swingRight = false, swingY = 45))) {
            val bmp = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            c.drawRect(0f, 0f, sw.toFloat(), sh.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, 0f, sh.toFloat(), 0xFF8FB3D9.toInt(), 0xFF5A7FA8.toInt(), Shader.TileMode.CLAMP) })
            val g = SwingPlace.of(cfg, sw.toFloat(), sh.toFloat(), pw.toFloat(), ph.toFloat(), d)
            val v = SwingView(ctx, d, g.ropeLen, g.seatW)
            v.cards = listOf(SwingCard("第3節 數學 302", 610, 1)); v.nowMin = 600
            val h = g.ropeLen + 10 * d + SwingView.cardsHeight(1) * d
            var w = maxOf(g.seatW, (SwingView.CARD_W + 12) * d) + 2 * h * 0.14f + 24 * d
            var x = (g.cx - w / 2).coerceIn(0f, sw - w)
            if (g.pole > 0) w = sw - x
            if (g.pole < 0) { w = (x + w).coerceAtLeast(g.cx + g.seatW / 2 + 12 * d); x = 0f }
            v.pivot = g.cx - x; v.pole = g.pole; v.angle = 5f
            v.measure(View.MeasureSpec.makeMeasureSpec(w.toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h.toInt(), View.MeasureSpec.EXACTLY))
            v.layout(0, 0, w.toInt(), h.toInt())
            c.save(); c.translate(x, g.top); v.draw(c); c.restore()
            val rad = Math.toRadians(5.0)
            val sx = g.cx - g.ropeLen * kotlin.math.sin(rad).toFloat(); val sy = g.top + g.ropeLen * kotlin.math.cos(rad).toFloat()
            c.save(); c.translate(sx - pw / 2, sy - ph * 0.98f)
            PetPainter.draw(c, cfg, null, Pose.SLEEP, pw.toFloat(), ph.toFloat(), -1, 1f, Deco(swing = 5f))
            c.restore()
            save(bmp, "v18_swing_$name")
        }
    }
}
