package tw.deskpet

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.DashPathEffect
import android.view.View
import android.text.TextUtils
import kotlin.math.sin
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner

/** 讓 Compose 可以放進 WindowManager 的懸浮視窗（服務裡沒有 Activity 提供生命週期） */
class OverlayOwner : SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    init {
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() { registry.currentState = Lifecycle.State.DESTROYED }

    fun composeView(ctx: Context, content: @Composable () -> Unit) = ComposeView(ctx).also {
        it.setViewTreeLifecycleOwner(this)
        it.setViewTreeSavedStateRegistryOwner(this)
        it.setContent(content)
    }
}

/** 拖曳時出現的選單區：視窗寬 1.5r、高 2r，圓的外側 ¼ 被螢幕邊緣切掉、露出 ¾ */
@SuppressLint("ViewConstructor")
class ZoneView(ctx: Context, private val density: Float, private val right: Boolean) : View(ctx) {
    var hot = false
        set(v) { if (field != v) { field = v; invalidate() } }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.WHITE; strokeWidth = 2.5f * density
        pathEffect = DashPathEffect(floatArrayOf(8 * density, 5 * density), 0f)
    }

    override fun onDraw(c: Canvas) {
        val r = height / 2f
        val ccx = if (right) r else width - r
        val rr = r * (if (hot) 1f else 0.9f) - ring.strokeWidth
        fill.color = if (hot) 0xC0D9622B.toInt() else 0x80D9622B.toInt()
        c.drawCircle(ccx, r, rr, fill)
        c.drawCircle(ccx, r, rr, ring)
    }
}

/**
 * 寵物收起來時露在螢幕側邊的「輪盤把手」：一個圓只露出約 1/3，裡面有 🧰。
 * 視窗就是露出來的那一塊；圓心在螢幕外面。
 */
@SuppressLint("ViewConstructor")
class HandleView(ctx: Context, private val density: Float) : View(ctx) {
    var right = true
        set(v) { if (field != v) { field = v; invalidate() } }
    var hot = false
        set(v) { if (field != v) { field = v; invalidate() } }
    private val paint = Paint()

    /**
     * 像素風、不填色：階梯狀的半圓外框（深咖啡一圈＋內側米白一圈，淺色深色桌布都看得到），
     * 中間透明，只有深咖啡的 2×2 小格子；按住時裡面淡淡亮橘色。
     */
    override fun onDraw(c: Canvas) {
        val r = height / 2f
        val rows = 14
        val cell = height / rows.toFloat()
        val cols = kotlin.math.ceil(width / cell).toInt()
        val ccx = if (right) r else width - r          // 圓心在螢幕外面那一側
        fun geom(x: Int, y: Int): Boolean {
            val cx = if (right) x * cell + cell / 2 else width - (x * cell + cell / 2)
            val dx = cx - ccx; val dy = y * cell + cell / 2 - r
            return dx * dx + dy * dy <= r * r
        }
        // x 從螢幕裡面往邊上數；超出視窗那一側（螢幕邊）也算圓的一部分，才不會在邊上多畫一條框
        fun inside(x: Int, y: Int): Boolean = when {
            y < 0 || y >= rows || x < 0 -> false
            else -> geom(x, y) || (x >= cols && geom(cols - 1, y))
        }
        fun edge(x: Int, y: Int) = inside(x, y) && (!inside(x - 1, y) || !inside(x + 1, y) || !inside(x, y - 1) || !inside(x, y + 1))
        for (y in 0 until rows) for (x in 0 until cols) {
            if (!inside(x, y)) continue
            val col = when {
                edge(x, y) -> 0xFF3B2A20.toInt()
                edge(x - 1, y) || edge(x + 1, y) || edge(x, y - 1) || edge(x, y + 1) -> 0xE6FFF8E7.toInt()
                hot -> 0x66D9622B
                else -> 0
            }
            if (col == 0) continue
            paint.color = col
            val left = if (right) x * cell else width - (x + 1) * cell
            c.drawRect(left, y * cell, left + cell, (y + 1) * cell, paint)
        }
        // 2×2 小格子（工具輪盤的樣子）
        paint.color = 0xFF3B2A20.toInt()
        val s = cell * 1.2f; val gap = cell * 0.5f
        val ix = width * (if (right) 0.6f else 0.4f)
        for (i in 0..1) for (j in 0..1) {
            val x = ix - s - gap / 2 + i * (s + gap); val y = r - s - gap / 2 + j * (s + gap)
            c.drawRect(x, y, x + s, y + s, paint)
        }
    }
}

