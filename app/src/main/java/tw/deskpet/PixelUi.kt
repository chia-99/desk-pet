package tw.deskpet

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 像素風元件：和功能輪盤同一套——米白底、深咖啡粗框、右下方塊陰影、按下去陷進去、選中變橘色。
 * 整個 App（設定頁、首頁、說明書、引導、面板）都用這些，取代 Material 的圓角元件。
 */
object Px {
    val Ink = Color(0xFF3B2A20)
    val InkDark = Color(0xFFF1E3D3)
    val Face = Color(0xFFFFF8E7)
    val FaceDark = Color(0xFF2B2420)
    val Page = Color(0xFFF3E9D6)
    val PageDark = Color(0xFF1E1915)
    val Muted = Color(0xFF7A6555)
    val MutedDark = Color(0xFFB8A694)
    val OrangeDown = Color(0xFFB04A1C)
    val Off = Color(0xFFD8C9B0)
    val OffDark = Color(0xFF4A3F38)
    private val Square = androidx.compose.foundation.shape.RoundedCornerShape(0.dp)
    val Shapes = Shapes(extraSmall = Square, small = Square, medium = Square, large = Square, extraLarge = Square)
}

private val isDark @Composable get() = MaterialTheme.colorScheme.surface.luminance() < 0.5f
val pxInk @Composable get() = if (isDark) Px.InkDark else Px.Ink
val pxFace @Composable get() = if (isDark) Px.FaceDark else Px.Face
private val pxOff @Composable get() = if (isDark) Px.OffDark else Px.Off

/** 頁面底：米色加小點點 */
fun Modifier.pxDots(dark: Boolean): Modifier = background(if (dark) Px.PageDark else Px.Page).drawBehind {
    val step = 14.dp.toPx(); val r = 1.2.dp.toPx()
    val c = if (dark) Color(0x22F1E3D3) else Color(0x223B2A20)
    var y = step / 2; var row = 0
    while (y < size.height) {
        var x = if (row % 2 == 0) step / 2 else step
        while (x < size.width) { drawRect(c, Offset(x - r, y - r), Size(r * 2, r * 2)); x += step }
        y += step; row++
    }
}

/** 方塊外框＋右下陰影；pressed 時整塊陷到陰影的位置 */
@Composable
fun PxFrame(
    modifier: Modifier = Modifier, face: Color = pxFace, ink: Color = pxInk, pressed: Boolean = false,
    shadow: Dp = 4.dp, border: Dp = 3.dp, inner: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopStart, content: @Composable BoxScope.() -> Unit,
) {
    val s = if (pressed) 0.dp else shadow
    Box(modifier.padding(end = shadow, bottom = shadow), propagateMinConstraints = true) {
        Box(Modifier.matchParentSize().offset(shadow, shadow).background(ink))
        Box(
            Modifier.offset(shadow - s, shadow - s).background(face).border(border, ink).then(inner),
            contentAlignment = contentAlignment, content = content,
        )
    }
}

/** 卡片 */
@Composable
fun PxCard(modifier: Modifier = Modifier, color: Color? = null, accent: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val ink = pxInk
    // 預設字色跟著深淺色走（不然深色模式的字會是黑的）
    PxFrame(modifier, face = color ?: pxFace, ink = if (accent) Orange else ink) {
        CompositionLocalProvider(LocalContentColor provides ink) { Column(content = content) }
    }
}

/** 按鈕：primary 橘底白字；否則米白底。按下去陷進去 */
@Composable
fun PxButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, primary: Boolean = true,
    danger: Boolean = false, gray: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val down = pressed && enabled
    val face = when {
        !enabled -> pxOff
        gray -> if (down) Color(0xFF5E5E5E) else Color(0xFF8A8079)
        primary -> if (down) Px.OrangeDown else Orange
        down -> Orange
        else -> pxFace
    }
    val text = when {
        !enabled -> pxInk.copy(alpha = 0.45f)
        primary || gray || down -> Color.White
        danger -> Color(0xFFC62828)
        else -> pxInk
    }
    PxFrame(
        modifier.defaultMinSize(minHeight = 40.dp), face, pressed = down,
        inner = Modifier.clickable(src, null, enabled = enabled, onClick = onClick).padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides text, LocalTextStyle provides LocalTextStyle.current.copy(fontWeight = FontWeight.Bold)) {
            Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically, content = content)
        }
    }
}

