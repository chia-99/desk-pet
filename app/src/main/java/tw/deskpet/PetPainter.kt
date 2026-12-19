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

    /** 口渴時把顏色往灰色拉 */
    fun thirstyColor(c: Int): Int {
        val g = (Color.red(c) + Color.green(c) + Color.blue(c)) / 3
        fun mix(v: Int) = (v * 0.55f + g * 0.45f).toInt()
        return Color.argb(Color.alpha(c), mix(Color.red(c)), mix(Color.green(c)), mix(Color.blue(c)))
    }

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
            canvas.translate(left, top + HEADROOM * px)
            drawCustom(canvas, custom, pose, CW * px, (CH - HEADROOM) * px, facing, t)
            canvas.restore()
            deco.board?.let { drawBoard(canvas, it, deco.boardColor, left + px, top, 14 * px, 3.4f * px) }
        } else {
            val px = min(w / GW, h / GH)
            val left = (w - px * GW) / 2
            val top = h - px * GH
            val body = if (deco.thirsty) thirstyColor(cfg.color) else cfg.color
            CrabSprite.draw(canvas, pose, left + 2 * px, top + HEADROOM * px, px, body, facing)
            drawAccessories(canvas, pose, deco, left, top, px, facing)
        }
    }

    private fun drawAccessories(canvas: Canvas, pose: Pose, d: Deco, left: Float, top: Float, px: Float, facing: Int) {
        val sleep = pose == Pose.SLEEP
        val dy = if (sleep) 1 else 0          // 睡覺時頭比較低
        fun put(rows: List<String>, r: Int, c: Int) = CrabSprite.drawPixels(canvas, rows, r, c, left, top, px, ACC, facing, GW)
        val typing = pose == Pose.TYPE_A || pose == Pose.TYPE_B || pose == Pose.THINK
        if (d.scarf && !typing) put(SCARF, 8 + dy, 5)
        if (d.glasses && !sleep) put(GLASSES, 5, 7)
        if (d.board != null) {
            drawBoard(canvas, d.board, d.boardColor, left + 3 * px, top + 0.2f * px, 14 * px, 3.4f * px)
        } else {
            when (d.hat) {
                "party" -> put(PARTY_HAT, 1 + dy, 7)
                "crown" -> put(CROWN, 2 + dy, 7)
            }
            if (d.umbrella && !typing) put(UMBRELLA, 1, 11)
        }
        if (d.fan && !typing) put(FAN, 2, 1)
        if (d.thought > 0) drawThought(canvas, d.thought, left, top, px, facing)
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
