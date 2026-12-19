package tw.deskpet

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.TextView
import androidx.compose.runtime.mutableStateOf
import kotlin.math.abs
import kotlin.random.Random

/** 前景服務：把寵物放在其他 App 上層，跑動畫與行為 */
class PetService : Service(), SharedPreferences.OnSharedPreferenceChangeListener, Choreographer.FrameCallback {

    companion object {
        const val ACTION_STOP = "tw.deskpet.STOP"
        private const val CHANNEL = "pet"
        private const val NOTI_ID = 1
        /** 給設定頁顯示「執行中」用 */
        val running = mutableStateOf(false)

        fun start(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, PetService::class.java))
        }
        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, PetService::class.java))
        }
    }

    private lateinit var wm: WindowManager
    private lateinit var prefs: SharedPreferences
    private var cfg = PetConfig()
    private var custom: Bitmap? = null
    private val pets = mutableListOf<Pet>()
    private var lastFrameNs = 0L
    private val density get() = resources.displayMetrics.density

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = PetConfig.prefs(this)
        cfg = PetConfig.load(prefs)
        custom = PetPainter.loadCustom(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTI_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTI_ID, n)

        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        if (!running.value) {
            running.value = true
            prefs.registerOnSharedPreferenceChangeListener(this)
            syncPets()
            lastFrameNs = 0L
            Choreographer.getInstance().postFrameCallback(this)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        Choreographer.getInstance().removeFrameCallback(this)
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        pets.forEach { it.remove() }
        pets.clear()
        running.value = false
        super.onDestroy()
    }

    override fun onSharedPreferenceChanged(p: SharedPreferences?, key: String?) {
        val old = cfg
        cfg = PetConfig.load(prefs)
        if (cfg.customStamp != old.customStamp) custom = PetPainter.loadCustom(this)
        syncPets()
    }

    /** 依設定增減寵物數量、更新大小與透明度 */
    private fun syncPets() {
        while (pets.size > cfg.count) pets.removeAt(pets.size - 1).remove()
        while (pets.size < cfg.count) pets += Pet(pets.size)
        pets.forEach { it.applyConfig() }
    }

    // ---- 螢幕範圍 ----
    private fun screenSize(): Pair<Float, Float> {
        return if (Build.VERSION.SDK_INT >= 30) {
            val m = wm.currentWindowMetrics
            val ins = m.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
            Pair(m.bounds.width().toFloat(), (m.bounds.height() - ins.bottom).toFloat())
        } else {
            val dm = resources.displayMetrics
            Pair(dm.widthPixels.toFloat(), dm.heightPixels.toFloat())
        }
    }

    private fun params() = PetBrain.Params(
        speed = cfg.speed * density,
        activity = cfg.activity / 100f,
        gravity = cfg.gravity,
        sleepy = cfg.sleepy,
        chatty = cfg.chatty,
        g = 1100f * density,
    )

    override fun doFrame(frameTimeNanos: Long) {
        val dt = if (lastFrameNs == 0L) 0.016f else ((frameTimeNanos - lastFrameNs) / 1e9f).coerceIn(0f, 0.05f)
        lastFrameNs = frameTimeNanos
        val (sw, floor) = screenSize()
        val p = params()
        pets.forEach { it.update(dt, sw, floor, p) }
        if (running.value) Choreographer.getInstance().postFrameCallback(this)
    }

    // ---- 一隻寵物：本體視窗 + 對話泡泡視窗 ----
    private inner class Pet(index: Int) {
        val brain = PetBrain(Random(System.nanoTime() + index))
        val view = PetView(this)
        val lp = overlayParams(touchable = true)
        val bubble = TextView(this@PetService).apply {
            setTextColor(Color.BLACK)
            textSize = 13f
            val pad = (8 * density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
            background = GradientDrawable().apply {
                setColor(Color.WHITE); cornerRadius = 12 * density; setStroke((1 * density).toInt(), 0xFF999999.toInt())
            }
            visibility = View.GONE
        }
        val bubbleLp = overlayParams(touchable = false).apply {
            width = WindowManager.LayoutParams.WRAP_CONTENT; height = WindowManager.LayoutParams.WRAP_CONTENT
        }
        var bubbleUntil = 0f
        var clock = 0f

        init {
            val (sw, _) = screenSize()
            brain.x = Random.nextFloat() * (sw * 0.8f)
            brain.y = 0f
            wm.addView(view, lp)
            wm.addView(bubble, bubbleLp)
        }

        fun applyConfig() {
            val (w, h) = PetPainter.boxSize(cfg, density)
            brain.w = w.toFloat(); brain.h = h.toFloat()
            lp.width = w; lp.height = h
            view.alpha = cfg.alpha / 100f
            safeUpdate(view, lp)
            view.invalidate()
        }

        fun say(text: String, seconds: Float = 2.5f) {
            bubble.text = text
            bubble.visibility = View.VISIBLE
            bubbleUntil = clock + seconds
        }

        fun randomPhrase(): String? = cfg.phraseList().randomOrNull()

        fun update(dt: Float, sw: Float, floor: Float, p: PetBrain.Params) {
            clock += dt
            brain.tick(dt, sw, floor, p)
            if (brain.talkRequest) { brain.talkRequest = false; randomPhrase()?.let { say(it) } }

            lp.x = brain.x.toInt()
            lp.y = (brain.y - brain.hop).toInt()
            safeUpdate(view, lp)
            view.invalidate()

            // 睡覺時一直冒 Zzz
            if (brain.state == PetState.SLEEP) {
                val z = "Z".repeat(1 + (clock * 1.5f).toInt() % 3) + "z…"
                if (bubble.visibility != View.VISIBLE || bubble.text.startsWith("Z")) say(z, 0.3f)
            }
            if (bubble.visibility == View.VISIBLE) {
                if (clock > bubbleUntil) bubble.visibility = View.GONE
                else {
                    bubble.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
                    bubbleLp.x = (brain.x + brain.w / 2 - bubble.measuredWidth / 2).toInt().coerceIn(0, (sw - bubble.measuredWidth).toInt().coerceAtLeast(0))
                    bubbleLp.y = (lp.y - bubble.measuredHeight - 4 * density).toInt().coerceAtLeast(0)
                    safeUpdate(bubble, bubbleLp)
                }
            }
        }

        fun remove() {
            runCatching { wm.removeView(view) }
            runCatching { wm.removeView(bubble) }
        }
    }

    private fun overlayParams(touchable: Boolean) = WindowManager.LayoutParams(
        1, 1,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun safeUpdate(v: View, lp: WindowManager.LayoutParams) {
        if (v.isAttachedToWindow) runCatching { wm.updateViewLayout(v, lp) }
    }

    /** 寵物本體：負責畫圖與拖曳／點擊 */
    @SuppressLint("ViewConstructor")
    private inner class PetView(private val pet: Pet) : View(this@PetService) {
        private var downX = 0f; private var downY = 0f
        private var offX = 0f; private var offY = 0f
        private var dragging = false
        private var tracker: VelocityTracker? = null
        private val slop = ViewConfiguration.get(context).scaledTouchSlop

        override fun onDraw(canvas: Canvas) {
            val b = pet.brain
            PetPainter.draw(canvas, cfg, custom, b.pose(), width.toFloat(), height.toFloat(), b.facing, pet.clock)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val b = pet.brain
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    offX = e.rawX - b.x; offY = e.rawY - b.y
                    dragging = false
                    tracker?.recycle(); tracker = VelocityTracker.obtain().also { it.addMovement(e) }
                }
                MotionEvent.ACTION_MOVE -> {
                    tracker?.addMovement(e)
                    if (!dragging && (abs(e.rawX - downX) > slop || abs(e.rawY - downY) > slop)) {
                        dragging = true
                        b.startDrag()
                    }
                    if (dragging) b.dragTo(e.rawX - offX, e.rawY - offY)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    tracker?.addMovement(e)
                    if (dragging) {
                        tracker?.computeCurrentVelocity(1000)
                        b.release(tracker?.xVelocity ?: 0f, tracker?.yVelocity ?: 0f)
                    } else if (e.actionMasked == MotionEvent.ACTION_UP) {
                        b.poke()
                        pet.say(pet.randomPhrase() ?: "♥")
                    }
                    tracker?.recycle(); tracker = null
                    dragging = false
                }
            }
            return true
        }
    }

    // ---- 通知 ----
    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "桌寵", NotificationManager.IMPORTANCE_MIN))
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, PetService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pet)
            .setContentTitle("${cfg.name} 正在桌面上散步")
            .setContentText("點這裡調整設定")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "收起來", stop).build())
            .build()
    }
}