@Composable
fun PxOutlinedButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) = PxButton(onClick, modifier, enabled, primary = false, danger = danger, contentPadding = contentPadding, content = content)

/** 小一號的按鈕（原本的文字按鈕）：細框、小陰影 */
@Composable
fun PxTextButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
    content: @Composable RowScope.() -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val down = pressed && enabled
    PxFrame(
        modifier.alpha(if (enabled) 1f else 0.4f), if (down) Orange else pxFace, pressed = down, shadow = 2.dp, border = 2.dp,
        inner = Modifier.clickable(src, null, enabled = enabled, onClick = onClick).padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (down) Color.White else pxInk,
            LocalTextStyle provides LocalTextStyle.current.copy(fontWeight = FontWeight.Bold)) {
            Row(verticalAlignment = Alignment.CenterVertically, content = content)
        }
    }
}

/** 開關：方框裡一顆方塊滑來滑去，開＝橘色 */
@Composable
fun PxToggle(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    val x by animateDpAsState(if (checked) 20.dp else 0.dp, label = "knob")
    val ink = pxInk
    Box(
        modifier.size(44.dp, 26.dp).background(if (checked) Orange else pxOff).border(3.dp, ink)
            .clickable(enabled = onCheckedChange != null) { onCheckedChange?.invoke(!checked) }.padding(3.dp),
    ) {
        Box(Modifier.offset(x = x).size(18.dp, 20.dp).background(pxFace).border(2.dp, ink))
    }
}

/** 勾選框 */
@Composable
fun PxCheck(checked: Boolean, onCheckedChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) {
    Box(modifier.clickable(enabled = onCheckedChange != null) { onCheckedChange?.invoke(!checked) }, contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(22.dp).background(if (checked) Orange else pxFace).border(3.dp, pxInk),
            contentAlignment = Alignment.Center,
        ) { if (checked) Text("✓", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 14.sp) }
    }
}

/** 標籤（篩選、單選） */
@Composable
fun PxChip(selected: Boolean, onClick: () -> Unit, label: @Composable () -> Unit, modifier: Modifier = Modifier) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    PxFrame(
        modifier, if (selected || pressed) Orange else pxFace, pressed = pressed || selected, shadow = 2.dp, border = 2.dp,
        inner = Modifier.clickable(src, null, onClick = onClick).padding(horizontal = 10.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides if (selected || pressed) Color.White else pxInk,
            LocalTextStyle provides LocalTextStyle.current.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)) { label() }
    }
}

/** 一排單選格（取代分段按鈕） */
@Composable
fun <T> PxSegments(options: List<Pair<T, String>>, selected: (T) -> Boolean, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    val ink = pxInk
    PxFrame(modifier, shadow = 4.dp) {
        Row(Modifier.height(IntrinsicSize.Min)) {
            options.forEachIndexed { i, (v, name) ->
                if (i > 0) Box(Modifier.width(3.dp).fillMaxHeight().background(ink))
                val on = selected(v)
                Box(
                    Modifier.weight(1f).background(if (on) Orange else Color.Transparent).clickable { onSelect(v) }.padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(name, maxLines = 1, color = if (on) Color.White else ink, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, fontSize = 14.sp) }
            }
        }
    }
}

/**
 * 滑桿：格數少（≤ 13 格）就是一格一格的方塊，否則是一條方塊進度條加方形滑塊。
 * 點或拖都可以。
 */
