package tw.deskpet

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.sin

/** 小遊戲共用的畫筆：白字、黑色外框陰影（透明背景上也看得清楚） */
private fun hudPaint(density: Float, size: Float, color: Int = 0xFFFFFFFF.toInt(), center: Boolean = false) =
    Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color; textSize = size * density; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        setShadowLayer(2.5f * density, 0.8f * density, 0.8f * density, 0xFF000000.toInt())
        if (center) textAlign = Paint.Align.CENTER
    }

private val NUM = java.text.NumberFormat.getIntegerInstance()

private val coinFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFD23F.toInt() }
private val coinEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9A6B00.toInt(); style = Paint.Style.STROKE }

/** 畫一枚小金幣再接數字（不靠表情符號字型），回傳結束的 x */
private fun coinText(c: Canvas, x: Float, baseline: Float, text: String, p: Paint, d: Float): Float {
    val r = p.textSize * 0.36f; val cy = baseline - p.textSize * 0.36f
    coinEdge.strokeWidth = 1.2f * d
    c.drawCircle(x + r, cy, r, coinFill); c.drawCircle(x + r, cy, r, coinEdge)
    c.drawText(text, x + 2 * r + 3 * d, baseline, p)
    return x + 2 * r + 3 * d + p.measureText(text)
}

// ================= 🏃 快跑！三線道 =================

/**
 * 跑酷的小視窗：背景透明，只畫跑道線、障礙、金幣、寵物和下面的 ◀ ▶。
 * 上面的分數列可以拖著移動視窗，右上角 ✕ 關掉。
 */
@SuppressLint("ViewConstructor")
class RunnerView(ctx: Context, private val d: Float, var cfg: PetConfig, var custom: Bitmap?) : View(ctx) {
    enum class Phase { READY, PLAY, OVER }

    var game = RunnerGame()
    var phase = Phase.READY
    /** 結束時的 (名次, 加了幾點親密度) */
    var result = -1 to 0
    var top: List<Int> = emptyList()
    var t = 0f
    var onClose: () -> Unit = {}
    var onDrag: (Float, Float) -> Unit = { _, _ -> }
    var onStart: () -> Unit = {}

    val headerH get() = 30 * d
    val buttonsH get() = 62 * d