/**
 * 掛在螢幕上緣的鞦韆：兩條繩子從頂端垂下來接一塊木板。
 * 視窗寬度留了擺動的空間；ropeLen 是頂端到木板的長度，seatW 是木板寬（剛好放得下角色）。
 * 坐著休息時，木板下面用小繩子掛今天的提醒卡（最多 3 張），跟著一起擺。
 */
@SuppressLint("ViewConstructor")
class SwingView(ctx: Context, private val density: Float, var ropeLen: Float, var seatW: Float) : View(ctx) {
    var hot = false
        set(v) { if (field != v) { field = v; invalidate() } }
    /** 擺動角度（度） */
    var angle = 0f
        set(v) { if (field != v) { field = v; invalidate() } }
    /** 吊點在視窗裡的 x（視窗靠到螢幕邊時不在正中間） */
    var pivot = Float.NaN
        set(v) { if (field != v) { field = v; invalidate() } }
    /** 側邊棍子：1 從右邊伸出來、-1 從左邊、0 從上面吊 */
    var pole = 0
        set(v) { if (field != v) { field = v; invalidate() } }
    var cards: List<SwingCard> = emptyList()
        set(v) { if (field != v) { field = v; invalidate() } }
    var nowMin = 0
    /** 秒數：快到時間的卡片晃動用 */
    var t = 0f
    private val rope = Paint().apply { color = 0xFF8D6E63.toInt() }
    private val seat = Paint().apply { color = 0xFFA1887F.toInt() }
    private val seatDark = Paint().apply { color = 0xFF6D4C41.toInt() }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hook = Paint().apply { color = 0xFF5D4037.toInt() }
    private val poleLight = Paint().apply { color = 0xFF8A6A52.toInt() }
    private val bracket = Paint().apply { color = 0xFF4A3428.toInt() }
    private val string = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9E8A7E.toInt(); strokeWidth = 1.2f * density }
    private val cardBg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cardEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.2f * density }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33000000 }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3A2E28.toInt(); textSize = 11.5f * density; typeface = android.graphics.Typeface.DEFAULT_BOLD }

    companion object {
        const val CARD_W = 128f
        const val CARD_H = 24f
        const val CARD_GAP = 12f
        /** 掛 n 張卡片要多高（dp） */
        fun cardsHeight(n: Int) = if (n == 0) 0f else n * (CARD_H + CARD_GAP) + 6f
    }

    fun anyAnimated() = cards.any { SwingCards.soon(it, nowMin) }

    override fun onDraw(c: Canvas) {
        val cx = if (pivot.isNaN()) width / 2f else pivot
        val rw = 2.2f * density
        if (pole == 0) c.drawRect(cx - seatW / 2 - rw * 1.5f, 0f, cx + seatW / 2 + rw * 1.5f, 3 * density, hook)
        else {
            // 從螢幕邊緣伸出來的木棍：牆上一塊固定板，棍子比鞦韆再長一點
            val d = density
            val tip = if (pole > 0) cx - seatW / 2 - 10 * d else cx + seatW / 2 + 10 * d
            val edge = if (pole > 0) width.toFloat() else 0f
            val l = minOf(tip, edge); val r = maxOf(tip, edge)
            c.drawRoundRect(l, 0f, r, 7 * d, 3 * d, 3 * d, hook)
            c.drawRect(l + 2 * d, 1.2f * d, r - 2 * d, 3 * d, poleLight)
            val bw = 6 * d
            if (pole > 0) c.drawRect(width - bw, 0f, width.toFloat(), 16 * d, bracket) else c.drawRect(0f, 0f, bw, 16 * d, bracket)
        }
        c.save()
        c.rotate(angle, cx, 0f)
        val sh = 6 * density
        if (hot) {
            glow.color = 0x66D9622B
            c.drawRoundRect(cx - seatW / 2 - 8 * density, ropeLen - seatW * 0.75f, cx + seatW / 2 + 8 * density, ropeLen + sh + 8 * density, 12 * density, 12 * density, glow)
        }
        val l = cx - seatW / 2 + rw; val r = cx + seatW / 2 - rw
        c.drawRect(l - rw / 2, 0f, l + rw / 2, ropeLen, rope)
        c.drawRect(r - rw / 2, 0f, r + rw / 2, ropeLen, rope)
        c.drawRect(cx - seatW / 2, ropeLen, cx + seatW / 2, ropeLen + sh * 0.65f, seat)
        c.drawRect(cx - seatW / 2, ropeLen + sh * 0.65f, cx + seatW / 2, ropeLen + sh, seatDark)
        drawCards(c, cx, ropeLen + sh)
        c.restore()
    }

    private fun drawCards(c: Canvas, cx: Float, seatBottom: Float) {
        if (cards.isEmpty()) return
        val d = density
        val cw = CARD_W * d; val ch = CARD_H * d; val gap = CARD_GAP * d
        val depth = seatBottom + cards.size * (ch + gap)
        // 卡片太寬放不下時往螢幕內側（左邊）挪，繩子斜斜的接過去
        val room = depth * 0.13f + 6 * d
        val baseX = cx.coerceAtMost(width - cw / 2 - room).coerceAtLeast(cw / 2 + room)
        var fromL = cx - seatW * 0.28f; var fromR = cx + seatW * 0.28f
        var y = seatBottom
        cards.forEachIndexed { i, card ->
            val ccx = baseX + (if (i % 2 == 0) -1 else 1) * 5 * d
            val top = y + gap
            val soon = SwingCards.soon(card, nowMin)
            val wig = if (soon) sin(t * 9f) * 5f else 0f
            c.drawLine(fromL, y, ccx - cw * 0.3f, top, string)
            c.drawLine(fromR, y, ccx + cw * 0.3f, top, string)
            c.save()
            c.rotate(wig, ccx, top)
            val rect = android.graphics.RectF(ccx - cw / 2, top, ccx + cw / 2, top + ch)
            c.drawRoundRect(rect.left + 1.5f * d, rect.top + 2 * d, rect.right + 1.5f * d, rect.bottom + 2 * d, 5 * d, 5 * d, shadow)
            val (bg, edge) = when {
                soon -> 0xFFFFB74D.toInt() to 0xFFE07B1F.toInt()
                card.kind == SwingCard.CLASS -> 0xFFD6EAFF.toInt() to 0xFF3F7FD8.toInt()
                card.kind == SwingCard.HOMEWORK -> 0xFFDDF3DC.toInt() to 0xFF4C9A4A.toInt()
                else -> 0xFFFFF59D.toInt() to 0xFFD4B93C.toInt()
            }
            cardBg.color = bg; cardEdge.color = edge
            c.drawRoundRect(rect, 5 * d, 5 * d, cardBg)
            c.drawRoundRect(rect, 5 * d, 5 * d, cardEdge)
            val icon = when (card.kind) { SwingCard.CLASS -> "📘 "; SwingCard.HOMEWORK -> "📚 "; else -> "⏰ " }
            val label = TextUtils.ellipsize(icon + card.text, android.text.TextPaint(text), cw - 12 * d, TextUtils.TruncateAt.END).toString()
            c.drawText(label, rect.left + 6 * d, rect.centerY() + text.textSize * 0.36f, text)
            c.restore()
            fromL = ccx - cw * 0.3f; fromR = ccx + cw * 0.3f
            y = top + ch
        }
    }
}

