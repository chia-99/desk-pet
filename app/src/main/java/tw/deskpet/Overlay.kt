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

/** 拖曳時出現的選單區：圓心在 (r, r)，視窗寬 1.5r，所以右邊 ¼ 被切掉、露出 ¾ */
@SuppressLint("ViewConstructor")
class ZoneView(ctx: Context, private val density: Float) : View(ctx) {
    var hot = false
        set(v) { if (field != v) { field = v; invalidate() } }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.WHITE; strokeWidth = 2.5f * density
        pathEffect = DashPathEffect(floatArrayOf(8 * density, 5 * density), 0f)
    }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; textSize = 12 * density; textAlign = Paint.Align.CENTER; isFakeBoldText = true
    }

    override fun onDraw(c: Canvas) {
        val r = height / 2f
        val rr = r * (if (hot) 1f else 0.9f) - ring.strokeWidth
        fill.color = if (hot) 0xC0D9622B.toInt() else 0x80D9622B.toInt()
        c.drawCircle(r, r, rr, fill)
        c.drawCircle(r, r, rr, ring)
        val cx = r * 0.85f
        c.drawText("放進來", cx, r - 2 * density, text)
        c.drawText("開選單", cx, r + 13 * density, text)
    }
}
