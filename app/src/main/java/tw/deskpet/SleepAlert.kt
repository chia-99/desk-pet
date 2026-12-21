package tw.deskpet

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 睡眠提醒的放大畫面：背景變暗，寵物（另一個視窗，疊在上面）上方是泡泡、下方三個按鈕。
 * @param petTop / petBottom 放大後寵物的上下緣（dp）
 */
@Composable
fun SleepAlert(
    text: String, petTop: Dp, petBottom: Dp, snoozeMin: Int, dark: Boolean,
    onSleep: () -> Unit, onSnooze: () -> Unit, onSkip: () -> Unit,
    moon: Boolean = false,
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val a by animateFloatAsState(if (shown) 1f else 0f, tween(450), label = "fade")
    val bubbleBg = if (dark) Color(0xFF2B2622) else Color.White
    val bubbleFg = if (dark) Color(0xFFEDE6E1) else Color.Black
    var bubbleH by remember { mutableIntStateOf(0) }
    val bubbleHdp = with(LocalDensity.current) { bubbleH.toDp() }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.38f * a)).clickable(enabled = false) {}) {
        // 泡泡：寵物頭上
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 36.dp)
                .offset(y = (petTop - bubbleHdp - 6.dp).coerceAtLeast(8.dp))
                .onSizeChanged { bubbleH = it.height }.alpha(a),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text, color = bubbleFg, fontSize = 17.sp, textAlign = TextAlign.Center, lineHeight = 24.sp,
                modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(bubbleBg)
                    .border(1.5.dp, Color(0xFF999999), RoundedCornerShape(14.dp)).padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
        // 寵物收起來時：寵物的位置換成一個大月亮
        if (moon) Text(
            "🌙", fontSize = 72.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().offset(y = (petTop + petBottom) / 2 - 50.dp).alpha(a),
        )
        // 三個按鈕：寵物腳下
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 40.dp).offset(y = petBottom + 10.dp).alpha(a),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AlertButton("😴 去睡了", true, onSleep)
            AlertButton("⏰ 再 $snoozeMin 分鐘", false, onSnooze)
            AlertButton("今天不再提醒", false, onSkip)
        }
    }
}

@Composable
private fun AlertButton(label: String, main: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
            .background(if (main) Color.White else Color.White.copy(alpha = 0.78f))
            .clickable(onClick = onClick).padding(vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label, fontSize = 16.sp,
            fontWeight = if (main) FontWeight.Bold else FontWeight.Normal,
            color = if (main) Color(0xFFC25A1C) else Color(0xFF555555),
        )
    }
}
