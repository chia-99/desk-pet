package tw.deskpet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/** 寵物身上的配件與狀態 */
data class Deco(
    val hat: String = "",            // "", "party", "crown"
    val glasses: Boolean = false,
    val scarf: Boolean = false,
    val umbrella: Boolean = false,   // 下雨／下雪
    val fan: Boolean = false,        // 很熱
    val board: String? = null,       // 舉著的牌子（便利貼／倒數日）
    val boardColor: Int = Color.WHITE,
    val thirsty: Boolean = false,    // 口渴時顏色變淡
    val thought: Int = 0,            // 思考泡泡顆數 0–3
    val tilt: Float = 0f,            // 擺盪／旋轉角度（度）
    val torch: Boolean = false,      // 舉著手電筒
    val torchT: Float = 99f,         // 手電筒打開幾秒了（播開燈動畫）
    val shake: Boolean = false,      // 被抓著用力甩：兩邊畫速度線
    val swirl: Float = Float.NaN,    // 被抓著繞圈：轉圈軌跡的角度（度）
    val swing: Float = Float.NaN,    // 坐在鞦韆上：跟著鞦韆擺的角度（度），以腳底為支點
    val music: Int = 0,              // 手機在放音樂：冒音符，0 = 沒有，1–3 = 少／中／多
)

/** 畫出寵物：內建螃蟹或使用者自己的圖片，懸浮視窗和設定頁預覽共用 */
object PetPainter {
    /** 螃蟹外框：20×15 格，螃蟹本體 16×11 放在 (2,4)，上方 4 格留給帽子、牌子、雨傘 */
    const val GW = 20
    const val GH = 15
    /** 自訂圖片外框：16×18 格，圖片在下方 14 格 */
    private const val CW = 16
    private const val CH = 18
    /** 外框頂端留白的格數（對話泡泡要扣掉） */
    const val HEADROOM = 4

    fun unitPx(cfg: PetConfig, density: Float, scale: Float = 1f) = cfg.size * density * scale

    /** 寵物外框大小（px） */
    fun boxSize(cfg: PetConfig, density: Float, scale: Float = 1f): Pair<Int, Int> {
        val unit = unitPx(cfg, density, scale)
        return if (cfg.useCustomImage) Pair((CW * unit).toInt(), (CH * unit).toInt())
        else Pair((GW * unit).toInt(), (GH * unit).toInt())
    }

