package tw.deskpet

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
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
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.random.Random

/** 前景服務：把寵物放在其他 App 上層，跑動畫、行為和各種小功能 */
class PetService : Service(), SharedPreferences.OnSharedPreferenceChangeListener, Choreographer.FrameCallback {

    companion object {
        const val ACTION_STOP = "tw.deskpet.STOP"
        private const val CHANNEL = "pet"
        private const val NOTI_ID = 1
        /** 給設定頁顯示「執行中」用 */
        val running = mutableStateOf(false)
        /** 給提醒廣播找到正在跑的寵物 */
        @Volatile var instance: PetService? = null
            private set

        fun start(ctx: Context) = ctx.startForegroundService(Intent(ctx, PetService::class.java))
        fun stop(ctx: Context) = ctx.stopService(Intent(ctx, PetService::class.java))
    }

    private lateinit var wm: WindowManager
    private lateinit var prefs: SharedPreferences
    private var cfg = PetConfig()
    private var custom: Bitmap? = null
    private val pets = mutableListOf<Pet>()
    private var lastFrameNs = 0L
    private val density get() = resources.displayMetrics.density
    private val main = Handler(Looper.getMainLooper())

    // 電量
    private var batteryLow = false
    private var charging = false
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_POWER_CONNECTED -> if (cfg.battery) announce("開飯囉！⚡ 好飽～", cheer = true)
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0)
                    charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
                    val low = level <= 15 && !charging
                    if (low && !batteryLow && cfg.battery) announce("沒電了…快幫我充電 🪫")
                    batteryLow = low
                }
            }
        }
    }

    // 每分鐘檢查一次：天氣、倒數日
    private val minuteTick = object : Runnable {
        override fun run() {
            if (cfg.weather) Weather.refresh(this@PetService)
            checkCountdownToday()
            main.postDelayed(this, 60_000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = PetConfig.prefs(this)
        cfg = PetConfig.load(prefs)
        custom = PetPainter.loadCustom(this)
        PetData.load(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTI_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTI_ID, n)

        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        if (!running.value) {
            running.value = true
            instance = this
            prefs.registerOnSharedPreferenceChangeListener(this)
            registerReceiver(batteryReceiver, IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_CHANGED); addAction(Intent.ACTION_POWER_CONNECTED)
            })
            syncPets()
            lastFrameNs = 0L
            Choreographer.getInstance().postFrameCallback(this)
            main.post(minuteTick)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        Choreographer.getInstance().removeFrameCallback(this)
        main.removeCallbacksAndMessages(null)
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        runCatching { unregisterReceiver(batteryReceiver) }
        closeWheel(); closePanel(); hideZone()
        pets.forEach { it.remove() }
        pets.clear()
        running.value = false
        instance = null
        super.onDestroy()
    }

    override fun onSharedPreferenceChanged(p: SharedPreferences?, key: String?) {
        val old = cfg
        cfg = PetConfig.load(prefs)
        if (cfg.customStamp != old.customStamp) custom = PetPainter.loadCustom(this)
        if (cfg.weather && !old.weather) Weather.refresh(this, force = true)
        syncPets()
    }

    /** 依設定增減寵物數量、更新大小與透明度 */
    private fun syncPets() {
        while (pets.size > cfg.count) pets.removeAt(pets.size - 1).remove()
        while (pets.size < cfg.count) pets += Pet(pets.size)
        pets.forEach { it.applyConfig() }
    }

    /** 提醒、充電等事件：第一隻寵物跳起來說話 */
    fun announce(text: String, cheer: Boolean = true) = main.post {
        pets.firstOrNull()?.let { if (cheer) it.brain.poke(); it.say(text, 5f) }
    }

    private fun checkCountdownToday() {
        val today = LocalDate.now()
        val c = PetData.countdowns.firstOrNull { DateMath.daysLeft(it, today) == 0L } ?: return
        val key = "$today:${c.id}"
        if (PetData.celebrated == key) return
        PetData.celebrated = key; PetData.save(this)
        announce("今天就是「${c.name}」！🎉")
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

    private fun thirsty(): Boolean =
        PetData.waterCups < DateMath.expectedCups(cfg.waterGoal, LocalTime.now().hour) - 1

    private fun params() = PetBrain.Params(
        speed = cfg.speed * density,
        activity = cfg.activity / 100f,
        gravity = cfg.gravity,
        sleepy = cfg.sleepy,
        chatty = cfg.chatty,
        g = 1100f * density,
        tired = cfg.battery && batteryLow,
    )

    /** 依照資料決定配件與狀態 */
    private fun deco(): Deco {
        val w = if (cfg.weather) Weather.now else null
        var board: String? = null
        var boardColor = Color.WHITE
        PetData.notes.find { it.id == PetData.pinnedNote }?.let { board = it.text; boardColor = 0xFFFFF59D.toInt() }
        if (board == null && PetData.holdCountdown) PetData.nearestCountdown()?.let { (c, d) ->
            board = if (d == 0L) "${c.name} 🎉" else "${c.name} ${d}天"
        }
        return Deco(
            hat = PetData.hat,
            glasses = PetData.glasses,
            scarf = PetData.scarf || (w?.cold == true),
            umbrella = w?.rain == true || w?.snow == true,
            fan = w?.hot == true,
            board = board,
            boardColor = boardColor,
            thirsty = thirsty(),
        )
    }

    override fun doFrame(frameTimeNanos: Long) {
        val dt = if (lastFrameNs == 0L) 0.016f else ((frameTimeNanos - lastFrameNs) / 1e9f).coerceIn(0f, 0.05f)
        lastFrameNs = frameTimeNanos
        val (sw, floor) = screenSize()
        val p = params()
        val d = deco()
        val kb = if (cfg.typingDodge && wheel == null) KeyboardWatcher.keyboardTop else -1
        pets.forEachIndexed { i, pet -> pet.update(dt, sw, floor, p, d, kb, i) }
        if (running.value) Choreographer.getInstance().postFrameCallback(this)
    }

    // ================= 一隻寵物：本體視窗 + 對話泡泡視窗 =================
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
        var deco = Deco()
        var scale = 1f

        init {
            val (sw, _) = screenSize()
            brain.x = Random.nextFloat() * (sw * 0.8f)
            brain.y = 0f
            wm.addView(view, lp)
            wm.addView(bubble, bubbleLp)
        }

        fun applyConfig() {
            val (w, h) = PetPainter.boxSize(cfg, density, scale)
            brain.w = w.toFloat(); brain.h = h.toFloat()
            lp.width = w; lp.height = h
            view.alpha = (cfg.alpha / 100f) * (if (scale < 1f) 0.85f else 1f)
            safeUpdate(view, lp)
            view.invalidate()
        }

        fun say(text: String, seconds: Float = 2.5f) {
            bubble.text = text
            bubble.visibility = View.VISIBLE
            bubbleUntil = clock + seconds
        }

        /** 自言自語：依狀態挑一句 */
        fun chatter(): String? {
            val moods = buildList {
                if (cfg.battery && batteryLow) add("好累…快沒電了 🪫")
                if (deco.thirsty) add("口渴…該喝水了 💧")
                if (PetData.hungry()) add("肚子餓了… 🍤")
                if (cfg.weather) Weather.now?.let { if (it.rain) add("外面在下雨耶 ☔") ; if (it.hot) add("好熱喔… 🥵") }
            }
            if (moods.isNotEmpty() && Random.nextFloat() < 0.6f) return moods.random()
            return cfg.phraseList().randomOrNull()
        }

        /** 被點：便利貼 > 天氣 > 台詞 */
        fun tapLine(): String {
            PetData.notes.find { it.id == PetData.pinnedNote }?.let { return "📝 ${it.text}" }
            if (cfg.weather && Random.nextFloat() < 0.35f) Weather.now?.let { return it.describe() }
            return chatter() ?: "♥"
        }

        fun update(dt: Float, sw: Float, floor: Float, p: PetBrain.Params, d: Deco, kbTop: Int, index: Int) {
            clock += dt
            deco = d

            // ---- 打字避讓 ----
            val wantType = kbTop > 0 && brain.state != PetState.DRAGGED
            if (wantType != (scale < 1f)) {
                scale = if (wantType) 0.6f else 1f
                applyConfig()
            }
            if (wantType) {
                val tx = sw - (index + 1) * (brain.w + 4 * density)
                val ty = kbTop - 64 * density - brain.h      // 讓開輸入列
                if (brain.state == PetState.TYPING) brain.moveTypingSpot(tx, ty) else brain.startTyping(tx, ty)
                val rate = KeyboardWatcher.typingRate()
                brain.typingInterval = if (rate <= 0f) 0f else (0.35f / (1f + rate * 0.5f)).coerceIn(0.06f, 0.3f)
            } else if (brain.state == PetState.TYPING) brain.stopTyping()

            brain.tick(dt, sw, floor, p)
            if (brain.talkRequest) { brain.talkRequest = false; chatter()?.let { say(it) } }

            lp.x = brain.x.toInt()
            lp.y = (brain.y - brain.hop).toInt()
            safeUpdate(view, lp)
            view.invalidate()

            // 睡覺時一直冒 Zzz
            if (brain.state == PetState.SLEEP) {
                val z = "Z".repeat(1 + (clock * 1.5f).toInt() % 3) + "z…"
                if (bubble.visibility != View.VISIBLE || bubble.text.startsWith("Z")) say(z, 0.3f)
            }
            if (brain.state == PetState.TYPING && brain.typingInterval > 0f && bubble.visibility != View.VISIBLE) say("噠噠噠…", 0.6f)
            if (bubble.visibility == View.VISIBLE) {
                if (clock > bubbleUntil) bubble.visibility = View.GONE
                else {
                    bubble.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
                    val head = if (d.board != null || d.hat.isNotEmpty() || d.umbrella) 0f else PetPainter.HEADROOM * PetPainter.unitPx(cfg, density, scale)
                    bubbleLp.x = (brain.x + brain.w / 2 - bubble.measuredWidth / 2).toInt().coerceIn(0, (sw - bubble.measuredWidth).toInt().coerceAtLeast(0))
                    bubbleLp.y = (lp.y + head - bubble.measuredHeight - 2 * density).toInt().coerceAtLeast(0)
                    safeUpdate(bubble, bubbleLp)
                }
            }
        }

        /** 把寵物視窗拉到最上層（輪盤打開時用） */
        fun bringToFront() {
            runCatching { wm.removeView(view); wm.addView(view, lp) }
            runCatching { wm.removeView(bubble); wm.addView(bubble, bubbleLp) }
        }

        fun remove() {
            runCatching { wm.removeView(view) }
            runCatching { wm.removeView(bubble) }
        }
    }

    private fun overlayParams(touchable: Boolean, focusable: Boolean = false) = WindowManager.LayoutParams(
        1, 1,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        (if (focusable) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL else WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun safeUpdate(v: View, lp: WindowManager.LayoutParams) {
        if (v.isAttachedToWindow) runCatching { wm.updateViewLayout(v, lp) }
    }

    // ================= 選單區（拖曳時出現） =================
    private var zone: ZoneView? = null
    private val zoneR get() = 48 * density

    private fun zoneCenter(): Pair<Float, Float> {
        val (sw, floor) = screenSize()
        return Pair(sw - zoneR * 0.5f, floor / 2)
    }

    private fun showZone() {
        if (zone != null) return
        val (cx, cy) = zoneCenter()
        val z = ZoneView(this, density)
        val lp = overlayParams(touchable = false).apply {
            width = (zoneR * 1.5f).toInt(); height = (zoneR * 2).toInt()
            x = (cx - zoneR).toInt(); y = (cy - zoneR).toInt()
        }
        wm.addView(z, lp)
        zone = z
    }

    private fun hideZone() { zone?.let { runCatching { wm.removeView(it) } }; zone = null }

    private fun inZone(pet: Pet): Boolean {
        val (cx, cy) = zoneCenter()
        val px = pet.brain.x + pet.brain.w / 2
        val py = pet.brain.y + pet.brain.h * 0.65f
        return hypot(px - cx, py - cy) < zoneR + pet.brain.w * 0.25f
    }

    private fun onDragStart(pet: Pet) { if (cfg.menuItems().isNotEmpty()) showZone() }
    private fun onDragMove(pet: Pet) { zone?.hot = inZone(pet) }
    /** 放開時在選單區裡就打開輪盤，回傳 true 表示寵物要停在原地 */
    private fun onDragEnd(pet: Pet): Boolean {
        val hit = zone != null && inZone(pet)
        hideZone()
        if (hit) openWheel(pet)
        return hit
    }

    // ================= 功能輪盤 =================
    private var wheel: View? = null
    private var wheelOwner: OverlayOwner? = null
    private var wheelPet: Pet? = null

    private fun openWheel(pet: Pet) {
        closeWheel()
        val (cx, cy) = zoneCenter()
        val b = pet.brain
        b.startDrag()
        b.dragTo(cx - b.w * 0.75f, cy - b.h * 0.6f)
        val owner = OverlayOwner()
        val pcx = (b.x + b.w / 2) / density
        val pcy = (b.y + b.h * 0.6f) / density
        val v = owner.composeView(this) {
            PetTheme {
                Wheel(cfg.menuItems(), pcx.dp, pcy.dp, onPick = { item -> closeWheel(); openPanel(item) }, onClose = { closeWheel() })
            }
        }
        val lp = overlayParams(touchable = true).apply {
            width = WindowManager.LayoutParams.MATCH_PARENT; height = WindowManager.LayoutParams.MATCH_PARENT
        }
        wm.addView(v, lp)
        wheel = v; wheelOwner = owner; wheelPet = pet
        pet.bringToFront()
        pet.say("要做什麼呢？", 3f)
    }

    private fun closeWheel() {
        wheel?.let { runCatching { wm.removeView(it) } }
        wheelOwner?.destroy()
        wheelPet?.brain?.release(0f, 0f)
        wheel = null; wheelOwner = null; wheelPet = null
    }

    // ================= 功能面板 =================
    private var panel: View? = null
    private var panelOwner: OverlayOwner? = null
    private var panelLp: WindowManager.LayoutParams? = null

    private fun openPanel(item: MenuItem) {
        closePanel()
        val owner = OverlayOwner()
        val host = object : PanelHost {
            override fun say(text: String) { pets.firstOrNull()?.say(text, 3f) }
            override fun cheer() { pets.firstOrNull()?.brain?.poke() }
            override fun close() = closePanel()
            override fun dragBy(dx: Float, dy: Float) {
                val v = panel ?: return; val lp = panelLp ?: return
                lp.x += dx.toInt(); lp.y += dy.toInt(); safeUpdate(v, lp)
            }
        }
        val v = owner.composeView(this) { PetTheme { Panel(item, host, cfg.waterGoal) } }
        val (sw, _) = screenSize()
        val lp = overlayParams(touchable = true, focusable = item.focusable).apply {
            width = WindowManager.LayoutParams.WRAP_CONTENT; height = WindowManager.LayoutParams.WRAP_CONTENT
            x = ((sw - 308 * density) / 2).toInt(); y = (90 * density).toInt()
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        }
        wm.addView(v, lp)
        panel = v; panelOwner = owner; panelLp = lp
    }

    private fun closePanel() {
        panel?.let { runCatching { wm.removeView(it) } }
        panelOwner?.destroy()
        panel = null; panelOwner = null; panelLp = null
    }

    // ================= 寵物本體：畫圖與拖曳／點擊 =================
    @SuppressLint("ViewConstructor")
    private inner class PetView(private val pet: Pet) : View(this@PetService) {
        private var downX = 0f; private var downY = 0f
        private var offX = 0f; private var offY = 0f
        private var dragging = false
        private var tracker: VelocityTracker? = null
        private val slop = ViewConfiguration.get(context).scaledTouchSlop

        override fun onDraw(canvas: Canvas) {
            val b = pet.brain
            PetPainter.draw(canvas, cfg, custom, b.pose(), width.toFloat(), height.toFloat(), b.facing, pet.clock, pet.deco)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val b = pet.brain
            if (wheelPet === pet) {    // 輪盤打開時點寵物＝關掉輪盤
                if (e.actionMasked == MotionEvent.ACTION_UP) closeWheel()
                return true
            }
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    offX = e.rawX - b.x; offY = e.rawY - b.y
                    dragging = false
                    tracker?.recycle(); tracker = VelocityTracker.obtain().also { it.addMovement(e) }
                }
                MotionEvent.ACTION_MOVE -> {
                    tracker?.addMovement(e)
                    if (!dragging && b.state != PetState.TYPING && (abs(e.rawX - downX) > slop || abs(e.rawY - downY) > slop)) {
                        dragging = true
                        b.startDrag()
                        onDragStart(pet)
                    }
                    if (dragging) { b.dragTo(e.rawX - offX, e.rawY - offY); onDragMove(pet) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    tracker?.addMovement(e)
                    if (dragging) {
                        if (!onDragEnd(pet)) {
                            tracker?.computeCurrentVelocity(1000)
                            b.release(tracker?.xVelocity ?: 0f, tracker?.yVelocity ?: 0f)
                        }
                    } else if (e.actionMasked == MotionEvent.ACTION_UP && b.state != PetState.TYPING) {
                        b.poke()
                        PetData.poked(this@PetService)
                        pet.say(pet.tapLine())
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
            .setContentText("點這裡調整設定；把牠拖到右側圓圈可以打開功能選單")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "收起來", stop).build())
            .build()
    }
}
