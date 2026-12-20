package tw.deskpet

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint

/** 姿勢：決定畫哪一格動畫 */
enum class Pose {
    IDLE_A, IDLE_B, WALK_A, WALK_B, SLEEP, HAPPY, TYPE_A, TYPE_B, THINK,
    DANGLE_A, DANGLE_B, DIZZY,
    /** 爬牆系列：畫的時候整隻轉 90°，腳貼著牆 */
    CLIMB_A, CLIMB_B, CLIMB_LOOK, CLIMB_WAVE, CLIMB_SLEEP,
    /** 降落傘：撐著傘往下飄、落地收傘（傘由 PetPainter 畫在頭頂） */
    PARA, PARA_LAND;

    val onWall get() = this == CLIMB_A || this == CLIMB_B || this == CLIMB_LOOK || this == CLIMB_WAVE || this == CLIMB_SLEEP
}

/**
 * 內建的像素螃蟹。每一格是 16×11 的字元圖：
 *  . 透明  C 鉗子  B 身體  D 陰影  L 腳  P 眼睛  K 腮紅  M 嘴巴  G/W 小鍵盤
 * 顏色全部由「身體顏色」推算，所以換一個顏色整隻都會跟著變。
 */
object CrabSprite {
    const val W = 16
    const val H = 11

    private val TOP_OPEN = listOf(
        ".CC..........CC.",
        "C..C..P..P..C..C",
        "CC.C..D..D..C.CC",
        ".CCC.BBBBBB.CCC.",
    )
    private val TOP_CLOSED = listOf(
        "................",
        ".CC...P..P...CC.",
        "CCCC..D..D..CCCC",
        ".CCC.BBBBBB.CCC.",
    )
    private val BODY = listOf(
        "...CBBBBBBBBC...",
        "...BBKBBBBKBB...",
        "...BBBBMMBBBB...",
        "...DBBBBBBBBD...",
        "....DDDDDDDD....",
    )
    private val BODY_HAPPY = listOf(
        "...CBBBBBBBBC...",
        "...BBKBBBBKBB...",
        "...BBBMMMMBBB...",
        "...DBBBMMBBBD...",
        "....DDDDDDDD....",
    )
    private val LEGS_A = listOf(
        "...L.L....L.L...",
        "..L..L....L..L..",
    )
    private val LEGS_B = listOf(
        "..L.L......L.L..",
        "...L..L..L..L...",
    )
    private val SLEEP = listOf(
        "................",
        "................",
        ".CC...DD..DD..CC",
        "CCCC.BBBBBB.CCCC",
        ".CC.BBBBBBBB.CC.",
        "...BBKBBBBKBB...",
        "...BBBBBBBBBB...",
        "...DBBBBBBBBD...",
        "....DDDDDDDD....",
        "...LLLL..LLLL...",
        "................",
    )

    /** 打字：左鉗敲鍵盤、右鉗舉起；另一格左右相反 */
    private val TYPE = listOf(
        "................",
        "......P..P......",
        "......D..D......",
        "....BBBBBBBB..CC",
        "...BBBBBBBBBB.CC",
        "...BBKBBBBKBB.D.",
        "..DBBBBMMBBBBD..",
        ".CCDBBBBBBBBD...",
        ".CCGGGGGGGGGGGG.",
        ".GWGWGWGWGWGWGW.",
        ".GGGGGGGGGGGGGG.",
    )

    /** 思考：抬頭往上看、右鉗托腮、左鉗放在鍵盤上 */
    private val THINK = listOf(
        "......P..P......",
        "......D..D......",
        "......D..D......",
        "....BBBBBBBB....",
        "...BBBBBBBBBB...",
        "...BBKBBBBKBB.CC",
        "..DBBBBBMBBBBDCC",
        ".CCDBBBBBBBBD...",
        ".CCGGGGGGGGGGGG.",
        ".GWGWGWGWGWGWGW.",
        ".GGGGGGGGGGGGGG.",
    )

    /** 被拎起來：鉗子舉高、嘴巴張開、腳在空中踢 */
    private val DANGLE_TOP = listOf(
        "CC............CC",
        "C.C..P....P..C.C",
        "CCC..D....D..CCC",
        ".C.CBBBBBBBBC.C.",
        "...BBBBBBBBBB...",
        "...BKBBBBBBKB...",
        "...BBBBMMBBBB...",
        "...DBBBMMBBBD...",
        "....DDDDDDDD....",
    )
    private val DANGLE_LEGS_A = listOf(
        "..L..L....L..L..",
        ".L....L..L....L.",
    )
    private val DANGLE_LEGS_B = listOf(
        ".....L.LL.L.....",
        "....L..LL..L....",
    )
    /** 頭暈：眼睛閉起來、嘴巴歪歪的（星星由 PetPainter 畫） */
    private val BODY_DIZZY = listOf(
        "...CBBBBBBBBC...",
        "...BBKBBBBKBB...",
        "...BBBMBBMBBB...",
        "...DBBBMMBBBD...",
        "....DDDDDDDD....",
    )
    /** 在牆上揮鉗子 */
    private val TOP_WAVE = listOf(
        ".CC.............",
        "C..C..P..P......",
        "CC.C..D..D...CC.",
        ".CCC.BBBBBB.CCCC",
    )

