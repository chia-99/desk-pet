package tw.deskpet

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.DashPathEffect
import android.view.View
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
 * 掛在螢幕上緣的鞦韆：兩條繩子從頂端垂下來接一塊木板。
 * 視窗寬度留了擺動的空間；ropeLen 是頂端到木板的長度，seatW 是木板寬（剛好放得下角色）
 */
@SuppressLint("ViewConstructor")
class SwingView(ctx: Context, private val density: Float, var ropeLen: Float, var seatW: Float) : View(ctx) {
    var hot = false
        set(v) { if (field != v) { field = v; invalidate() } }
    /** 擺動角度（度） */
    var angle = 0f
        set(v) { if (field != v) { field = v; invalidate() } }
    private val rope = Paint().apply { color = 0xFF8D6E63.toInt() }
    private val seat = Paint().apply { color = 0xFFA1887F.toInt() }
    private val seatDark = Paint().apply { color = 0xFF6D4C41.toInt() }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val hook = Paint().apply { color = 0xFF5D4037.toInt() }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val rw = 2.2f * density
        c.drawRect(cx - seatW / 2 - rw * 1.5f, 0f, cx + seatW / 2 + rw * 1.5f, 3 * density, hook)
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
        c.restore()
    }
}
