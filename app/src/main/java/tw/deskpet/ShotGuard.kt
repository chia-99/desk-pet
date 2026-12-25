package tw.deskpet

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager

/**
 * 截圖時隱身：按下音量下（截圖組合鍵的一半）就把桌寵所有懸浮視窗變成全透明，
 * 放開後 [SHOW_AFTER_MS] 再出現，截圖的那一瞬間畫面上就沒有桌寵。
 */
object ShotGuard {
    /** 放開按鍵後多久再出現（系統截圖在按下後一點點才拍） */
    const val SHOW_AFTER_MS = 1500L
    /** 按著不放（調音量）最久藏多久 */
    const val MAX_HIDE_MS = 6000L

    /** PetService 設定：true = 藏起來，false = 出現；null = 功能關閉 */
    @Volatile var listener: ((Boolean) -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private var hidden = false
    private val show = Runnable { set(false) }

    fun key(down: Boolean) = main.post {
        if (listener == null) return@post
        main.removeCallbacks(show)
        if (down) { set(true); main.postDelayed(show, MAX_HIDE_MS) } else main.postDelayed(show, SHOW_AFTER_MS)
    }

    private fun set(h: Boolean) {
        if (hidden == h) return
        hidden = h
        listener?.invoke(h)
    }

    /** 服務關掉時：重設 */
    fun reset() { main.removeCallbacks(show); hidden = false }
}

/**
 * 包一層 WindowManager：記住每個懸浮視窗，隱身時把視窗的 alpha 設成 0（不動 View 自己的 alpha、visibility，
 * 其他程式照常改都不會亂掉），隱身中新開的視窗也一樣是 0，出現時再還原。
 */
class HidingWindowManager(private val base: WindowManager) : WindowManager by base {
    private val views = LinkedHashMap<View, WindowManager.LayoutParams>()
    private val saved = HashMap<View, Float>()
    var hidden = false
        private set

    private fun track(v: View, p: ViewGroup.LayoutParams) {
        val lp = p as? WindowManager.LayoutParams ?: return
        views[v] = lp
        if (hidden) { if (lp.alpha != 0f) saved[v] = lp.alpha; lp.alpha = 0f }
    }

    // Kotlin 的 `by` 不會轉交 Java 介面的 default 方法（原本會直接丟例外），用到的要自己轉
    @androidx.annotation.RequiresApi(30)
    override fun getCurrentWindowMetrics(): android.view.WindowMetrics = base.currentWindowMetrics
    @androidx.annotation.RequiresApi(30)
    override fun getMaximumWindowMetrics(): android.view.WindowMetrics = base.maximumWindowMetrics

    override fun addView(view: View, params: ViewGroup.LayoutParams) { track(view, params); base.addView(view, params) }
    override fun updateViewLayout(view: View, params: ViewGroup.LayoutParams) { track(view, params); base.updateViewLayout(view, params) }
    override fun removeView(view: View) { forget(view); base.removeView(view) }
    override fun removeViewImmediate(view: View) { forget(view); base.removeViewImmediate(view) }
    private fun forget(v: View) { views.remove(v); saved.remove(v) }

    fun setHidden(h: Boolean) {
        if (hidden == h) return
        hidden = h
        for ((v, lp) in views.toList()) {
            if (h) { saved[v] = lp.alpha; lp.alpha = 0f } else lp.alpha = saved.remove(v) ?: 1f
            if (v.isAttachedToWindow) runCatching { base.updateViewLayout(v, lp) }
        }
        if (!h) saved.clear()
    }
}