@Composable
fun PxSlider(
    value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f, steps: Int = 0,
) {
    val ink = pxInk; val off = pxOff; val face = pxFace
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val slots = if (steps in 1..11) steps + 2 else 0
    val frac = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val latest by rememberUpdatedState(onValueChange)
    fun at(x: Float, w: Float) {
        var f = (x / w).coerceIn(0f, 1f)
        if (slots > 0) f = (f * slots).toInt().coerceAtMost(slots - 1) / (slots - 1).toFloat()
        latest(valueRange.start + f * span)
    }
    Canvas(
        modifier.fillMaxWidth().height(30.dp)
            .pointerInput(slots, valueRange) { detectTapGestures { at(it.x, size.width.toFloat()) } }
            .pointerInput(slots, valueRange) { detectHorizontalDragGestures { ch, _ -> ch.consume(); at(ch.position.x, size.width.toFloat()) } },
    ) {
        val b = 3.dp.toPx(); val h = 22.dp.toPx(); val top = (size.height - h) / 2
        if (slots > 0) {
            val gap = 4.dp.toPx(); val w = (size.width - gap * (slots - 1)) / slots
            val lit = Math.round(frac * (slots - 1))
            for (i in 0 until slots) {
                val x = i * (w + gap)
                drawRect(ink, Offset(x, top), Size(w, h))
                drawRect(if (i <= lit) Orange else off, Offset(x + b, top + b), Size(w - 2 * b, h - 2 * b))
            }
        } else {
            val th = 12.dp.toPx(); val ty = (size.height - th) / 2; val kw = 14.dp.toPx()
            val usable = size.width - kw; val kx = usable * frac
            drawRect(ink, Offset(0f, ty), Size(size.width, th))
            drawRect(off, Offset(b, ty + b), Size(size.width - 2 * b, th - 2 * b))
            drawRect(Orange, Offset(b, ty + b), Size((kx + kw / 2 - b).coerceAtLeast(0f), th - 2 * b))
            drawRect(ink, Offset(kx, top - 2.dp.toPx()), Size(kw, h + 4.dp.toPx()))
            drawRect(face, Offset(kx + b, top - 2.dp.toPx() + b), Size(kw - 2 * b, h + 4.dp.toPx() - 2 * b))
        }
    }
}

/** 進度條：方框裡填顏色 */
@Composable
fun PxProgress(progress: () -> Float, modifier: Modifier = Modifier, color: Color = Orange) {
    val p = progress().coerceIn(0f, 1f)
    Box(modifier.fillMaxWidth().height(14.dp).background(pxOff).border(2.dp, pxInk).padding(2.dp)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(p).background(color))
    }
}

/** 輸入框：方角、深咖啡粗框 */
@Composable
fun PxField(
    value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier,
    label: (@Composable () -> Unit)? = null, placeholder: (@Composable () -> Unit)? = null,
    singleLine: Boolean = false, minLines: Int = 1, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    shape: Shape = RectangleShape, keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
) {
    val ink = pxInk
    OutlinedTextField(
        value, onValueChange, modifier, label = label, placeholder = placeholder, singleLine = singleLine,
        minLines = minLines, maxLines = maxLines, shape = RectangleShape, keyboardOptions = keyboardOptions,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Orange, unfocusedBorderColor = ink, focusedLabelColor = Orange,
            focusedContainerColor = pxFace, unfocusedContainerColor = pxFace, cursorColor = Orange,
        ),
    )
}

/** 小徽章（「目前版本」之類） */
@Composable
fun PxTag(text: String, modifier: Modifier = Modifier, color: Color = Orange) =
    Text(text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
        modifier = modifier.background(color).border(2.dp, pxInk).padding(horizontal = 6.dp, vertical = 1.dp))


/** 上方標題列：米白底，下緣一條粗線 */
@Composable
fun Modifier.pxBar(): Modifier {
    val ink = pxInk
    return drawBehind { val b = 3.dp.toPx(); drawRect(ink, Offset(0f, size.height - b), Size(size.width, b)) }
}

/** 右下方塊陰影（畫在元件外面，不佔位置） */
fun Modifier.pxShadow(ink: Color, d: Dp = 4.dp): Modifier = drawBehind { drawRect(ink, Offset(d.toPx(), d.toPx()), size) }