    private val laneLine = Paint().apply { color = 0x99FFFFFF.toInt() }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val score = hudPaint(d, 13f, 0xFFFFD23F.toInt())
    private val small = hudPaint(d, 11f)
    private val big = hudPaint(d, 22f, 0xFFFF4D9D.toInt(), center = true)
    private val mid = hudPaint(d, 14f, 0xFFFFD23F.toInt(), center = true)
    private val note = hudPaint(d, 11.5f, 0xFFFFFFFF.toInt(), center = true)
    private val btnText = hudPaint(d, 22f, 0xFFFFFFFF.toInt(), center = true)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xB0000000.toInt() }

    private fun leftBtn() = RectF(6 * d, height - buttonsH + 8 * d, width / 2f - 4 * d, height - 6 * d)
    private fun rightBtn() = RectF(width / 2f + 4 * d, height - buttonsH + 8 * d, width - 6 * d, height - 6 * d)
    private fun closeBtn() = RectF(width - 30 * d, 0f, width.toFloat(), headerH)

    override fun onDraw(c: Canvas) {
        val g = game
        val trackTop = headerH; val trackBot = height - buttonsH
        val laneW = width / RunnerGame.LANES.toFloat()
        val unit = (trackBot - trackTop) / RunnerGame.VIEW
        fun sy(y: Float) = trackBot - 0.5f * unit - y * unit   // 世界 y → 畫面 y（寵物腳下）

        // 跑道虛線：跟著跑的距離往下捲
        val dash = 0.55f * unit; val gap = 0.45f * unit
        val off = ((g.dist * unit) % (dash + gap))
        for (k in 1 until RunnerGame.LANES) {
            val x = k * laneW
            var y = trackTop - (dash + gap) + off
            while (y < trackBot) {
                val y0 = y.coerceAtLeast(trackTop); val y1 = (y + dash).coerceAtMost(trackBot)
                if (y1 > y0) c.drawRect(x - 1.2f * d, y0, x + 1.2f * d, y1, laneLine)
                y += dash + gap
            }
        }

        c.save(); c.clipRect(0f, trackTop, width.toFloat(), trackBot)
        for (th in g.things) {
            if (th.taken) continue
            val cx = (th.lane + 0.5f) * laneW
            val yb = sy(th.y); val yt = sy(th.y + th.kind.len)
            drawThing(c, th.kind, cx, yt, yb, laneW)
        }
        // 寵物
        val px = (g.laneX() + 0.5f) * laneW
        val bw = laneW * 0.72f; val bh = bw * PetPainter.GH / PetPainter.GW
        val foot = sy(0f) + 0.35f * unit
        val pose = when {
            phase == Phase.OVER -> Pose.DIZZY
            phase == Phase.READY -> Pose.IDLE_A
            (t * 9).toInt() % 2 == 0 -> Pose.WALK_A
            else -> Pose.WALK_B
        }
        if (g.shield) {
            fill.color = 0x554DE1FF; c.drawCircle(px, foot - bh * 0.45f, bw * 0.55f, fill)
            stroke.color = 0xFF4DE1FF.toInt(); stroke.strokeWidth = 2 * d; c.drawCircle(px, foot - bh * 0.45f, bw * 0.55f, stroke)
        }
        c.save(); c.translate(px - bw / 2, foot - bh)
        PetPainter.draw(c, cfg, custom, pose, bw, bh, 1, t)
        c.restore()
        c.restore()

        // 分數列
        c.drawText("%04d m".format(g.meters()), 6 * d, 19 * d, score)
        coinText(c, 6 * d + score.measureText("0000 m "), 19 * d, "${g.coins}", score, d)
        val icons = (if (g.shield) "🛡️" else "") + (if (g.magnetT > 0) "🧲" else "")
        if (icons.isNotEmpty()) c.drawText(icons, width - 34 * d - small.measureText(icons), 19 * d, small)
        c.drawText("✕", width - 21 * d, 20 * d, hudPaint(d, 15f))

        // ◀ ▶ 按鈕：半透明
        for ((r, s) in listOf(leftBtn() to "◀", rightBtn() to "▶")) {
            fill.color = 0x66000000; c.drawRoundRect(r, 14 * d, 14 * d, fill)
            stroke.color = 0xEEFFFFFF.toInt(); stroke.strokeWidth = 2 * d; c.drawRoundRect(r, 14 * d, 14 * d, stroke)
            c.drawText(s, r.centerX(), r.centerY() + 8 * d, btnText)
        }

        if (phase != Phase.PLAY) {
            val box = RectF(12 * d, trackTop + (trackBot - trackTop) * 0.18f, width - 12 * d, trackTop + (trackBot - trackTop) * 0.72f)
            c.drawRoundRect(box, 12 * d, 12 * d, shade)
            val cx = box.centerX(); var y = box.top + 34 * d
            if (phase == Phase.READY) {
                c.drawText("快跑！", cx, y, big); y += 20 * d
                c.drawText("三線道", cx, y, mid); y += 26 * d
                c.drawText("── 最佳紀錄 ──", cx, y, note); y += 18 * d
                for (i in 0 until 3) { c.drawText("${i + 1}. " + (top.getOrNull(i)?.let { "$it m" } ?: "---"), cx, y, note); y += 16 * d }
                y += 10 * d
            } else {
                c.drawText("碰！", cx, y, big); y += 24 * d
                val line = "${g.meters()} m   "
                val tw = mid.measureText(line + "${g.coins}") + mid.textSize
                mid.textAlign = Paint.Align.LEFT
                c.drawText(line, cx - tw / 2, y, mid)
                coinText(c, cx - tw / 2 + mid.measureText(line), y, "${g.coins}", mid, d)
                mid.textAlign = Paint.Align.CENTER
                y += 20 * d
                if (result.first == 0) { c.drawText("★ 新紀錄 ★", cx, y, hudPaint(d, 13f, 0xFF4DE1FF.toInt(), true)); y += 18 * d }
                else if (result.first > 0) { c.drawText("第 ${result.first + 1} 名", cx, y, hudPaint(d, 13f, 0xFF4DE1FF.toInt(), true)); y += 18 * d }
                if (result.second > 0) { c.drawText("親密度 +${result.second}", cx, y, note); y += 18 * d }
                y += 10 * d
            }
            val label = if (phase == Phase.READY) "▶ 開始" else "▶ 再跑一次"
            val bw2 = mid.measureText(label) + 24 * d
            val r = RectF(cx - bw2 / 2, y - 18 * d, cx + bw2 / 2, y + 10 * d)
            stroke.color = 0xFFFFD23F.toInt(); stroke.strokeWidth = 2 * d; c.drawRoundRect(r, 6 * d, 6 * d, stroke)
            c.drawText(label, cx, y + 1 * d, mid)
            c.drawText("用下面的 ◀ ▶ 換道", cx, box.bottom - 10 * d, hudPaint(d, 10f, 0xFFB8BCE0.toInt(), true))
        }
    }

    private fun drawThing(c: Canvas, k: RunnerGame.Kind, cx: Float, yt: Float, yb: Float, laneW: Float) {
        when (k) {
            RunnerGame.Kind.COIN -> {
                val r = laneW * 0.14f; val cy = (yt + yb) / 2
                fill.color = 0xFFFFD23F.toInt(); c.drawCircle(cx, cy, r, fill)
                stroke.color = 0xFF9A6B00.toInt(); stroke.strokeWidth = 1.5f * d; c.drawCircle(cx, cy, r, stroke)
                fill.color = 0xFFFFF3B0.toInt(); c.drawRect(cx - r * 0.2f, cy - r * 0.55f, cx + r * 0.15f, cy + r * 0.55f, fill)
            }
            RunnerGame.Kind.BARRIER -> {
                val w = laneW * 0.8f; val h = (yb - yt) * 0.55f; val top = yb - h
                fill.color = 0xFF222222.toInt(); c.drawRect(cx - w / 2, top, cx + w / 2, yb, fill)
                fill.color = 0xFFFFD23F.toInt()
                var x = cx - w / 2; var i = 0
                while (x < cx + w / 2) { if (i % 2 == 0) c.drawRect(x, top, (x + w / 8).coerceAtMost(cx + w / 2), yb, fill); x += w / 8; i++ }
                fill.color = 0xFF888888.toInt()
                c.drawRect(cx - w / 2 + 3 * d, yb, cx - w / 2 + 6 * d, yb + h * 0.5f, fill); c.drawRect(cx + w / 2 - 6 * d, yb, cx + w / 2 - 3 * d, yb + h * 0.5f, fill)
            }
            RunnerGame.Kind.BOX -> {
                val w = laneW * 0.66f; val top = yb - w
                fill.color = 0xFFA5713D.toInt(); c.drawRect(cx - w / 2, top, cx + w / 2, yb, fill)
                stroke.color = 0xFF6B4423.toInt(); stroke.strokeWidth = 2.5f * d
                c.drawRect(cx - w / 2, top, cx + w / 2, yb, stroke)
                c.drawLine(cx - w / 2, top, cx + w / 2, yb, stroke); c.drawLine(cx + w / 2, top, cx - w / 2, yb, stroke)
            }
            RunnerGame.Kind.TRAIN -> {
                val w = laneW * 0.74f; val r = RectF(cx - w / 2, yt, cx + w / 2, yb)
                fill.color = 0xFFD9622B.toInt(); c.drawRoundRect(r, 8 * d, 8 * d, fill)
                stroke.color = 0xFF7A2E10.toInt(); stroke.strokeWidth = 2 * d; c.drawRoundRect(r, 8 * d, 8 * d, stroke)
                fill.color = 0xFFBFE3FF.toInt()
                c.drawRect(r.left + w * 0.15f, r.bottom - w * 0.55f, r.right - w * 0.15f, r.bottom - w * 0.28f, fill)   // 前窗（朝下，迎面來）
                var y = r.bottom - w * 0.9f
                while (y > r.top + w * 0.3f) { c.drawRect(r.left + w * 0.2f, y - w * 0.18f, r.right - w * 0.2f, y, fill); y -= w * 0.35f }
                fill.color = 0xFFFFF59D.toInt()
                c.drawCircle(r.left + w * 0.22f, r.bottom - w * 0.12f, w * 0.07f, fill); c.drawCircle(r.right - w * 0.22f, r.bottom - w * 0.12f, w * 0.07f, fill)
            }
            RunnerGame.Kind.MAGNET -> {
                val s = laneW * 0.16f; val cy = (yt + yb) / 2
                stroke.color = 0xFFE53950.toInt(); stroke.strokeWidth = s * 0.8f
                c.drawArc(RectF(cx - s, cy - s, cx + s, cy + s), 0f, 180f, false, stroke)
                fill.color = 0xFFE53950.toInt(); c.drawRect(cx - s - s * 0.4f, cy - s * 1.2f, cx - s + s * 0.4f, cy, fill); c.drawRect(cx + s - s * 0.4f, cy - s * 1.2f, cx + s + s * 0.4f, cy, fill)
                fill.color = 0xFFDDDDDD.toInt(); c.drawRect(cx - s - s * 0.4f, cy - s * 1.6f, cx - s + s * 0.4f, cy - s * 1.2f, fill); c.drawRect(cx + s - s * 0.4f, cy - s * 1.6f, cx + s + s * 0.4f, cy - s * 1.2f, fill)
            }
            RunnerGame.Kind.SHIELD -> {
                val r = laneW * 0.2f; val cy = (yt + yb) / 2
                fill.color = 0x664DE1FF; c.drawCircle(cx, cy, r, fill)
                stroke.color = 0xFF4DE1FF.toInt(); stroke.strokeWidth = 2 * d; c.drawCircle(cx, cy, r, stroke)
                c.drawText("🛡", cx, cy + r * 0.4f, hudPaint(d, 12f, center = true))
            }
        }
    }

    private var dragX = 0f; private var dragY = 0f; private var dragging = false

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex; val x = e.getX(i); val y = e.getY(i)
                when {
                    closeBtn().contains(x, y) -> onClose()
                    y < headerH -> { dragging = true; dragX = e.rawX; dragY = e.rawY }
                    leftBtn().contains(x, y) && phase == Phase.PLAY -> game.move(-1)
                    rightBtn().contains(x, y) && phase == Phase.PLAY -> game.move(1)
                    phase != Phase.PLAY && y < height - buttonsH -> onStart()
                }
            }
            MotionEvent.ACTION_MOVE -> if (dragging) {
                onDrag(e.rawX - dragX, e.rawY - dragY); dragX = e.rawX; dragY = e.rawY
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> dragging = false
        }
        return true
    }
}

