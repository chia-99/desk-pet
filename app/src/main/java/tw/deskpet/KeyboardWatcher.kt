package tw.deskpet

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo

/**
 * 無障礙服務：只用來知道「鍵盤在哪裡」和「有沒有在打字」，不讀取任何文字內容。
 */
class KeyboardWatcher : AccessibilityService() {
    companion object {
        /** 鍵盤頂端的 y 座標，-1 表示沒有鍵盤 */
        @Volatile var keyboardTop = -1
            private set
        private val typeTimes = ArrayDeque<Long>()

        /** 最近 1.5 秒每秒打幾下 */
        fun typingRate(now: Long = System.currentTimeMillis()): Float = synchronized(typeTimes) {
            while (typeTimes.isNotEmpty() && now - typeTimes.first() > 1500) typeTimes.removeFirst()
            typeTimes.size / 1.5f
        }

        fun isEnabled(ctx: Context): Boolean {
            val me = ComponentName(ctx, KeyboardWatcher::class.java).flattenToString()
            val list = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return list.split(':').any { it.equals(me, ignoreCase = true) }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val poll = object : Runnable {
        override fun run() { check(); handler.postDelayed(this, 400) }
    }

    override fun onServiceConnected() { handler.post(poll) }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (e.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            synchronized(typeTimes) { typeTimes.addLast(System.currentTimeMillis()) }
        }
        check()
    }

    private fun check() {
        var top = -1
        runCatching {
            for (w in windows) if (w.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                val r = Rect(); w.getBoundsInScreen(r)
                if (r.height() > 0) top = r.top
            }
        }
        keyboardTop = top
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacks(poll)
        keyboardTop = -1
        super.onDestroy()
    }
}
