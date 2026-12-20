package tw.deskpet

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.graphics.Path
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
 * 休眠時單擊穿透：寵物把那一下讓開，再由這裡「代點」到底下的 App。
 */
class KeyboardWatcher : AccessibilityService() {
    companion object {
        /** 鍵盤頂端的 y 座標，-1 表示沒有鍵盤 */
        @Volatile var keyboardTop = -1
            private set
        /** 前景 App 是否在全螢幕（看影片、玩遊戲）：狀態列不見了 */
        @Volatile var fullscreen = false
            private set
        private val typeTimes = ArrayDeque<Long>()
        @Volatile private var self: KeyboardWatcher? = null

        /** 能不能代點（服務開著，而且允許執行手勢） */
        val canTap: Boolean get() = self?.let {
            (it.serviceInfo?.capabilities ?: 0) and AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES != 0
        } == true

        /** 在螢幕座標 (x, y) 點一下；做不到回傳 false。done 在點完（或失敗）後呼叫 */
        fun tap(x: Float, y: Float, done: () -> Unit): Boolean {
            val s = self ?: return false
            val path = Path().apply { moveTo(x.coerceAtLeast(0f), y.coerceAtLeast(0f)) }
            val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, 40)).build()
            val cb = object : GestureResultCallback() {
                override fun onCompleted(d: GestureDescription?) = done()
                override fun onCancelled(d: GestureDescription?) = done()
            }
            return runCatching { s.dispatchGesture(g, cb, null) }.getOrDefault(false)
        }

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
        // 視窗變化時會馬上檢查；這裡只是保險，一秒看一次就好
        override fun run() { check(); handler.postDelayed(this, 1000) }
    }

    override fun onServiceConnected() { self = this; handler.post(poll) }

    /** 視窗 id → 是不是系統介面（狀態列） */
    private val sysUi = HashMap<Int, Boolean>()

    /** 鍵盤視窗的 id，用來認出「鍵盤本身在動」的事件 */
    @Volatile private var imeWindowId = -1

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val typing = when (e.eventType) {
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED, AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED -> keyboardTop > 0
            // 注音、倉頡組字時輸入框不會變，但按鍵和候選字列會動
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, AccessibilityEvent.TYPE_VIEW_CLICKED ->
                imeWindowId != -1 && e.windowId == imeWindowId
            else -> { check(); false }
        }
        if (typing) synchronized(typeTimes) { typeTimes.addLast(System.currentTimeMillis()) }
    }

    private fun check() {
        var top = -1
        var ime = -1
        var statusBar = false
        var appWindow = false
        runCatching {
            val screenH = resources.displayMetrics.heightPixels
            for (w in windows) {
                val r = Rect(); w.getBoundsInScreen(r)
                when (w.type) {
                    AccessibilityWindowInfo.TYPE_INPUT_METHOD -> if (r.height() > 0) { top = r.top; ime = w.id }
                    AccessibilityWindowInfo.TYPE_APPLICATION -> if (r.height() > 0) appWindow = true
                    AccessibilityWindowInfo.TYPE_SYSTEM -> {
                        // 狀態列：系統介面、貼在最上面、很矮
                        if (r.top <= 0 && r.height() in 1 until screenH / 8) {
                            // 讀視窗內容比較花時間：同一個視窗記住答案
                            val sys = sysUi.getOrPut(w.id) { w.root?.packageName == "com.android.systemui" }
                            if (sys) statusBar = true
                        }
                    }
                }
            }
        }
        if (sysUi.size > 64) sysUi.clear()
        keyboardTop = top
        imeWindowId = ime
        fullscreen = appWindow && !statusBar
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        handler.removeCallbacks(poll)
        if (self === this) self = null
        keyboardTop = -1
        fullscreen = false
        super.onDestroy()
    }
}