// ================= ⚔️ 掛機打怪 =================

object MobSprite {
    private val SHAPES = mapOf(
        IdleGame.Mob.SLIME to listOf("..GGGG..", ".GGGGGG.", "GGWGGWGG", "GGPGGPGG", "GGGGGGGG", ".GGGGGG."),
        IdleGame.Mob.BAT to listOf("V......V", "VV.VV.VV", "VVVVVVVV", ".VRVVRV.", "..VVVV.."),
        IdleGame.Mob.MUSHROOM to listOf("..RRRR..", ".RWRRWR.", "RRRRRRRR", "..WWWW..", "..WPPW..", "..WWWW.."),
        IdleGame.Mob.GHOST to listOf("..EEEE..", ".EEEEEE.", "EEPEEPEE", "EEEEEEEE", "EEEEEEEE", "E.EE.EE."),
    )
    private val PAL = mapOf('G' to 0xFF7CC86A, 'W' to 0xFFFFFFFF, 'P' to 0xFF112233, 'V' to 0xFF7E57C2, 'R' to 0xFFE53935, 'E' to 0xFFE8EAF6, 'Y' to 0xFFFFC928)
        .mapValues { it.value.toInt() }
    private val CROWN = listOf("Y.YY.Y", "YYYYYY")
    private val p = Paint()