    fun loadCustom(ctx: Context): Bitmap? {
        val f = File(ctx.filesDir, PetConfig.CUSTOM_FILE)
        return if (f.exists()) BitmapFactory.decodeFile(f.path) else null
    }

    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val boardPaint by lazy { Paint(Paint.ANTI_ALIAS_FLAG) }
    private val textPaint by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF333333.toInt(); typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER } }

    private val ACC = mapOf(
        'R' to 0xFFE53935.toInt(), 'Y' to 0xFFFFC928.toInt(), 'S' to 0xFF1E1E1E.toInt(),
        'U' to 0xFF3F7FD8.toInt(), 'V' to 0xFF7E57C2.toInt(), 'H' to 0xFF4E342E.toInt(),
        'F' to 0xFFB3E5FC.toInt(), 'E' to 0xFF66BB6A.toInt(),
    )
    private val PARTY_HAT = listOf("..YY..", "..RR..", ".RYYR.", "RRRRRR")
    private val CROWN = listOf("Y.YY.Y", "YYEEYY", "YYYYYY")
    private val GLASSES = listOf("SSSSSS", ".S..S.")
    private val SCARF = listOf("UUUUUUUUUU", "........UU", ".........U")
    private val UMBRELLA = listOf("...VVV...", ".VVVVVVV.", "VVVVVVVVV", "....H....")
    private val FAN = listOf(".FFF.", "FFFFF", "..H..")
    private val P_SCARF = listOf("UUUUUUUUUU", ".......UU.", ".......UU.")
    /** 降落傘：扁扁的傘面＋兩條傘繩接到舉高的鉗子 */
    private val CHUTE = listOf(
        "...OORRWWRROO...",
        ".ORRRRWWWWRRRRO.",
        ".OOOOOOOOOOOOOO.",
        ".N............N.",
    )
    /** 落地：傘塌下來蓋在身後 */
    private val CHUTE_FOLD = listOf(
        "..OORR",
        "ORRWWRO",
        "..ORWWRO",
        "..ORRRRO",
        "...OOOO.",
    )
    private val CHUTE_PAL = mapOf('O' to 0xFF8E1B1B.toInt(), 'R' to 0xFFE53935.toInt(), 'W' to 0xFFFFFFFF.toInt(), 'N' to 0xFF6D6D6D.toInt())

    /** 口渴時把顏色往灰色拉 */
    fun thirstyColor(c: Int): Int {
        val g = (Color.red(c) + Color.green(c) + Color.blue(c)) / 3
        fun mix(v: Int) = (v * 0.55f + g * 0.45f).toInt()
        return Color.argb(Color.alpha(c), mix(Color.red(c)), mix(Color.green(c)), mix(Color.blue(c)))
    }

    /** 這一格的畫面會不會隨時間變（不會的話姿勢、配件沒變就不用重畫） */
    fun animated(cfg: PetConfig, custom: Bitmap?, pose: Pose, deco: Deco): Boolean =
        (cfg.useCustomImage && custom != null) || pose == Pose.DIZZY || deco.shake || (deco.torch && deco.torchT < TORCH_ANIM)

    /** 手電筒開燈動畫長度（秒），之後畫面固定 */
    const val TORCH_ANIM = 1.7f

    /**
     * @param t 秒數，用來做自訂圖片的彈跳動畫
     */
    fun draw(
        canvas: Canvas, cfg: PetConfig, custom: Bitmap?, pose: Pose, w: Float, h: Float,
        facing: Int, t: Float, deco: Deco = Deco(),
    ) {
        if (cfg.useCustomImage && custom != null) {
            val px = min(w / CW, h / CH)
            val left = (w - px * CW) / 2
            val top = h - px * CH
            canvas.save()
            if (pose.onWall) {
                // 自訂圖片爬牆：整張轉 90°，貼著牆
                val cx = w / 2; val cy = top + HEADROOM * px + (CH - HEADROOM) * px / 2
                canvas.rotate(if (facing > 0) -90f else 90f, cx, cy)
            } else if (deco.tilt != 0f) canvas.rotate(deco.tilt, w / 2, top + HEADROOM * px)
            canvas.translate(left, top + HEADROOM * px)
            drawCustom(canvas, custom, pose, CW * px, (CH - HEADROOM) * px, facing, t)
            canvas.restore()
            if (pose == Pose.PARA) {
                canvas.save(); if (deco.tilt != 0f) canvas.rotate(deco.tilt, w / 2, top + px)
                CrabSprite.drawPixels(canvas, CHUTE, 0, 0, left, top, px, CHUTE_PAL, 1, CW)
                canvas.restore()
            }
            if (pose != Pose.PARA) deco.board?.let { drawBoard(canvas, it, deco.boardColor, left + px, top, 14 * px, 3.4f * px) }
            if (deco.music > 0) drawNotes(canvas, w, top, px, t, deco.music)
        } else {
            val px = min(w / GW, h / GH)
            val left = (w - px * GW) / 2
            val top = h - px * GH
            val sp = cfg.species
            // 雪人：身體顏色＝圍巾顏色；不戴圍巾就是白的
            val base = if (sp == "snowman" && !cfg.scarfOn) 0xFFFAFCFF.toInt() else cfg.color
            val body = if (deco.thirsty) thirstyColor(base) else base
            if (pose.onWall) {
                drawOnWall(canvas, pose, w, top, px, body, facing, sp)
                return
            }
            // 音符畫在身體後面：從寵物背後冒出來往上飄
            if (deco.music > 0) drawNotes(canvas, w, top, px, t, deco.music)
            canvas.save()
            // 拎著時以頭頂為支點擺盪；甩出去時繞身體中心轉
            // 企鵝走路左右搖擺
            val waddle = if (sp == "penguin" || sp == "snowman") when (pose) { Pose.WALK_A -> -7f; Pose.WALK_B -> 7f; else -> 0f } else 0f
            val tiltAll = deco.tilt + waddle + (if (deco.swing.isNaN()) 0f else deco.swing)
            if (tiltAll != 0f) {
                // 轉的時候稍微縮小，不要被視窗邊緣切掉
                // 撐傘時以傘面為支點，整隻吊在傘下擺
                val pvy0 = when { pose == Pose.PARA -> 1f; abs(tiltAll) > 40f -> 9.5f; waddle != 0f || !deco.swing.isNaN() -> 14.8f; else -> 5f }
                val pvx = left + 10 * px; val pvy = top + pvy0 * px
                val a = Math.toRadians(tiltAll.toDouble())
                val sc = 1f / (abs(kotlin.math.cos(a)) + abs(sin(a)) * 0.75).toFloat().coerceAtLeast(1f)
                canvas.rotate(tiltAll, pvx, pvy)
                canvas.scale(sc, sc, pvx, pvy)
            }
            CrabSprite.draw(canvas, pose, left + 2 * px, top + HEADROOM * px, px, body, facing, sp)
            drawAccessories(canvas, pose, deco, left, top, px, facing, sp, cfg)
            if (pose == Pose.DIZZY) drawStars(canvas, left, top, px, t)
            canvas.restore()
            if (deco.shake) drawShakeLines(canvas, w, top, px, t)
            if (!deco.swirl.isNaN()) drawSwirl(canvas, left, top, px, deco.swirl)
        }
    }

    /**
     * 爬牆：整隻轉 90°、腳貼著牆。轉完是 11 寬 × 16 高，縮成 15 格高才放得進外框。
     * facing = 1 在右牆（腳朝右），-1 在左牆（腳朝左）
     */
    private fun drawOnWall(canvas: Canvas, pose: Pose, w: Float, top: Float, px: Float, body: Int, facing: Int, sp: String) {
        val s = px * GH / CrabSprite.W
        val cx = if (facing > 0) w - CrabSprite.H * s / 2 else CrabSprite.H * s / 2
        val cy = top + GH * px / 2
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(if (facing > 0) -90f else 90f)
        CrabSprite.draw(canvas, pose, -CrabSprite.W * s / 2, -CrabSprite.H * s / 2, s, body, 1, sp)
        canvas.restore()
        if (pose == Pose.CLIMB_SLEEP) {
            zPaint.textSize = 3f * px
            canvas.drawText("z", cx - facing * 6f * px, top + 3f * px, zPaint)
        }
    }

    /** 像素音符：♪（一個符頭）和 ♫（兩個符頭連在一起） */
    private val NOTE1 = listOf(".XX.", ".X.X", ".X..", "XX..", "XX..")
    private val NOTE2 = listOf(".XXXX", ".X..X", ".X..X", "XX.XX", "XX.XX")
    private val NOTE_COLORS = listOf(0xFFFFC928, 0xFFEC6FA0, 0xFF29B6F6, 0xFF7CB342).map { it.toInt() }
    private val notePaint by lazy { Paint() }

    /**
     * 放音樂：音符從寵物兩側輪流往上飄、慢慢變淡。
     * 只跟時間有關（不用記粒子），amount 1–3 決定同時幾顆。
     */
    private fun drawNotes(canvas: Canvas, w: Float, top: Float, px: Float, t: Float, amount: Int) {
        val n = amount + 1
        val life = 2.2f
        val s = px * 0.55f
        for (k in 0 until n) {
            val ph = (t / life + k.toFloat() / n) % 1f
            val idx = ((t / life + k.toFloat() / n).toInt() + k) % 4
            val side = if ((idx + k) % 2 == 0) -1 else 1
            val x0 = w / 2 + side * (6.5f + (idx % 2) * 1.2f) * px
            val x = x0 + sin(ph * 6.28f + k) * 1.2f * px
            val y = top + (9f - ph * 6.2f) * px
            notePaint.color = NOTE_COLORS[idx]
            notePaint.alpha = (255 * ((1f - ph) / 0.4f).coerceIn(0f, 1f) * (ph * 6f).coerceAtMost(1f)).toInt()
            val shape = if (idx % 2 == 0) NOTE1 else NOTE2
            for ((r, row) in shape.withIndex()) for ((c, ch) in row.withIndex()) if (ch == 'X') {
                val l = x + (c - row.length / 2f) * s; val tp = y + (r - 5) * s
                canvas.drawRect(l, tp, l + s, tp + s, notePaint)
            }
        }
    }

    private val zPaint by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF5B6EE1.toInt(); typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER } }
    private val starPaint by lazy { Paint().apply { color = 0xFFF5C518.toInt() } }

    private val linePaint by lazy { Paint().apply { color = 0xAA8899AA.toInt() } }
    /** 被甩：左右兩邊三條閃動的速度線 */
    private fun drawShakeLines(canvas: Canvas, w: Float, top: Float, px: Float, t: Float) {
        val on = (t * 12f).toInt() % 2 == 0
        val th = px * 0.5f
        for (k in 0 until 3) {
            val y = top + (6f + k * 2.6f + if (on) 0.6f else 0f) * px
            val len = (if (k == 1) 2.2f else 1.6f) * px
            canvas.drawRect(0.2f * px, y, 0.2f * px + len, y + th, linePaint)
            canvas.drawRect(w - 0.2f * px - len, y, w - 0.2f * px, y + th, linePaint)
        }
    }

    /** 被抓著繞圈：身後一段虛線軌跡 */
    private fun drawSwirl(canvas: Canvas, left: Float, top: Float, px: Float, deg: Float) {
        val cx = left + 10 * px; val cy = top + 9 * px; val r = 6.6f * px
        val s = px * 0.45f
        for (k in 0 until 7) {
            val a = Math.toRadians((deg - 25f - k * 18f).toDouble())
            linePaint.alpha = 200 - k * 25
            val x = cx + kotlin.math.cos(a).toFloat() * r; val y = cy + sin(a).toFloat() * r
            canvas.drawRect(x - s, y - s, x + s, y + s, linePaint)
        }
        linePaint.alpha = 0xAA
    }

    /** 頭暈：三顆像素星星繞著頭轉 */
    private fun drawStars(canvas: Canvas, left: Float, top: Float, px: Float, t: Float) {
        val p = px * 0.8f
        for (k in 0 until 3) {
            val a = t * 5f + k * 2.094f
            val x = left + (10f + 4.5f * kotlin.math.cos(a)) * px
            val y = top + (3.2f + 1.2f * sin(a)) * px
            canvas.drawRect(x - p / 2, y - p * 1.5f, x + p / 2, y + p * 1.5f, starPaint)
            canvas.drawRect(x - p * 1.5f, y - p / 2, x + p * 1.5f, y + p / 2, starPaint)
        }
    }

    /** 直立的手電筒：上面是燈頭，握把插在前面那隻鉗子裡 */
    private val TORCH = listOf(
        ".ll.",
        "SllS",
        ".SS.",
        ".SS.",
        ".SS.",
    )
    private val glowPaint by lazy { Paint(Paint.ANTI_ALIAS_FLAG) }

    private val rayPaint by lazy { Paint() }
    private val clickPaint by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF444444.toInt(); typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER } }

    /**
     * 手電筒：舉在前面那隻鉗子上，燈頭發光（光不能畫出寵物視窗外，所以用光暈表示）。
     * 開燈動畫 tt（秒）：0–0.35 舉起來 → 0.35「喀」按開關 → 0.5 閃兩下 → 0.9 亮起來、光芒四射 → 1.6 穩定
     */
    private fun drawTorch(canvas: Canvas, left: Float, top: Float, px: Float, facing: Int, tt: Float = 99f) {
        val cx = left + (if (facing < 0) 4f else GW - 4f) * px
        val rise = (1f - (tt / 0.35f).coerceIn(0f, 1f)).let { it * it } * 3f   // 從鉗子裡往上舉
        val cy = top + (0.9f + rise) * px
        val lit = tt >= 0.9f || tt in 0.5f..0.58f || tt in 0.68f..0.76f
        if (lit) {
            val r = 3.2f * when {
                tt < 0.9f -> 0.55f
                tt < 1.15f -> 0.55f + (tt - 0.9f) / 0.25f * 0.95f              // 一口氣亮起來
                tt < 1.6f -> 1.5f - (tt - 1.15f) / 0.45f * 0.5f                // 再收回一般大小
                else -> 1f + 0.04f * sin(tt * 3f)                               // 微微閃爍
            }
            glowPaint.shader = android.graphics.RadialGradient(cx, cy, r * px, intArrayOf(0xCCFFF59D.toInt(), 0x00FFF59D), null, android.graphics.Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, r * px, glowPaint)
        }
        if (tt in 0.9f..1.6f) {
            // 八道像素光芒往外散開、慢慢變淡
            val k = (tt - 0.9f) / 0.7f
            rayPaint.color = Color.argb((255 * (1f - k)).toInt(), 255, 213, 79)
            val d = (2.2f + k * 3.5f) * px; val s = px * 0.45f
            for (i in 0 until 8) {
                val a = i * PI / 4
                val rx = cx + kotlin.math.cos(a).toFloat() * d; val ry = cy + sin(a).toFloat() * d
                canvas.drawRect(rx - s, ry - s, rx + s, ry + s, rayPaint)
            }
        }
        if (tt in 0.3f..0.65f) {
            clickPaint.textSize = 2.2f * px
            canvas.drawText("喀", cx - facing * 3.5f * px, cy + 2.5f * px, clickPaint)
        }
        canvas.save(); canvas.translate(0f, rise * px)
        CrabSprite.drawPixels(canvas, TORCH, 0, 2, left, top, px, ACC + mapOf('l' to (if (lit) 0xFFFFF9C4 else 0xFF9E9E9E).toInt()), -facing, GW)
        canvas.restore()
    }

    private fun drawAccessories(canvas: Canvas, pose: Pose, d: Deco, left: Float, top: Float, px: Float, facing: Int, sp: String = "crab", cfg: PetConfig? = null) {
        val sleep = pose == Pose.SLEEP
        val penguin = sp == "penguin"
        val dy = if (sleep) (if (penguin || sp == "snowman") 2 else 1) else 0          // 睡覺時頭比較低
        fun put(rows: List<String>, r: Int, c: Int) = CrabSprite.drawPixels(canvas, rows, r, c, left, top, px, ACC, facing, GW)
        val typing = pose == Pose.TYPE_A || pose == Pose.TYPE_B || pose == Pose.THINK
        if (sp == "snowman") {
            // 雪人的圍巾畫在本體裡；眼鏡對齊眼睛（第 6 列）
            if (d.glasses && !sleep) put(GLASSES, 6, 7)
        } else if (penguin) {
            // 企鵝：圍巾圍在脖子（第 9 列），顏色跟著設定；眼鏡對齊眼睛（第 7 列）
            val scarfColor = if (cfg != null && cfg.scarfOn) cfg.color else if (d.scarf) ACC.getValue('U') else null
            if (scarfColor != null && !typing && pose != Pose.DANGLE_A && pose != Pose.DANGLE_B)
                CrabSprite.drawPixels(canvas, P_SCARF, 9 + dy, 5, left, top, px, mapOf('U' to scarfColor), facing, GW)
            if (d.glasses && !sleep) put(GLASSES, 7, 7)
        } else {
            if (d.scarf && !typing) put(SCARF, 8 + dy, 5)
            if (d.glasses && !sleep) put(GLASSES, 5, 7)
        }
        if (pose == Pose.PARA) Unit   // 頭頂被降落傘佔走了
        else if (d.board != null) {
            drawBoard(canvas, d.board, d.boardColor, left + 3 * px, top + 0.2f * px, 14 * px, 3.4f * px)
        } else {
            when (d.hat) {
                "party" -> put(PARTY_HAT, 1 + dy, 7)
                "crown" -> put(CROWN, 2 + dy, 7)
            }
            if (d.umbrella && !typing) put(UMBRELLA, 1, 11)
        }
        if (d.fan && !typing) put(FAN, 2, 1)
        if (pose == Pose.PARA) CrabSprite.drawPixels(canvas, CHUTE, 0, 2, left, top, px, CHUTE_PAL, facing, GW)
        if (pose == Pose.PARA_LAND) CrabSprite.drawPixels(canvas, CHUTE_FOLD, 3, 10, left, top, px, CHUTE_PAL, facing, GW)
        if (d.thought > 0) drawThought(canvas, d.thought, left, top, px, facing)
        if (d.torch && !sleep) drawTorch(canvas, left, top, px, facing, d.torchT)
    }

    private val thoughtFill by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE } }
    private val thoughtLine by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF888888.toInt(); style = Paint.Style.STROKE } }
    private val thoughtDot by lazy { Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF555555.toInt() } }

    /** 頭上右側的思考泡泡：小 → 中 → 大（大的裡面有「…」） */
    private fun drawThought(canvas: Canvas, n: Int, left: Float, top: Float, px: Float, facing: Int) {
        thoughtLine.strokeWidth = (px * 0.25f).coerceAtLeast(1f)
        fun gx(c: Float) = left + (if (facing < 0) GW - c else c) * px
        fun circ(c: Float, r: Float, rad: Float) {
            canvas.drawCircle(gx(c), top + r * px, rad * px, thoughtFill)
            canvas.drawCircle(gx(c), top + r * px, rad * px, thoughtLine)
        }
        circ(15.2f, 4.4f, 0.55f)
        if (n >= 2) circ(16.4f, 3.1f, 0.85f)
        if (n >= 3) {
            circ(17.6f, 1.5f, 1.5f)
            for (c in listOf(16.8f, 17.6f, 18.4f)) canvas.drawCircle(gx(c), top + 1.6f * px, 0.22f * px, thoughtDot)
        }
    }

    private fun drawBoard(canvas: Canvas, text: String, color: Int, x: Float, y: Float, w: Float, h: Float) {
        val r = RectF(x, y, x + w, y + h)
        boardPaint.style = Paint.Style.FILL; boardPaint.color = color
        canvas.drawRoundRect(r, h * 0.15f, h * 0.15f, boardPaint)
        boardPaint.style = Paint.Style.STROKE; boardPaint.color = 0xFF6D4C41.toInt(); boardPaint.strokeWidth = h * 0.08f
        canvas.drawRoundRect(r, h * 0.15f, h * 0.15f, boardPaint)
        textPaint.textSize = h * 0.55f
        var s = text
        val n = textPaint.breakText(s, true, w * 0.9f, null)
        if (n < s.length) s = s.take((n - 1).coerceAtLeast(1)) + "…"
        canvas.drawText(s, x + w / 2, y + h / 2 - (textPaint.ascent() + textPaint.descent()) / 2, textPaint)
    }

    private fun drawCustom(canvas: Canvas, bmp: Bitmap, pose: Pose, w: Float, h: Float, facing: Int, t: Float) {
        // 圖片等比例縮放後置底置中，再依姿勢做擠壓／彈跳
        val s = min(w / bmp.width, h / bmp.height) * 0.9f
        val bw = bmp.width * s
        val bh = bmp.height * s
        var sx = 1f; var sy = 1f; var dy = 0f; var rot = 0f
        when (pose) {
            Pose.WALK_A, Pose.WALK_B -> { dy = -abs(sin(t * 2 * PI * 3).toFloat()) * h * 0.06f; rot = sin(t * 2 * PI * 3).toFloat() * 4f }
            Pose.IDLE_A, Pose.IDLE_B -> { val b = sin(t * 2 * PI * 0.8).toFloat(); sy = 1f + b * 0.03f; sx = 1f - b * 0.03f }
            Pose.SLEEP -> { sy = 0.88f + sin(t * 2 * PI * 0.4).toFloat() * 0.02f; sx = 1.06f }
            Pose.HAPPY -> { sy = 1.08f; sx = 0.94f; rot = sin(t * 2 * PI * 4).toFloat() * 8f }
            Pose.TYPE_A -> { sy = 0.95f; rot = -3f }
            Pose.TYPE_B -> { sy = 0.95f; rot = 3f }
            Pose.THINK -> { rot = sin(t * 2 * PI * 0.5).toFloat() * 5f }
            Pose.DANGLE_A, Pose.DANGLE_B -> { sy = 1.06f; sx = 0.95f; rot = sin(t * 2 * PI * 4).toFloat() * 6f }
            Pose.DIZZY -> { rot = sin(t * 2 * PI * 1.5).toFloat() * 10f }
            Pose.CLIMB_A, Pose.CLIMB_B -> { dy = -abs(sin(t * 2 * PI * 3).toFloat()) * h * 0.04f }
            Pose.CLIMB_LOOK, Pose.CLIMB_WAVE -> { rot = sin(t * 2 * PI * 0.6).toFloat() * 4f }
            Pose.CLIMB_SLEEP -> { sy = 0.92f }
            Pose.PARA -> { sy = 1.04f; sx = 0.97f }
            Pose.PARA_LAND -> { sy = 0.9f + 0.1f * abs(sin(t * 2 * PI * 1.2).toFloat()); sx = 1.05f }
        }
        canvas.save()
        canvas.translate(w / 2, h + dy)
        canvas.rotate(rot)
        canvas.scale(sx * (if (facing > 0) -1f else 1f), sy)   // 圖片預設朝左，往右走時翻面
        bmpPaint.alpha = if (pose == Pose.SLEEP) 220 else 255
        canvas.drawBitmap(bmp, null, RectF(-bw / 2, -bh, bw / 2, 0f), bmpPaint)
        canvas.restore()
    }
}
