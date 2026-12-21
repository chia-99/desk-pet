package tw.deskpet

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** 輪盤用的 12×12 像素圖示 */
object PixelIcons {
    private val pal = mapOf(
        'K' to Color(0xFF3B2A20), 'W' to Color(0xFFFFFFFF), 'R' to Color(0xFFE53935), 'Y' to Color(0xFFFFD54F),
        'y' to Color(0xFFE0B83C), 'G' to Color(0xFFB0BEC5), 'E' to Color(0xFF7CB342), 'O' to Color(0xFFFF8A50),
        'B' to Color(0xFF4FC3F7), 'b' to Color(0xFFB3E5FC), 'S' to Color(0xFFF4A261), 'P' to Color(0xFFBA68C8),
        'D' to Color(0xFF263238), 'L' to Color(0xFFFFF9C4),
    )
    val icons = mapOf(
        "remind" to listOf(
            ".RR......RR.", "RRR.KKKK.RRR", "R.KKWWWWKK.R", "..KWWWKWWWK.", ".KWWWWKWWWWK", ".KWWWWKWWWWK",
            ".KWWWWKKKWWK", ".KWWWWWWWWWK", "..KWWWWWWWK.", "...KKWWWKK..", "..K..KKK..K.", "............"),
        "calc" to listOf(
            ".KKKKKKKKKK.", ".KGGGGGGGGK.", ".KGEEEEEEGK.", ".KGEEEEEEGK.", ".KGGGGGGGGK.", ".KGWGWGWGOK.",
            ".KGGGGGGGGK.", ".KGWGWGWGOK.", ".KGGGGGGGGK.", ".KGWGWGWGOK.", ".KGGGGGGGGK.", ".KKKKKKKKKK."),
        "note" to listOf(
            ".....RR.....", ".YYYYRRYYYY.", ".YYYYYYYYYY.", ".YKKKKKKKYY.", ".YYYYYYYYYY.", ".YKKKKKYYYY.",
            ".YYYYYYYYYY.", ".YKKKKKKYYY.", ".YYYYYYYYYY.", ".YYYYYYYYyy.", ".YYYYYYYYy..", ".YYYYYYYy..."),
        "decide" to listOf(
            "............", ".KKKKKKKKKK.", ".KWWWWWWWWK.", ".KWKKWWWWWK.", ".KWKKWWWWWK.", ".KWWWRRWWWK.",
            ".KWWWRRWWWK.", ".KWWWWWKKWK.", ".KWWWWWKKWK.", ".KWWWWWWWWK.", ".KKKKKKKKKK.", "............"),
        "water" to listOf(
            ".....BB.....", ".....BB.....", "....BBBB....", "....BBBB....", "...BBBBBB...", "..BbBBBBBB..",
            "..BbBBBBBB..", "..BbBBBBBB..", "..BBBBBBBB..", "...BBBBBB...", "....BBBB....", "............"),
        "feed" to listOf(
            "............", "....OOOO....", "...OOOOOO...", "..OOKOOOOO..", "..OOOOO.OO..", "..OOOO...O..",
            "..OOO.......", "..OOOO......", "...OOOOO....", "....SSSSS...", ".....SSS....", "............"),
        "countdown" to listOf(
            ".KKKKKKKKKK.", "..KWWWWWWK..", "..KYYYYYYK..", "...KYYYYK...", "....KYYK....", ".....KK.....",
            ".....KK.....", "....KWWK....", "...KWWYWK...", "..KWWYYYWK..", "..KYYYYYYK..", ".KKKKKKKKKK."),
        "torch" to listOf(
            "............", "........Y..Y", ".........Y..", "KKKKKKKKK...", "KDDDDDDKLKYY", "KDRDDDDKLKYY",
            "KDDDDDDKLKYY", "KKKKKKKKK...", ".........Y..", "........Y..Y", "............", "............"),
        "marquee" to listOf(
            "............", "KKKKKKKKKKKK", "KDDDDDDDDDDK", "KDYDYYDYDYDK", "KDYDYDDYYYDK", "KDDDDDDDDDDK",
            "KKKKKKKKKKKK", ".....KK.....", ".....KK.....", ".....KK.....", "....KKKK....", "............"),
        "memo" to listOf(
            "..K.K.K.K...", ".KKKKKKKKKK.", ".KLLLLLLLLK.", ".KLKKKKKKLK.", ".KLLLLLLLLK.", ".KLKKKKKLLK.",
            ".KLLLLLLLLK.", ".KLKKKKKKLK.", ".KLLLLLLLLK.", ".KLKKKLLRRK.", ".KLLLLLLRRK.", ".KKKKKKKKKK."),
        "timetable" to listOf(
            "..K......K..", ".RRRRRRRRRR.", ".RRRRRRRRRR.", ".KWWWWWWWWK.", ".KWBWBWBWBK.", ".KWWWWWWWWK.",
            ".KWBWBWBWBK.", ".KWWWWWWWWK.", ".KWBWBWEWBK.", ".KWWWWWWWWK.", ".KKKKKKKKKK.", "............"),
        "game" to listOf(
            "....RRRR....", "...RRRRRR...", "...RRWRRR...", "...RRRRRR...", "....RRRR....", ".....KK.....",
            ".....KK.....", "..KKKKKKKK..", ".KDDDDDDYDK.", ".KDDDDDDDDK.", ".KKKKKKKKKK.", "............"),
        "close" to listOf(
            "............", "..KK....KK..", "...KK..KK...", "....KKKK....", ".....KK.....", "....KKKK....",
            "...KK..KK...", "..KK....KK..", "............", "............", "............", "............"),
    )