/** 鞦韆放在哪：吊點 x、吊點的 y（從上面吊就是 0）、繩長、木板寬、棍子方向（0 從上面吊、1 右、-1 左） */
data class SwingGeo(val cx: Float, val top: Float, val ropeLen: Float, val seatW: Float, val pole: Int)

object SwingPlace {
    /** 依設定算出鞦韆的位置（不依賴 Android，方便測試） */
    fun of(cfg: PetConfig, sw: Float, sh: Float, petW: Float, petH: Float, density: Float): SwingGeo {
        val seatW = petW * 0.95f
        val ropeLen = petH + 28 * density
        val margin = seatW / 2 + 22 * density
        if (!cfg.swingPole) {
            val cx = margin + (sw - 2 * margin).coerceAtLeast(0f) * (cfg.swingX.coerceIn(0, 100) / 100f)
            return SwingGeo(cx, 0f, ropeLen, seatW, 0)
        }
        val poleLen = seatW + 46 * density
        val cx = if (cfg.swingRight) sw - poleLen + seatW / 2 + 10 * density else poleLen - seatW / 2 - 10 * density
        val top = (sh * cfg.swingY.coerceIn(0, 90) / 100f).coerceIn(0f, (sh - ropeLen - 60 * density).coerceAtLeast(0f))
        return SwingGeo(cx, top, ropeLen, seatW, if (cfg.swingRight) 1 else -1)
    }
}

