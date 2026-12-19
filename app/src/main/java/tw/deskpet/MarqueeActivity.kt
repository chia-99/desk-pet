package tw.deskpet

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay

/** 跑馬燈的樣式 */
data class MarqueeStyle(
    val text: String,
    val color: Int,
    val bg: Int,
    val speed: Int,      // 0 慢、1 中、2 快、3 不動
    val fx: String,      // glow / blink / rainbow / none
) {
    companion object {
        fun of(cfg: PetConfig) = MarqueeStyle(cfg.mqText, cfg.mqColor, cfg.mqBg, cfg.mqSpeed, cfg.mqFx)
        val TEXT_COLORS = listOf(0xFFFFE100, 0xFFFFFFFF, 0xFFFF4D6D, 0xFF4DD2FF, 0xFF7DFF6B).map { it.toInt() }
        val BG_COLORS = listOf(0xFF000000, 0xFF1B2A6B, 0xFFFFFFFF).map { it.toInt() }
    }
}

/** 全螢幕橫向跑馬燈：螢幕保持亮著、亮度最高，點一下叫出控制列 */
class MarqueeActivity : ComponentActivity() {
    companion object {
        /** 播放中時寵物先躲起來，不要擋到字 */
        @Volatile var showing = false
            private set

        fun start(ctx: Context) = ctx.startActivity(
            Intent(ctx, MarqueeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.attributes = window.attributes.apply { screenBrightness = 1f }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val style = MarqueeStyle.of(PetConfig.load(PetConfig.prefs(this)))
        setContent { MarqueeScreen(style, onExit = { finish() }) }
    }

    override fun onResume() { super.onResume(); showing = true }
    override fun onPause() { showing = false; super.onPause() }
}

/** 每秒移動幾個「字高」 */
private val SPEEDS = listOf(0.9f, 1.8f, 3.2f, 0f)

private fun rainbow(phase: Float, width: Float): Brush {
    val cols = (0..6).map { Color.hsv(((it * 60f + phase * 360f) % 360f + 360f) % 360f, 0.85f, 1f) }
    return Brush.linearGradient(cols, Offset(0f, 0f), Offset(width.coerceAtLeast(1f), 0f))
}

@Composable
fun MarqueeScreen(style: MarqueeStyle, onExit: () -> Unit, startPaused: Boolean = false, fixedTime: Float? = null) {
    val measurer = rememberTextMeasurer()
    var size by remember { mutableStateOf(IntSize.Zero) }
    var paused by remember { mutableStateOf(startPaused) }
    var controls by remember { mutableStateOf(false) }
    var offset by remember { mutableFloatStateOf(0f) }    // 已經捲過的 px
    var time by remember { mutableFloatStateOf(fixedTime ?: 0f) }
    val text = style.text.ifBlank { " " }

    LaunchedEffect(fixedTime) {
        if (fixedTime != null) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = (now - last) / 1e9f; last = now
            time += dt
            if (!paused) offset += dt * SPEEDS[style.speed.coerceIn(0, 3)] * size.height * 0.6f
        }
    }
    LaunchedEffect(controls) { if (controls) { delay(3000); controls = false } }

    val fg = Color(style.color)
    Box(
        Modifier.fillMaxSize().background(Color(style.bg)).onSizeChanged { size = it }.clipToBounds()
            .clickable(remember { MutableInteractionSource() }, indication = null) { controls = !controls }
            .drawBehind { drawMarquee(measurer, text, style, fg, offset, time) },
    ) {
        if (controls) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(24.dp)
                    .background(Color(0xCC000000), RoundedCornerShape(28.dp)).padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CtrlBtn(if (paused) "▶ 播放" else "⏸ 暫停") { paused = !paused; controls = true }
                CtrlBtn("✕ 返回", onExit)
            }
        }
    }
}

@Composable
private fun CtrlBtn(label: String, onClick: () -> Unit) =
    Text(label, color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp))

private fun DrawScope.drawMarquee(
    measurer: androidx.compose.ui.text.TextMeasurer, text: String, style: MarqueeStyle, fg: Color, offset: Float, time: Float,
) {
    if (size.height <= 0f) return
    val still = style.speed >= 3
    var fontPx = size.height * 0.6f
    fun ts(px: Float, brush: Brush? = null): TextStyle {
        val base = TextStyle(
            fontSize = (px / density / fontScale).sp, fontWeight = FontWeight.Black, color = fg,
            shadow = if (style.fx == "glow") Shadow(fg.copy(alpha = 0.85f), Offset.Zero, px * 0.12f) else null,
        )
        return if (brush != null) base.merge(TextStyle(brush = brush)) else base
    }
    var layout = measurer.measure(text, ts(fontPx), softWrap = false, maxLines = 1)
    if (still && layout.size.width > size.width * 0.92f) {   // 不動：縮到放得下
        fontPx *= size.width * 0.92f / layout.size.width
        layout = measurer.measure(text, ts(fontPx), softWrap = false, maxLines = 1)
    }
    val w = layout.size.width.toFloat()
    val y = (size.height - layout.size.height) / 2f
    val x = if (still) (size.width - w) / 2f else {
        // 一開始字就從畫面右邊一點點的地方出現，不用等它跑進來
        val loop = size.width + w
        size.width - ((offset + size.width * 0.15f) % loop)
    }
    val alpha = if (style.fx == "blink" && (time % 0.8f) > 0.5f) 0.15f else 1f
    if (style.fx == "rainbow") layout = measurer.measure(text, ts(fontPx, rainbow(time * 0.4f, w)), softWrap = false, maxLines = 1)
    drawText(layout, topLeft = Offset(x, y), alpha = alpha)
}