    @Composable
    fun Icon(id: String, size: Dp, dark: Boolean = false) {
        val rows = icons[id] ?: return
        Canvas(Modifier.size(size)) {
            val px = this.size.width / 12f
            rows.forEachIndexed { r, row ->
                row.forEachIndexed { c, ch ->
                    var col = pal[ch] ?: return@forEachIndexed
                    if (dark && ch == 'K' && id == "close") col = Color(0xFFF1E3D3)
                    drawRect(col, Offset(c * px, r * px), Size(px + 0.5f, px + 0.5f))
                }
            }
        }
    }
}

/** 像素風按鈕：粗框＋方塊陰影，按下去會凹下去 */
@Composable
fun PixelButton(
    dark: Boolean, highlight: Boolean = false, modifier: Modifier = Modifier,
    onClick: () -> Unit, content: @Composable ColumnScope.() -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val ink = if (dark) Color(0xFFF1E3D3) else Color(0xFF3B2A20)
    val face = when { pressed || highlight -> Color(0xFFD9622B); dark -> Color(0xFF2B2420); else -> Color(0xFFFFF8E7) }
    val shadow = if (pressed) 0.dp else 4.dp
    Box(modifier) {
        Box(Modifier.matchParentSize().offset(4.dp, 4.dp).background(ink))
        Column(
            Modifier.matchParentSize().offset(4.dp - shadow, 4.dp - shadow).background(face).border(3.dp, ink)
                .clickable(interactionSource = src, indication = null, onClick = onClick),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center, content = content,
        )
    }
}

/**
 * 像素風功能輪盤：全螢幕半透明背景，按鈕以扇形排在寵物旁邊，一顆一顆彈出來。
 * @param cx, cy 寵物中心（dp）；fanLeft = 往左展開（寵物在右半邊時）
 */
/** 輪盤半徑 */
fun wheelRadius(n: Int): Dp = maxOf(118, 27 * (n - 1)).dp

/** 第 i 顆按鈕中心相對寵物中心的位置（dp），輪盤畫圖和「滑過去選」的判斷共用 */
fun wheelSlot(i: Int, n: Int, fanLeft: Boolean): Pair<Float, Float> {
    val rad = Math.toRadians(wheelAngle(i, n, fanLeft))
    val r = wheelRadius(n).value
    return Pair(r * cos(rad).toFloat(), -r * sin(rad).toFloat())
}