    /** 以腳底中心 (cx, bottom) 畫怪物；u = 一格多大 */
    fun draw(c: Canvas, mob: IdleGame.Mob, cx: Float, bottom: Float, u: Float, boss: Boolean, flash: Boolean, t: Float) {
        val rows = SHAPES.getValue(mob)
        val bob = if (mob == IdleGame.Mob.BAT || mob == IdleGame.Mob.GHOST) sin(t * 6f) * u * 0.8f - u * 3 else 0f
        val left = cx - rows[0].length * u / 2; val top = bottom - rows.size * u + bob
        for ((y, r) in rows.withIndex()) for ((x, ch) in r.withIndex()) {
            val col = PAL[ch] ?: continue
            p.color = if (flash) 0xFFFFFFFF.toInt() else col
            c.drawRect(left + x * u, top + y * u, left + (x + 1) * u + 0.5f, top + (y + 1) * u + 0.5f, p)
        }
        if (boss) for ((y, r) in CROWN.withIndex()) for ((x, ch) in r.withIndex()) if (ch == 'Y') {
            p.color = PAL.getValue('Y')
            c.drawRect(left + (x + 1) * u, top - (2 - y) * u, left + (x + 2) * u, top - (1 - y) * u, p)
        }
    }

    fun height(mob: IdleGame.Mob) = SHAPES.getValue(mob).size
}

