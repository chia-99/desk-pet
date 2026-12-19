package tw.deskpet

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint

/** 姿勢：決定畫哪一格動畫 */
enum class Pose { IDLE_A, IDLE_B, WALK_A, WALK_B, SLEEP, HAPPY }

/**
 * 內建的像素螃蟹。每一格是 16×11 的字元圖：
 *  . 透明  C 鉗子  B 身體  D 陰影  L 腳  P 眼睛  K 腮紅  M 嘴巴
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

    val frames: Map<Pose, List<String>> = mapOf(
        Pose.IDLE_A to TOP_OPEN + BODY + LEGS_A,
        Pose.IDLE_B to TOP_CLOSED + BODY + LEGS_A,
        Pose.WALK_A to TOP_CLOSED + BODY + LEGS_A,
        Pose.WALK_B to TOP_CLOSED + BODY + LEGS_B,
        Pose.SLEEP to SLEEP,
        Pose.HAPPY to TOP_OPEN + BODY_HAPPY + LEGS_B,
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
    )

    private val paint by lazy { Paint().apply { isAntiAlias = false } }

    /** 在 (left, top) 畫一隻螃蟹，每個像素邊長 px；facing = -1 時左右翻轉 */
    fun draw(canvas: Canvas, pose: Pose, left: Float, top: Float, px: Float, body: Int, facing: Int = 1) {
        val pal = palette(body)
        val rows = frames.getValue(pose)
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