/** 第 i 顆按鈕的角度（度，0 = 正右、逆時針為正） */
private fun wheelAngle(i: Int, n: Int, fanLeft: Boolean): Double {
    val t = if (n == 1) 0.5 else i.toDouble() / (n - 1)
    return if (fanLeft) 100.0 + 160.0 * t else 80.0 - 160.0 * t
}

/** 環狀／扇形判斷：按鈕內外各留這麼寬（dp） */
const val WHEEL_BAND = 48f

/**
 * 手指在 (fx, fy)（dp，相對寵物中心）時指到哪一顆，沒有就 -1。
 * mode 0：只有按鈕本身；1：按鈕那一圈（內外各 [WHEEL_BAND]）；2：從那一圈往外整個扇形
 */
fun wheelHit(fx: Float, fy: Float, n: Int, fanLeft: Boolean, mode: Int = 1): Int {
    if (n <= 0) return -1
    if (mode == 0) {
        var best = -1; var bestD = 46f * 46f
        for (i in 0 until n) {
            val (x, y) = wheelSlot(i, n, fanLeft)
            val d = (fx - x) * (fx - x) + (fy - y) * (fy - y)
            if (d < bestD) { bestD = d; best = i }
        }
        return best
    }
    val r = hypot(fx, fy)
    val R = wheelRadius(n).value
    if (r < R - WHEEL_BAND) return -1                       // 太靠近寵物：取消
    if (mode == 1 && r > R + WHEEL_BAND) return -1          // 滑過頭：取消
    val a = Math.toDegrees(atan2(-fy.toDouble(), fx.toDouble()))
    val step = if (n == 1) 40.0 else 160.0 / (n - 1)
    var best = -1; var bestD = Double.MAX_VALUE
    for (i in 0 until n) {
        var d = abs(a - wheelAngle(i, n, fanLeft)) % 360.0
        if (d > 180.0) d = 360.0 - d
        if (d < bestD) { bestD = d; best = i }
    }
    // 頭尾兩顆外側只多留半格，不然整圈都會選到
    return if (bestD <= minOf(step / 2 + 4.0, 30.0)) best else -1
}


@Composable
fun Wheel(
    items: List<MenuItem>, cx: Dp, cy: Dp, onPick: (MenuItem) -> Unit, onClose: () -> Unit,
    dark: Boolean = false, fanLeft: Boolean = true, hover: Int = -1,
) {
    val n = items.size
    val anims = remember(n) { List(n) { Animatable(0f) } }
    LaunchedEffect(n) {
        anims.forEach { a ->
            launch { a.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)) }
            delay(35)   // 一顆一顆彈出來
        }
    }
    val ink = if (dark) Color(0xFFF1E3D3) else Color(0xFF3B2A20)
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = if (dark) 0.5f else 0.35f)).clickable(onClick = onClose)) {
        val bw = 62.dp; val bh = 52.dp
        items.forEachIndexed { i, item ->
            // 從上到下平均分布在半圓上；手指滑到的那顆放大、變橘色
            val (sx, sy) = wheelSlot(i, n, fanLeft)
            val k = anims[i].value
            val big = if (i == hover) 1.18f else 1f
            val x = cx + (sx * k).dp - bw / 2
            val y = cy + (sy * k).dp - bh / 2
            PixelButton(dark, highlight = i == hover, modifier = Modifier.offset(x, y).size(bw, bh).graphicsLayer { scaleX = k * big; scaleY = k * big; alpha = k.coerceIn(0f, 1f) },
                onClick = { onPick(item) }) {
                PixelIcon(item.id, dark)
                Text(item.label, fontSize = 10.sp, fontWeight = FontWeight.Black, color = ink, fontFamily = FontFamily.Monospace, maxLines = 1)
            }
        }
    }
}

@Composable private fun PixelIcon(id: String, dark: Boolean) = PixelIcons.Icon(id, 26.dp, dark)