/**
 * 螢幕最下面（或最上面）的戰鬥列：背景透明、點不到（手指會穿過去點到底下的 App），
 * 按鈕另外放在右邊的小視窗。
 */
@SuppressLint("ViewConstructor")
class IdleView(ctx: Context, private val d: Float, var cfg: PetConfig, var custom: Bitmap?) : View(ctx) {
    var game: IdleGame? = null
    var t = 0f
    /** 右邊留給按鈕的寬度 */
    var buttonsW = 0f
    /** 跳出來的傷害數字 */
    private class Pop(val text: String, val x: Float, val color: Int, val big: Boolean) { var age = 0f }
    private val pops = ArrayList<Pop>()
    var banner: String? = null
    var bannerT = 0f

    private val hud = hudPaint(d, 12f, 0xFFFFD23F.toInt())
    private val bossTag = hudPaint(d, 12f, 0xFFFF4D9D.toInt())
    private val popPaint = hudPaint(d, 12f, center = true)
    private val ground = Paint().apply { color = 0x88FFFFFF.toInt() }
    private val bar = Paint()
    private val bannerBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC000000.toInt() }

    /** 把這一幀的事件變成跳字 */
    fun feed(events: List<IdleGame.Event>) {
        val g = game ?: return
        for (e in events) when (e) {
            is IdleGame.Event.Hit -> pops += Pop(
                "-" + NUM.format(e.dmg) + if (e.crit) "!" else "",
                (if (e.onMob) g.mobX else IdleGame.PET_X) * width + (Math.random().toFloat() - 0.5f) * 14 * d,
                if (e.onMob) (if (e.crit) 0xFFFFD23F.toInt() else 0xFFFFFFFF.toInt()) else 0xFFFF6B6B.toInt(), e.crit,
            )
            is IdleGame.Event.Kill -> pops += Pop("+" + NUM.format(e.gold) + "G", g.mobX * width, 0xFFFFD23F.toInt(), false)
            IdleGame.Event.LevelUp -> pops += Pop("LEVEL UP!", IdleGame.PET_X * width, 0xFF4DE1FF.toInt(), true)
            IdleGame.Event.Stage -> Unit
            IdleGame.Event.Die -> pops += Pop("💫 退回上一關", IdleGame.PET_X * width + 30 * d, 0xFFFFFFFF.toInt(), false)
        }
        if (pops.size > 14) pops.subList(0, pops.size - 14).clear()
    }

    fun age(dt: Float) {
        pops.forEach { it.age += dt }; pops.removeAll { it.age > 1.1f }
        if (banner != null) { bannerT -= dt; if (bannerT <= 0) banner = null }
    }

    override fun onDraw(c: Canvas) {
        val g = game ?: return
        val groundY = height - 12 * d
        c.drawRect(0f, groundY, width.toFloat(), groundY + 1.5f * d, ground)
        // 經驗條
        val need = IdleGame.needExp(g.level).toFloat()
        bar.color = 0x66000000; c.drawRect(6 * d, height - 6 * d, width - 6 * d, height - 2.5f * d, bar)
        bar.color = 0xFF4DE1FF.toInt(); c.drawRect(6 * d, height - 6 * d, 6 * d + (width - 12 * d) * (g.exp / need).coerceIn(0f, 1f), height - 2.5f * d, bar)
        // 左上：等級、關卡、金幣
        val head = "Lv ${g.level}  關 ${IdleGame.stageName(g.stage)}  "
        c.drawText(head, 8 * d, 15 * d, hud)
        val end = coinText(c, 8 * d + hud.measureText(head), 15 * d, NUM.format(g.gold), hud, d)
        if (g.boss) c.drawText("  BOSS", end, 15 * d, bossTag)

        // 寵物
        val bw = 60 * d; val bh = bw * PetPainter.GH / PetPainter.GW
        val lunge = if (g.swingT < 0.12f) 6 * d else 0f
        val px = IdleGame.PET_X * width + lunge
        val walking = g.mobX > IdleGame.FIGHT_X && g.downT <= 0f
        val pose = when {
            g.downT > 0f -> Pose.DIZZY
            walking -> if ((t * 8).toInt() % 2 == 0) Pose.WALK_A else Pose.WALK_B
            g.swingT < 0.12f -> Pose.HAPPY
            else -> Pose.IDLE_A
        }
        val blink = g.hurtT < 0.25f && (g.hurtT * 20).toInt() % 2 == 0
        if (!blink) {
            c.save(); c.translate(px - bw / 2, groundY - bh)
            PetPainter.draw(c, cfg, custom, pose, bw, bh, 1, t)
            c.restore()
        }
        hpBar(c, px, groundY - bh * 0.82f, 34 * d, g.petHp.toFloat() / g.maxHp(), 0xFF7CFF6B.toInt())

        // 怪物
        if (g.downT <= 0f) {
            val u = (if (g.boss) 5.6f else 4f) * d
            val mx = g.mobX * width
            val flash = g.swingT < 0.08f && !walking
            MobSprite.draw(c, g.mob, mx, groundY, u, g.boss, flash, t)
            val mh = MobSprite.height(g.mob) * u + (if (g.mob == IdleGame.Mob.BAT || g.mob == IdleGame.Mob.GHOST) 3 * u else 0f)
            hpBar(c, mx, groundY - mh - 6 * d, if (g.boss) 46 * d else 28 * d, g.mobHp.toFloat() / g.mobMax, 0xFFE53950.toInt())
        }

        // 跳字
        for (p in pops) {
            popPaint.color = p.color; popPaint.textSize = (if (p.big) 14f else 11.5f) * d
            popPaint.alpha = (255 * (1f - (p.age - 0.6f).coerceAtLeast(0f) / 0.5f)).toInt().coerceIn(0, 255)
            c.drawText(p.text, p.x, groundY - 34 * d - p.age * 18 * d, popPaint)
        }
        popPaint.alpha = 255

        banner?.let { b ->
            val tw = popPaint.apply { textSize = 12f * d; color = 0xFFFFFFFF.toInt() }.measureText(b)
            val cx = (width - buttonsW) / 2 + 20 * d
            val r = RectF(cx - tw / 2 - 10 * d, 20 * d, cx + tw / 2 + 10 * d, 42 * d)
            c.drawRoundRect(r, 10 * d, 10 * d, bannerBg)
            c.drawText(b, cx, 36 * d, popPaint)
        }
    }

    private fun hpBar(c: Canvas, cx: Float, y: Float, w: Float, f: Float, col: Int) {
        bar.color = 0x99000000.toInt(); c.drawRect(cx - w / 2, y, cx + w / 2, y + 4 * d, bar)
        bar.color = col; c.drawRect(cx - w / 2, y, cx - w / 2 + w * f.coerceIn(0f, 1f), y + 4 * d, bar)
    }
}

