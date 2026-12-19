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
import kotlin.math.cos
import kotlin.math.sin

/** 輪盤用的 12×12 像素圖示 */
object PixelIcons {
    private val pal = mapOf(
        'K' to Color(0xFF3B2A20), 'W' to Color(0xFFFFFFFF), 'R' to Color(0xFFE53935), 'Y' to Color(0xFFFFD54F),
        'y' to Color(0xFFE0B83C), 'G' to Color(0xFFB0BEC5), 'E' to Color(0xFF7CB342), 'O' to Color(0xFFFF8A50),
        'B' to Color(0xFF4FC3F7), 'b' to Color(0xFFB3E5FC), 'S' to Color(0xFFF4A261), 'P' to Color(0xFFBA68C8),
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

/** 輪盤從中心往上下、往側邊各會伸出多遠（含按鈕大小與彈出時的餘裕），用來決定放得下的位置 */
fun wheelReachV(n: Int): Dp = wheelRadius(n) + 26.dp + 14.dp
fun wheelReachH(n: Int): Dp = wheelRadius(n) + 31.dp + 10.dp

@Composable
fun Wheel(items: List<MenuItem>, cx: Dp, cy: Dp, onPick: (MenuItem) -> Unit, onClose: () -> Unit, dark: Boolean = false, fanLeft: Boolean = true) {
    val n = items.size
    val radius = wheelRadius(n)
    val anims = remember(n) { List(n + 1) { Animatable(0f) } }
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
            // 從上到下平均分布在半圓上
            val t = if (n == 1) 0.5 else i.toDouble() / (n - 1)
            val deg = if (fanLeft) 100.0 + 160.0 * t else 80.0 - 160.0 * t
            val rad = Math.toRadians(deg)
            val k = anims[i].value
            val x = cx + radius * k * cos(rad).toFloat() - bw / 2
            val y = cy - radius * k * sin(rad).toFloat() - bh / 2
            PixelButton(dark, modifier = Modifier.offset(x, y).size(bw, bh).graphicsLayer { scaleX = k; scaleY = k; alpha = k.coerceIn(0f, 1f) },
                onClick = { onPick(item) }) {
                PixelIcon(item.id, dark)
                Text(item.label, fontSize = 10.sp, fontWeight = FontWeight.Black, color = ink, fontFamily = FontFamily.Monospace, maxLines = 1)
            }
        }
        val k = anims[n].value
        val dx = if (fanLeft) -radius * 0.45f else radius * 0.45f
        PixelButton(dark, modifier = Modifier.offset(cx + dx * k - 18.dp, cy - 18.dp).size(36.dp).graphicsLayer { alpha = k.coerceIn(0f, 1f) }, onClick = onClose) {
            PixelIcons.Icon("close", 18.dp, dark)
        }
    }
}

@Composable private fun PixelIcon(id: String, dark: Boolean) = PixelIcons.Icon(id, 26.dp, dark)