/**
 * 手電筒開著時浮在寵物（或把手）旁邊的像素風「關燈」按鈕：和輪盤按鈕同一套樣子，
 * 小手電筒的光一閃一閃（4 格動畫），按下去會陷進去。
 */
@SuppressLint("ViewConstructor")
class TorchOffView(ctx: Context, private val density: Float) : View(ctx) {
    var dark = false
        set(v) { if (field != v) { field = v; invalidate() } }
    var down = false
        set(v) { if (field != v) { field = v; invalidate() } }
    val wPx get() = (92 * density).toInt()
    val hPx get() = (50 * density).toInt()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 15 * density; typeface = android.graphics.Typeface.DEFAULT_BOLD
    }

    override fun onDraw(c: Canvas) {
        val d = density
        val sh = 4 * d; val off = if (down) sh else 0f
        val w = width - sh; val h = height - sh
        val ink = if (dark) 0xFFF1E3D3.toInt() else 0xFF3B2A20.toInt()
        val face = when { down -> 0xFFD9622B.toInt(); dark -> 0xFF2B2420.toInt(); else -> 0xFFFFF8E7.toInt() }
        if (!down) { paint.color = ink; c.drawRect(sh, sh, sh + w, sh + h, paint) }
        paint.color = ink; c.drawRect(off, off, off + w, off + h, paint)
        val b = 3 * d
        paint.color = face; c.drawRect(off + b, off + b, off + w - b, off + h - b, paint)
        // 小手電筒，光每 150ms 換一格
        val frame = ((android.os.SystemClock.uptimeMillis() / 150) % 4).toInt()
        val reach = when (frame) { 0 -> 1; 1 -> 2; 2 -> 3; else -> 2 }
        val cell = 3 * d
        val ix = off + 8 * d; val iy = off + (h - cell * ICON.size) / 2
        ICON.forEachIndexed { r, row ->
            row.forEachIndexed { k, ch ->
                val col = when (ch) {
                    'K' -> ink
                    'L' -> 0xFFFFE082.toInt()
                    'O' -> 0xFFD9622B.toInt()
                    'W' -> 0xFFFFF8E7.toInt()
                    'Y' -> if (3 - r <= reach) 0xFFF5B400.toInt() else 0
                    else -> 0
                }
                if (col != 0) { paint.color = col; c.drawRect(ix + k * cell, iy + r * cell, ix + (k + 1) * cell, iy + (r + 1) * cell, paint) }
            }
        }
        text.color = if (down) Color.WHITE else ink
        val tx = ix + cell * ICON[0].length + 6 * d
        c.drawText("關燈", tx, off + h / 2 - (text.ascent() + text.descent()) / 2, text)
        if (isAttachedToWindow) postInvalidateDelayed(150)
    }

    companion object {
        /** 11×12 像素：上面三排是光（越上面越遠），下面是手電筒 */
        val ICON = listOf(
            "Y....Y....Y",
            ".Y...Y...Y.",
            "..Y..Y..Y..",
            "...........",
            "..KKKKKKK..",
            "..KLLLLLK..",
            "...KKKKK...",
            "...KOOOK...",
            "...KOWOK...",
            "...KOOOK...",
            "...KOOOK...",
            "...KKKKK...",
        )
    }
}