/** 戰鬥列右上角的按鈕（⬆ 升級、▾ 收起、✕ 結束）；收起時變成角落的「⚔️ Lv12」小標籤 */
@SuppressLint("ViewConstructor")
class IdleButtons(ctx: Context, private val d: Float) : View(ctx) {
    var collapsed = false
        set(v) { if (field != v) { field = v; requestLayout(); invalidate() } }
    var level = 1
        set(v) { if (field != v) { field = v; invalidate() } }
    var onUp: () -> Unit = {}
    var onToggle: () -> Unit = {}
    var onClose: () -> Unit = {}

    private val box = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66000000 }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xFF4DE1FF.toInt() }
    private val text = hudPaint(d, 13f, 0xFF4DE1FF.toInt(), center = true)
    private val tab = hudPaint(d, 11f, 0xFFFFD23F.toInt(), center = true)
    private val labels = listOf("⬆", "▾", "✕")

    companion object {
        const val BTN = 30f
        const val GAP = 6f
        fun widthDp(collapsed: Boolean) = if (collapsed) 54f else 3 * BTN + 2 * GAP + 8f
        fun heightDp(collapsed: Boolean) = if (collapsed) 38f else BTN + 6f
    }

    override fun onDraw(c: Canvas) {
        edge.strokeWidth = 1.5f * d
        if (collapsed) {
            val r = RectF(1 * d, 1 * d, width + 12 * d, height - 1 * d)
            box.color = 0xCC1C2616.toInt(); c.drawRoundRect(r, 9 * d, 9 * d, box)
            edge.color = 0xFFFFD23F.toInt(); c.drawRoundRect(r, 9 * d, 9 * d, edge)
            c.drawText("⚔️", width / 2f, 16 * d, tab)
            c.drawText("Lv$level", width / 2f, 31 * d, tab)
            return
        }
        box.color = 0x66000000; edge.color = 0xFF4DE1FF.toInt()
        for (i in 0 until 3) {
            val l = 4 * d + i * (BTN + GAP) * d
            val r = RectF(l, 3 * d, l + BTN * d, 3 * d + BTN * d)
            c.drawRoundRect(r, 6 * d, 6 * d, box); c.drawRoundRect(r, 6 * d, 6 * d, edge)
            c.drawText(labels[i], r.centerX(), r.centerY() + 5 * d, text)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            if (collapsed) onToggle()
            else when (((e.x - 4 * d) / ((BTN + GAP) * d)).toInt().coerceIn(0, 2)) { 0 -> onUp(); 1 -> onToggle(); else -> onClose() }
        }
        return true
    }
}