    val frames: Map<Pose, List<String>> = mapOf(
        Pose.IDLE_A to TOP_OPEN + BODY + LEGS_A,
        Pose.IDLE_B to TOP_CLOSED + BODY + LEGS_A,
        Pose.WALK_A to TOP_CLOSED + BODY + LEGS_A,
        Pose.WALK_B to TOP_CLOSED + BODY + LEGS_B,
        Pose.SLEEP to SLEEP,
        Pose.HAPPY to TOP_OPEN + BODY_HAPPY + LEGS_B,
        Pose.TYPE_A to TYPE,
        Pose.TYPE_B to TYPE.map { it.reversed() },
        Pose.THINK to THINK,
        Pose.DANGLE_A to DANGLE_TOP + DANGLE_LEGS_A,
        Pose.DANGLE_B to DANGLE_TOP + DANGLE_LEGS_B,
        Pose.DIZZY to TOP_CLOSED + BODY_DIZZY + LEGS_B,
        // 爬牆的格子是沒轉的樣子，PetPainter 再轉 90°
        Pose.CLIMB_A to TOP_CLOSED + BODY + LEGS_A,
        Pose.CLIMB_B to TOP_CLOSED + BODY + LEGS_B,
        Pose.CLIMB_LOOK to TOP_OPEN + BODY + LEGS_A,
        Pose.CLIMB_WAVE to TOP_WAVE + BODY_HAPPY + LEGS_A,
        Pose.CLIMB_SLEEP to SLEEP,
        Pose.PARA to TOP_OPEN + BODY_HAPPY + LEGS_B,
        Pose.PARA_LAND to TOP_CLOSED + BODY_HAPPY + LEGS_A,
    )

    fun shade(color: Int, f: Float): Int = Color.argb(
        Color.alpha(color),
        (Color.red(color) * f).toInt().coerceIn(0, 255),
        (Color.green(color) * f).toInt().coerceIn(0, 255),
        (Color.blue(color) * f).toInt().coerceIn(0, 255),
    )

    private fun palette(body: Int): Map<Char, Int> = mapOf(
        'C' to body,
        'B' to body,
        'D' to shade(body, 0.72f),
        'L' to shade(body, 0.6f),
        'M' to shade(body, 0.45f),
        'P' to 0xFF222222.toInt(),
        'K' to 0xFFFF8FA3.toInt(),
        'G' to 0xFF5E6670.toInt(),
        'W' to 0xFFE8ECEF.toInt(),
    )

    private val paint by lazy { Paint().apply { isAntiAlias = false } }

    /** 畫任意字元圖；gridW 是翻面時的鏡像寬度 */
    fun drawPixels(
        canvas: Canvas, rows: List<String>, row0: Int, col0: Int,
        left: Float, top: Float, px: Float, pal: Map<Char, Int>, facing: Int, gridW: Int,
    ) {
        for ((r, row) in rows.withIndex()) for (c in row.indices) {
            val color = pal[row[c]] ?: continue
            val gc = col0 + c
            val col = if (facing < 0) gridW - 1 - gc else gc
            paint.color = color
            val x = left + col * px
            val y = top + (row0 + r) * px
            canvas.drawRect(x, y, x + px + 0.5f, y + px + 0.5f, paint)
        }
    }

    /** 在 (left, top) 畫一隻螃蟹（或企鵝），每個像素邊長 px；facing = -1 時左右翻轉 */
    fun draw(canvas: Canvas, pose: Pose, left: Float, top: Float, px: Float, body: Int, facing: Int = 1, species: String = "crab") {
        val pal = when (species) { "penguin" -> PenguinSprite.palette; "snowman" -> SnowmanSprite.palette(body); else -> palette(body) }
        val rows = when (species) { "penguin" -> PenguinSprite.frames; "snowman" -> SnowmanSprite.frames; else -> frames }.getValue(pose)
        for ((r, row) in rows.withIndex()) {
            for (c in row.indices) {
                val color = pal[row[c]] ?: continue
                val col = if (facing < 0) W - 1 - c else c
                paint.color = color
                val x = left + col * px
                val y = top + r * px
                // 多畫 0.5px 避免縮放時格子之間出現細縫
                canvas.drawRect(x, y, x + px + 0.5f, y + px + 0.5f, paint)
            }
        }
    }
}
