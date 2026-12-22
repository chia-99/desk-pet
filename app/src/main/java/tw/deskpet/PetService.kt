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
import android.content.res.Configuration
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
import android.os.PowerManager
import android.os.SystemClock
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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** 前景服務：把寵物放在其他 App 上層，跑動畫、行為和各種小功能 */
class PetService : Service(), SharedPreferences.OnSharedPreferenceChangeListener, Choreographer.FrameCallback {

    companion object {
        const val ACTION_STOP = "tw.deskpet.STOP"
        const val ACTION_WAKE = "tw.deskpet.WAKE"
        const val ACTION_TORCH_OFF = "tw.deskpet.TORCH_OFF"
        const val ACTION_STASH = "tw.deskpet.STASH"
        const val ACTION_SHOW = "tw.deskpet.SHOW"
        const val ACTION_HIDE_HANDLE = "tw.deskpet.HIDE_HANDLE"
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
    private var hiddenForFullscreen = false

    private fun nowMin(): Int = LocalTime.now().let { it.hour * 60 + it.minute }
    private fun quietNow() = cfg.quiet && PetConfig.inRange(nowMin(), cfg.quietStart, cfg.quietEnd)
    private fun nightNow() = cfg.routine && PetConfig.inRange(nowMin(), cfg.night, cfg.morning)
    private fun dark(): Boolean = when (cfg.theme) {
        "dark" -> true
        "light" -> false
        else -> (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }

    // 電量、解鎖
    private var batteryLow = false
    private var charging = false
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            when (i.action) {
                Intent.ACTION_POWER_CONNECTED -> if (cfg.battery && !quietNow()) announce("開飯囉！⚡ 好飽～")
                Intent.ACTION_BATTERY_CHANGED -> {
                    val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 100) * 100 / i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, 0)
                    charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
                    val low = level <= cfg.batteryLow && !charging
                    if (low && !batteryLow && cfg.battery && !quietNow()) announce("沒電了…快幫我充電 🪫")
                    batteryLow = low
                }
                Intent.ACTION_USER_PRESENT -> morningGreeting()
                // 螢幕關掉：動畫整個暫停；打開再繼續
                Intent.ACTION_SCREEN_OFF -> { screenOn = false; main.removeCallbacks(frameRunnable) }
                Intent.ACTION_SCREEN_ON -> { screenOn = true; lastFrameNs = 0L; kick() }
            }
        }
    }

    // 每分鐘檢查一次：天氣、倒數日、作息
    private val minuteTick = object : Runnable {
        override fun run() {
            if (cfg.weather) Weather.refresh(this@PetService)
            if (!quietNow()) checkCountdownToday()
            routineTick()
            classTick()
            homeworkTick()
            reportTick()
            main.postDelayed(this, 60_000)
        }
    }

    // 每秒看一下手機有沒有在放音樂
    private var musicOn = false
    private val musicTick = object : Runnable {
        override fun run() {
            val on = cfg.musicNotes && runCatching { (getSystemService(AUDIO_SERVICE) as android.media.AudioManager).isMusicActive }.getOrDefault(false)
            if (on != musicOn) { musicOn = on; kick() }
            main.postDelayed(this, if (screenOn) 1_000 else 5_000)
        }
    }

    // 每 15 秒看一下該不該睡覺提醒（打字、全螢幕中會等結束）
    private val sleepTick = object : Runnable {
        override fun run() { sleepCheck(); main.postDelayed(this, 15_000) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val hwm = HidingWindowManager(getSystemService(WINDOW_SERVICE) as WindowManager)
        wm = hwm
        // 截圖時隱身：按下音量下（截圖組合鍵）就把所有懸浮視窗變透明
        ShotGuard.listener = { h -> if (!h || cfg.hideOnShot) hwm.setHidden(h) }
        prefs = PetConfig.prefs(this)
        cfg = PetConfig.load(prefs)
        custom = PetPainter.loadCustom(this)
        PetData.load(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
            ACTION_WAKE -> { main.post { pets.forEach { it.wakeUp() } }; return START_STICKY }
            ACTION_TORCH_OFF -> { main.post { setTorch(false) }; return START_STICKY }
            // 通知列：收起來（留把手）、放出寵物、隱藏把手（＝關閉）
            ACTION_STASH -> { cfg.copy(stashed = true).save(prefs); return START_STICKY }
            ACTION_SHOW -> { cfg.copy(stashed = false).save(prefs); return START_STICKY }
            ACTION_HIDE_HANDLE -> { cfg.copy(handleOn = !cfg.handleOn).save(prefs); return START_STICKY }
        }
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTI_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTI_ID, n)

        if (!Settings.canDrawOverlays(this)) { stopSelf(); return START_NOT_STICKY }
        if (!running.value) {
            running.value = true
            instance = this
            prefs.registerOnSharedPreferenceChangeListener(this)
            registerReceiver(receiver, IntentFilter().apply {
                addAction(Intent.ACTION_BATTERY_CHANGED); addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON)
            })
            screenOn = getSystemService(PowerManager::class.java)?.isInteractive != false
            syncPets()
            Torch.watch(this)
            lastFrameNs = 0L
            postFrame()
            main.post(minuteTick)
            main.post(musicTick)
            if (cfg.idleOn) main.post { startIdle(expand = false) }
            main.post { updateHandle() }
            main.postDelayed(sleepTick, 3_000)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        ShotGuard.listener = null; ShotGuard.reset()
        Choreographer.getInstance().removeFrameCallback(this)
        main.removeCallbacksAndMessages(null)
        prefs.unregisterOnSharedPreferenceChangeListener(this)
        runCatching { unregisterReceiver(receiver) }
        if (idleGame != null) saveIdle()
        closeUpgrades()
        runnerView?.let { runCatching { wm.removeView(it) } }; runnerView = null
        idleView?.let { runCatching { wm.removeView(it) } }; idleBtn?.let { runCatching { wm.removeView(it) } }
        tone?.release(); tone = null
        closeSleep(false); closeWheel(); closePanel(); hideZone(); hideSwing(); hideHandle(); removeCard(); hideTorchBtn()
        if (Torch.on.value) Torch.set(this, false)
        pets.forEach { it.remove() }
        pets.clear()
        running.value = false
        instance = null
        super.onDestroy()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        screenAt = 0L      // 旋轉螢幕：重新量大小
        pets.forEach { it.styleBubble() }   // 系統切換深色模式
    }

    override fun onSharedPreferenceChanged(p: SharedPreferences?, key: String?) {
        val old = cfg
        cfg = PetConfig.load(prefs)
        if (cfg.customStamp != old.customStamp) custom = PetPainter.loadCustom(this)
        if (cfg.weather && !old.weather) Weather.refresh(this, force = true)
        syncPets()
        if (cfg.swingPole != old.swingPole || cfg.swingX != old.swingX || cfg.swingRight != old.swingRight || cfg.swingY != old.swingY) main.post { previewSwing() }
        runnerView?.cfg = cfg; idleView?.cfg = cfg
        if (cfg.idleTop != old.idleTop) main.post { layoutIdle() }
        // 設定裡的「掛機打怪」開關
        if (cfg.idleOn != old.idleOn) main.post { if (cfg.idleOn) { if (idleGame == null) startIdle(expand = true) } else stopIdle() }
        // 收起寵物／放出來、把手設定
        if (cfg.stashed != old.stashed || cfg.handleOn != old.handleOn) main.post {
            getSystemService(NotificationManager::class.java).notify(NOTI_ID, buildNotification())
            kick()
        }
        main.post { updateHandle() }
        if (cfg.handleRight != old.handleRight || cfg.handlePos != old.handlePos || cfg.handleSize != old.handleSize || cfg.handleAlpha != old.handleAlpha ||
            (cfg.handleOn && !old.handleOn)) main.post { previewHandle() }
    }

    /** 依設定增減寵物數量、更新大小與透明度 */
    private fun syncPets() {
        // 收起來：寵物都不見，只留側邊的把手
        val want = if (cfg.stashed) 0 else cfg.count
        if (want == 0 && pets.isNotEmpty()) {
            if (wheelPet != null) closeWheel()
            closeSleep(false); hideZone(); swingPet = null; hideSwing()
        }
        while (pets.size > want) pets.removeAt(pets.size - 1).remove()
        while (pets.size < want) pets += Pet(pets.size)
        if (want > 0) removeCard()
        pets.forEach { it.applyConfig(); it.styleBubble() }
    }

    /** 提醒、充電等事件：第一隻寵物醒來、跳起來說話（寵物收起來了就改發通知） */
    fun announce(text: String, cheer: Boolean = true, notifyIfNoPet: Boolean = true) = main.post {
        if (pets.isEmpty()) {
            // 寵物收起來：從把手那邊滑出一張卡（提醒類同時發通知）
            showCard(text, cfg.bubbleSec + 2f)
            if (notifyIfNoPet) Reminders.notifyText(this, text)
            return@post
        }
        // 寵物在戰鬥列裡打怪：先收起來，讓牠回到桌面提醒你
        if (idleGame != null && !idleCollapsed) { idleCollapsed = true; closeUpgrades(); layoutIdle() }
        kick()
        pets.firstOrNull()?.let {
            it.wakeUp()
            it.brain.leaveWall(cfg.gravity)      // 有事要說：先從牆上下來
            if (cheer) it.brain.poke()
            it.say(text, cfg.bubbleSec + 2f)
        }
    }

    private fun checkCountdownToday() {
        val today = LocalDate.now()
        val c = PetData.countdowns.firstOrNull { DateMath.daysLeft(it, today) == 0L } ?: return
        val key = "$today:${c.id}"
        if (PetData.celebrated == key) return
        PetData.celebrated = key; PetData.save(this)
        announce("今天就是「${c.name}」！🎉")
    }

    // ---- 早晚作息 ----
    private fun morningGreeting() {
        if (!cfg.routine || quietNow()) return
        val now = nowMin()
        if (now < cfg.morning || now >= 11 * 60) return
        if (!PetData.once(this, "morning")) return
        val w = if (cfg.weather) Weather.now?.describe()?.let { "\n$it" } ?: "" else ""
        announce("早安！今天也一起加油 ☀️$w")
    }

    private fun routineTick() {
        if (!cfg.routine) return
        val now = nowMin()
        if (!quietNow()) {
            if (now in cfg.lunch until cfg.lunch + 30 && PetData.once(this, "lunch")) announce("中午了，該吃飯囉 🍱 我也餓了～")
            if (now in cfg.dinner until cfg.dinner + 30 && PetData.once(this, "dinner")) announce("晚餐時間到 🍲 吃飽才有力氣！")
        }
        if (nightNow() && now >= cfg.night && PetData.once(this, "night") && !quietNow()) announce("呼啊～好睏…晚安 🌙", cheer = false)
    }

    /** 課表：今天的星期（1 = 週一） */
    private fun weekday() = java.time.LocalDate.now().dayOfWeek.value

    private fun nextClass(): Timetable.Slot? =
        Timetable.next(PetData.courses, cfg.periodTimes(), weekday(), nowMin(), cfg.ttDays, PetData.classOffToday())

    /** 上課前幾分鐘：寵物跳出來說下一節是什麼、在哪間教室 */
    private fun classTick() {
        if (cfg.ttRemind <= 0 || quietNow()) return
        val now = nowMin()
        val s = Timetable.due(PetData.courses, cfg.periodTimes(), weekday(), now, cfg.ttDays, cfg.ttRemind, PetData.classOffToday()) ?: return
        if (PetData.once(this, "class${s.period}")) {
            val hw = HomeworkLogic.classExtra(PetData.homework, s.course.name, LocalDate.now())
            announce(Timetable.line(s, now) + (hw?.let { "\n$it" } ?: ""))
        }
    }

    /** 作業：前一天晚上、當天早上各提醒一次；每天清掉已完成的 */
    private fun homeworkTick() {
        PetData.pruneHomework(this)
        if (quietNow() || PetData.homework.isEmpty()) return
        val now = nowMin()
        val today = LocalDate.now()
        if (cfg.hwEve && now in cfg.hwEveAt until cfg.hwEveAt + 30) HomeworkLogic.eveningLine(PetData.homework, today)?.let {
            if (PetData.once(this, "hwEve")) announce(it)
        }
        if (cfg.hwMorn && now in cfg.hwMornAt until cfg.hwMornAt + 30) HomeworkLogic.morningLine(PetData.homework, today)?.let {
            if (PetData.once(this, "hwMorn")) announce(it)
        }
    }

    /** 報告：交之前 3 天、1 天、當天早上（作業的「早上幾點」）提醒剩幾天、做到哪一步 */
    private fun reportTick() {
        PetData.pruneReports(this)
        if (!cfg.reportRemind || quietNow() || PetData.reports.isEmpty()) return
        val now = nowMin()
        if (now !in cfg.hwMornAt until cfg.hwMornAt + 30) return
        val lines = ReportLogic.morningLines(PetData.reports.toList(), LocalDate.now()).ifEmpty { return }
        if (PetData.once(this, "report")) announce(lines.joinToString("\n"))
    }

    // ---- 螢幕範圍 ----
    private var screenCache = Pair(1f, 1f)
    private var screenAt = 0L

    /** 螢幕大小：最多每半秒量一次（旋轉時馬上重量） */
    private fun screenSize(): Pair<Float, Float> {
        val now = System.nanoTime()
        if (screenAt == 0L || now - screenAt > 500_000_000L) { screenCache = measureScreen(); screenAt = now }
        return screenCache
    }

    private fun measureScreen(): Pair<Float, Float> {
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

    private fun params(): PetBrain.Params {
        val quiet = quietNow()
        return PetBrain.Params(
            speed = cfg.speed * density,
            activity = cfg.activity / 100f,
            gravity = cfg.gravity,
            sleepy = cfg.sleepy,
            chatty = cfg.chatty && !quiet,
            g = 1100f * density,
            tired = cfg.battery && batteryLow,
            sleepAfter = cfg.sleepAfter.toFloat(),
            sleepLen = cfg.sleepLen.toFloat(),
            night = nightNow(),
            chatRate = listOf(0.4f, 1f, 2.2f)[cfg.chatFreq.coerceIn(0, 2)],
            climb = cfg.climb && wheel == null,
            climbChance = listOf(0.2f, 0.45f, 0.8f)[cfg.climbFreq.coerceIn(0, 2)],
            struggle = cfg.struggle,
            chute = cfg.chute,
            unit = density,
            topY = screenSize().second * 0.12f,
        )
    }

    /** 依照資料決定配件與狀態 */
    private fun deco(): Deco {
        val w = if (cfg.weather) Weather.now else null
        var board: String? = null
        var boardColor = Color.WHITE
        PetData.notes.find { it.id == PetData.pinnedNote }?.let { board = it.text; boardColor = 0xFFFFF59D.toInt() }
        if (board == null && cfg.ttBoard) nextClass()?.let { board = "下一節 ${it.course.name}"; boardColor = 0xFFD6EAFF.toInt() }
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
            music = if (musicOn) cfg.musicAmount.coerceIn(0, 2) + 1 else 0,
        )
    }

    // ---- 畫面更新節奏（省電） ----
    private var frameQueued = false
    private var screenOn = true
    private val frameRunnable = Runnable { postFrame() }

    private fun postFrame() {
        if (frameQueued || !running.value || !screenOn) return
        frameQueued = true
        Choreographer.getInstance().postFrameCallback(this)
    }

    /** 有事發生（摸到寵物、提醒）：不等休息節奏，下一幀馬上更新 */
    fun kick() { main.removeCallbacks(frameRunnable); postFrame() }

    override fun doFrame(frameTimeNanos: Long) {
        frameQueued = false
        // 休息時一幀之間可能隔 0.1 秒，最多算 0.15 秒，避免卡住後一口氣跳太遠
        val dt = if (lastFrameNs == 0L) 0.016f else ((frameTimeNanos - lastFrameNs) / 1e9f).coerceIn(0f, 0.15f)
        lastFrameNs = frameTimeNanos
        val (sw, floor) = screenSize()
        val p = params()

        // 全螢幕（影片、遊戲）或播跑馬燈時整個躲起來，結束後從邊緣走回來
        val fullscreen = (cfg.fullscreenHide && KeyboardWatcher.fullscreen) || MarqueeActivity.showing
        val fsOnly = fullscreen && wheel == null && panel == null && sleepView == null
        // 玩小遊戲時：桌面上的寵物跑進遊戲裡
        val idleShowing = idleGame != null && !idleCollapsed && !fullscreen && KeyboardWatcher.keyboardTop <= 0
        idleVisibility(idleShowing, fullscreen)
        handle?.let { h -> val v = if (fsOnly) View.GONE else View.VISIBLE; if (h.visibility != v) h.visibility = v }
        val fs = fsOnly || ((runnerView != null || idleShowing) && sleepView == null)
        gamesTick(dt)
        if (fs != hiddenForFullscreen) {
            hiddenForFullscreen = fs
            swingView?.visibility = if (fs) View.GONE else View.VISIBLE
            pets.forEachIndexed { i, pet ->
                pet.setShown(!fs)
                if (!fs && pet.brain.state != PetState.STANDBY) {
                    pet.brain.enterFrom(if (i % 2 == 0) 1 else -1, sw, p)
                }
            }
        }
        if (!fs) {
            val d = deco()
            val kb = if (cfg.typingDodge && wheel == null) KeyboardWatcher.keyboardTop else -1
            swingTick(pets.firstOrNull()?.clock ?: 0f)
            pets.forEachIndexed { i, pet -> pet.update(dt, sw, floor, p, d, kb, i) }
            torchTick()
        }
        if (!running.value) return
        val busy = wheel != null || panel != null || sleepView != null ||
            pets.any { it.brain.state == PetState.DRAGGED || PetPainter.animated(cfg, custom, it.brain.pose(), it.deco) }
        val fx = pets.any { it.deco.music > 0 } || swingView?.anyAnimated() == true
        var wait = Pacing.delayMs(pets.map { it.brain.state }, swingPet != null, busy, fs, fx)
        if (runnerView != null) wait = 0L
        else if (idleShowing) wait = minOf(wait, Pacing.FX_MS)
        else if (pets.isEmpty()) wait = Pacing.HIDDEN_MS   // 寵物收起來：只要偶爾看一下全螢幕

        if (wait <= 0L) postFrame() else main.postDelayed(frameRunnable, wait)
    }

    // ================= 一隻寵物：本體視窗 + 對話泡泡視窗 =================
    private inner class Pet(index: Int) {
        val brain = PetBrain(Random(System.nanoTime() + index))
        val view = PetView(this)
        val lp = overlayParams(touchable = true)
        val bubble = TextView(this@PetService).apply {
            val pad = (8 * density).toInt()
            setPadding(pad, pad / 2, pad, pad / 2)
            visibility = View.GONE
        }
        val bubbleLp = overlayParams(touchable = false).apply {
            width = WindowManager.LayoutParams.WRAP_CONTENT; height = WindowManager.LayoutParams.WRAP_CONTENT
        }
        var bubbleUntil = 0f
        var clock = 0f
        /** 手電筒在這隻手上打開的時間（clock） */
        var torchAt = -99f
        var lastTouch = 0f
        var deco = Deco()
        var scale = 1f
        private var passThrough = false
        private var lastState = brain.state
        /** 上一次畫的內容；一樣就不重畫 */
        private var drawn: Any? = null
        private var bubbleW = 0; private var bubbleH = 0

        init {
            val (sw, _) = screenSize()
            brain.x = Random.nextFloat() * (sw * 0.8f)
            brain.y = 0f
            wm.addView(view, lp)
            wm.addView(bubble, bubbleLp)
        }

        fun styleBubble() {
            val dk = dark()
            bubble.setTextColor(if (dk) 0xFFEDE6E1.toInt() else Color.BLACK)
            bubble.textSize = cfg.bubbleSize.toFloat()
            bubble.background = GradientDrawable().apply {
                setColor(if (dk) 0xFF2B2622.toInt() else Color.WHITE)
                cornerRadius = 12 * density
                setStroke((1 * density).toInt(), if (dk) 0xFF6D625A.toInt() else 0xFF999999.toInt())
            }
            bubbleW = 0      // 字變大小：下次重新量
        }

        fun applyConfig() {
            val (w, h) = PetPainter.boxSize(cfg, density, scale)
            brain.w = w.toFloat(); brain.h = h.toFloat()
            lp.width = w; lp.height = h
            view.alpha = when {
                brain.state == PetState.STANDBY -> cfg.standbyAlpha / 100f
                scale < 1f -> (cfg.alpha / 100f) * 0.85f
                else -> cfg.alpha / 100f
            }
            updatePass()
            safeUpdate(view, lp)
            drawn = null
            view.invalidate()
        }

        /** 打字時點擊穿透：視窗不接收觸控，點到的是底下的 App。回傳是否有改變 */
        fun updatePass(): Boolean {
            val pass = brain.state == PetState.TYPING && cfg.typePass
            if (pass == passThrough) return false
            passThrough = pass
            lp.flags = if (pass) lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            else lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            return true
        }

        fun setShown(shown: Boolean) {
            view.visibility = if (shown) View.VISIBLE else View.GONE
            if (!shown) bubble.visibility = View.GONE
        }

        fun say(text: String, seconds: Float = cfg.bubbleSec.toFloat()) {
            if (bubble.text.toString() != text || bubbleW == 0) {
                bubble.text = text
                bubble.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
                bubbleW = bubble.measuredWidth; bubbleH = bubble.measuredHeight
            }
            bubble.visibility = View.VISIBLE
            bubbleUntil = clock + seconds
        }

        fun touched() { lastTouch = clock }

        /** 待機：開著鞦韆就跳上去坐好，不然原地待機 */
        fun standby() {
            bubble.visibility = View.GONE
            if (cfg.swing && swingPet == null && brain.state != PetState.STANDBY && this !== sleepPet) { goSwing(this); return }
            brain.standby(); applyConfig()
        }

        /** 改大小，中心點不動 */
        fun resize(s: Float) {
            if (s == scale) return
            val cx = brain.x + brain.w / 2; val cy = brain.y + brain.h / 2
            scale = s
            applyConfig()
            brain.x = cx - brain.w / 2; brain.y = cy - brain.h / 2
        }


        /** 坐上鞦韆：待機、半透明，等手指放開後再把自己拉到鞦韆前面 */
        fun perch() {
            brain.perch(brain.x, brain.y)
            bubble.visibility = View.GONE
            applyConfig()
            main.post { bringToFront() }
        }

        /** 從待機中叫出來 */
        fun wakeUp() {
            val (sw, _) = screenSize()
            when (brain.state) {
                PetState.STANDBY -> { brain.wake(); applyConfig() }
                else -> Unit
            }
            touched()
        }

        /** 自言自語：依狀態挑一句 */
        fun chatter(): String? {
            val moods = buildList {
                if (cfg.battery && batteryLow) add("好累…快沒電了 🪫")
                if (deco.thirsty) add("口渴…該喝水了 💧")
                if (cfg.hungry && PetData.hungry()) add("肚子餓了… 🍤")
                if (cfg.weather) Weather.now?.let { if (it.rain) add("外面在下雨耶 ☔"); if (it.hot) add("好熱喔… 🥵") }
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

        /** 執行手勢對應的動作 */
        fun perform(a: GestureAction) {
            touched()
            when (a) {
                GestureAction.TALK -> { brain.poke(); PetData.poked(this@PetService); say(tapLine()) }
                GestureAction.MENU -> openWheel(this)
                GestureAction.DECIDE -> {
                    val r = PetData.drawFromCurrent(this@PetService)
                    brain.poke(); say(if (r != null) "就決定是…$r！" else "清單是空的耶")
                }
                GestureAction.WATER -> {
                    PetData.drink(this@PetService, 1); brain.poke()
                    say("咕嚕咕嚕～今天第 ${PetData.waterCups} 杯 💧")
                }
                GestureAction.WEATHER -> say(if (!cfg.weather) "到設定打開天氣，我就能告訴你喔" else Weather.now?.describe() ?: "還在查天氣，等我一下…")
                GestureAction.NOTE -> say(PetData.notes.find { it.id == PetData.pinnedNote }?.let { "📝 ${it.text}" } ?: "現在沒有便利貼喔")
                GestureAction.STANDBY -> standby()
                GestureAction.NONE -> Unit
            }
        }

        fun update(dt: Float, sw: Float, floor: Float, p: PetBrain.Params, d: Deco, kbTop: Int, index: Int) {
            clock += dt
            val st = brain.state

            // ---- 閒置太久自動待機 ----
            if (cfg.autoStandby > 0 && clock - lastTouch > cfg.autoStandby * 60f &&
                (st == PetState.IDLE || st == PetState.SLEEP || st == PetState.WALK)) standby()

            // ---- 打字避讓 ----
            val alerting = this === sleepPet
            val wantType = kbTop > 0 && st != PetState.DRAGGED && st != PetState.STANDBY && st != PetState.LEAP && !alerting
            val wantScale = when {
                alerting -> 1f + (Math.round(brain.leapProgress * 10f) / 10f)   // 跳到中間的途中慢慢變大到兩倍
                wantType -> cfg.kbScale / 100f
                else -> 1f
            }
            resize(wantScale)
            if (wantType) {
                val gap = 4 * density
                val tx = if (cfg.kbRight) sw - (index + 1) * (brain.w + gap) else gap + index * (brain.w + gap)
                val ty = kbTop - 64 * density - brain.h      // 讓開輸入列
                if (brain.state == PetState.TYPING) brain.moveTypingSpot(tx, ty) else brain.startTyping(tx, ty)
                val rate = KeyboardWatcher.typingRate()
                brain.typingInterval = when {
                    rate > 0f && cfg.typeAnim -> (0.35f / (1f + rate * 0.5f)).coerceIn(0.06f, 0.3f)
                    rate > 0f || !cfg.thinkAnim -> 1e6f      // 不播動畫：停在打字姿勢
                    else -> 0f                               // 沒在打字：思考
                }
            } else if (brain.state == PetState.TYPING) brain.stopTyping(cfg.gravity, cfg.chute)

            brain.tick(dt, sw, floor, p)
            val ns = brain.state
            if (ns != lastState) {
                val was = lastState; lastState = ns
                if (ns == PetState.STANDBY || was == PetState.STANDBY) applyConfig()   // 透明度、穿透
                if (was == PetState.LEAP && brain.onSwing) main.post { bringToFront() }  // 坐到鞦韆前面
            }
            val passChanged = updatePass()
            val holding = this === torchHolder && Torch.on.value
            val tt = clock - torchAt
            deco = d.copy(
                thought = brain.thoughtDots(), tilt = brain.tilt, torch = holding,
                torchT = if (holding && tt < PetPainter.TORCH_ANIM) tt else 99f,   // 開燈動畫播完就固定
                shake = brain.shaking, swirl = brain.swirl,
                swing = if (brain.onSwing) swingView?.angle ?: 0f else Float.NaN,
                music = if (brain.state == PetState.TYPING || brain.state == PetState.DRAGGED) 0 else d.music,
            )
            brain.chuteSay = 0   // 開傘、降落用動畫表示，不說話
            if (brain.talkRequest) {
                brain.talkRequest = false
                if (brain.state != PetState.STANDBY) chatter()?.let { say(it) }
            }

            // 位置沒變就不通知系統、畫面沒變就不重畫
            val nx = brain.x.toInt(); val ny = (brain.y - brain.hop).toInt()
            if (nx != lp.x || ny != lp.y || passChanged) { lp.x = nx; lp.y = ny; safeUpdate(view, lp) }
            val pose = brain.pose()
            val key = listOf(pose, brain.facing, deco, lp.width, lp.height)
            if (key != drawn || PetPainter.animated(cfg, custom, pose, deco) || deco.music > 0) { drawn = key; view.invalidate() }

            // 睡覺時一直冒 Zzz（待機時安安靜靜）
            if (brain.state == PetState.SLEEP && !quietNow()) {
                val z = "Z".repeat(1 + (clock * 1.5f).toInt() % 3) + "z…"
                if (bubble.visibility != View.VISIBLE || bubble.text.startsWith("Z")) say(z, 0.3f)
            }
            if (bubble.visibility == View.VISIBLE) {
                if (clock > bubbleUntil || brain.state == PetState.STANDBY) bubble.visibility = View.GONE
                else {
                    if (bubbleW == 0) {
                        bubble.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
                        bubbleW = bubble.measuredWidth; bubbleH = bubble.measuredHeight
                    }
                    val head = if (deco.board != null || deco.hat.isNotEmpty() || deco.umbrella || deco.thought > 0) 0f
                    else PetPainter.HEADROOM * PetPainter.unitPx(cfg, density, scale)
                    val bx = (brain.x + brain.w / 2 - bubbleW / 2).toInt().coerceIn(0, (sw - bubbleW).toInt().coerceAtLeast(0))
                    val by = (lp.y + head - bubbleH - 2 * density).toInt().coerceAtLeast(0)
                    if (bx != bubbleLp.x || by != bubbleLp.y) { bubbleLp.x = bx; bubbleLp.y = by; safeUpdate(bubble, bubbleLp) }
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
    private val zoneR get() = cfg.zoneSize * density

    private fun zoneCenter(): Pair<Float, Float> {
        val (sw, floor) = screenSize()
        val x = if (cfg.zoneRight) sw - zoneR * 0.5f else zoneR * 0.5f
        return Pair(x, (floor * cfg.zonePos / 100f).coerceIn(zoneR, floor - zoneR))
    }

    private fun showZone() {
        if (zone != null) return
        val (cx, cy) = zoneCenter()
        val z = ZoneView(this, density, cfg.zoneRight)
        val lp = overlayParams(touchable = false).apply {
            width = (zoneR * 1.5f).toInt(); height = (zoneR * 2).toInt()
            x = (if (cfg.zoneRight) cx - zoneR else 0f).toInt(); y = (cy - zoneR).toInt()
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

    // ================= 輪盤把手（寵物收起來時露在側邊） =================
    private var handle: HandleView? = null
    private var handleLp: WindowManager.LayoutParams? = null
    private var handlePreviewUntil = 0L
    private val handleR get() = cfg.handleRadius() * density
    /** 露出來的寬度：大約 1/3 個圓 */
    private val handleShow get() = handleR * 0.75f
    private var handleDragY = -1f

    /** 把手圓心（螢幕座標，圓心在螢幕外面） */
    private fun handleCenter(): Pair<Float, Float> {
        val (sw, floor) = screenSize()
        val r = handleR
        val x = if (cfg.handleRight) sw - handleShow + r else handleShow - r
        val y = if (handleDragY >= 0f) handleDragY else floor * cfg.handlePos / 100f
        return Pair(x, y.coerceIn(r, floor - r))
    }

    private fun updateHandle() {
        if (!running.value) return
        val want = cfg.handleOn && (cfg.stashed || android.os.SystemClock.uptimeMillis() < handlePreviewUntil)
        if (!want) { hideHandle(); return }
        val h = handle ?: HandleView(this, density).also { v ->
            v.setOnTouchListener { _, e -> handleTouch(v, e); true }
        }
        h.right = cfg.handleRight
        h.alpha = cfg.handleOpacity()
        h.hot = android.os.SystemClock.uptimeMillis() < handlePreviewUntil
        val lp = handleLp ?: overlayParams(touchable = true)
        layoutHandle(lp)
        if (handle == null) { wm.addView(h, lp); handle = h; handleLp = lp } else safeUpdate(h, lp)
    }

    private fun layoutHandle(lp: WindowManager.LayoutParams) {
        val (sw, _) = screenSize()
        val (_, cy) = handleCenter()
        lp.width = handleShow.toInt(); lp.height = (handleR * 2).toInt()
        lp.x = (if (cfg.handleRight) sw - handleShow else 0f).toInt()
        lp.y = (cy - handleR).toInt()
    }

    private fun hideHandle() { handle?.let { runCatching { wm.removeView(it) } }; handle = null; handleLp = null }

    private val endPreview = Runnable { handlePreviewUntil = 0L; updateHandle() }
    /** 改了把手設定：亮 3 秒給你看位置 */
    private fun previewHandle() {
        if (!cfg.handleOn) return
        handlePreviewUntil = android.os.SystemClock.uptimeMillis() + 3_000
        updateHandle()
        main.removeCallbacks(endPreview); main.postDelayed(endPreview, 3_050)
    }

    private var hDownX = 0f; private var hDownY = 0f
    private var hMoved = false; private var hLong = false
    private val hLongPress = Runnable {
        hLong = true
        handle?.let { it.hot = true; it.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) }
    }

    /** 按住往內滑：輪盤展開，滑到功能放開；點一下：輪盤停著讓你點；長按：上下拖改位置 */
    private fun handleTouch(v: HandleView, e: MotionEvent) {
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                hDownX = e.rawX; hDownY = e.rawY; hMoved = false; hLong = false
                main.postDelayed(hLongPress, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> when {
                hLong -> {
                    handleDragY = e.rawY
                    handleLp?.let { layoutHandle(it); safeUpdate(v, it) }
                }
                wheelLive && wheelPet == null -> if (wheelHoverAt(e.rawX, e.rawY)) v.performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                !hMoved && (abs(e.rawX - hDownX) > slop || abs(e.rawY - hDownY) > slop) -> {
                    hMoved = true
                    main.removeCallbacks(hLongPress)
                    v.hot = true
                    openWheel(null, live = true)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                main.removeCallbacks(hLongPress)
                v.hot = false
                if (hLong) {
                    val (_, floor) = screenSize()
                    val pos = (handleDragY / floor * 100f).toInt().coerceIn(10, 90)
                    handleDragY = -1f
                    if (pos != cfg.handlePos) cfg.copy(handlePos = pos).save(prefs) else updateHandle()
                } else if (wheelLive && wheelPet == null) {
                    if (e.actionMasked == MotionEvent.ACTION_UP) finishLiveWheel() else closeWheel()
                } else if (e.actionMasked == MotionEvent.ACTION_UP && !hMoved) {
                    if (wheel != null) closeWheel() else openWheel(null)
                }
            }
        }
    }

    private fun toast(text: String) = main.post { android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show() }

    // ================= 說話卡（寵物收起來時代替對話泡泡） =================
    private var card: TextView? = null
    private val hideCard = Runnable { removeCard() }

    /** 從把手那一側滑出一張卡，停留 seconds 秒，點一下收掉 */
    private fun showCard(text: String, seconds: Float) = main.post {
        removeCard()
        val (_, floor) = screenSize()
        val right = cfg.handleRight
        val tv = TextView(this).apply {
            this.text = text
            textSize = 15f
            setTextColor(if (dark()) 0xFFEDE6E1.toInt() else 0xFF222222.toInt())
            maxWidth = (240 * density).toInt()
            val pad = (12 * density).toInt(); setPadding(pad, pad * 2 / 3, pad, pad * 2 / 3)
            // 像素風：米白底、深咖啡粗框、右下方塊陰影
            val ink = if (dark()) 0xFFF1E3D3.toInt() else 0xFF3B2A20.toInt()
            val sh = (4 * density).toInt()
            background = android.graphics.drawable.LayerDrawable(arrayOf(
                android.graphics.drawable.ColorDrawable(ink),
                android.graphics.drawable.GradientDrawable().apply {
                    setColor(if (dark()) 0xFF2B2420.toInt() else 0xFFFFF8E7.toInt())
                    setStroke((3 * density).toInt(), ink)
                },
            )).apply { setLayerInset(0, sh, sh, 0, 0); setLayerInset(1, 0, 0, sh, sh) }
            setPadding(paddingLeft, paddingTop, paddingRight + sh, paddingBottom + sh)
            setOnClickListener { removeCard() }
        }
        val gap = (if (cfg.handleOn) handleShow else 0f) + 8 * density
        val (_, hy) = handleCenter()
        val lp = overlayParams(touchable = true).apply {
            width = WindowManager.LayoutParams.WRAP_CONTENT; height = WindowManager.LayoutParams.WRAP_CONTENT
            gravity = Gravity.TOP or (if (right) Gravity.END else Gravity.START)
            x = gap.toInt(); y = (hy - 24 * density).coerceIn(24 * density, floor - 120 * density).toInt()
        }
        wm.addView(tv, lp)
        tv.alpha = 0f; tv.translationX = (if (right) 40f else -40f) * density
        tv.animate().alpha(1f).translationX(0f).setDuration(220).start()
        card = tv
        main.postDelayed(hideCard, (seconds * 1000).toLong())
    }

    private fun removeCard() {
        main.removeCallbacks(hideCard)
        card?.let { runCatching { wm.removeView(it) } }; card = null
    }

    // ================= 鞦韆（拖曳時出現在右上角） =================
    private var swingView: SwingView? = null
    private var swingLp: WindowManager.LayoutParams? = null
    /** 坐在鞦韆上的那隻 */
    private var swingPet: Pet? = null

    /** 鞦韆的位置：吊點 x、y、繩長、木板寬（依設定：從上面吊或側邊棍子） */
    private fun swingGeom(pet: Pet): SwingGeo {
        val (sw, sh) = screenSize()
        return SwingPlace.of(cfg, sw, sh, pet.brain.w, pet.brain.h, density)
    }

    private fun showSwing(pet: Pet) {
        if (swingView != null) return
        val g = swingGeom(pet)
        val v = SwingView(this, density, g.ropeLen, g.seatW)
        val lp = overlayParams(touchable = false)
        swingLayout(pet, v, lp)
        wm.addView(v, lp)
        swingView = v; swingLp = lp
        v.visibility = if (hiddenForFullscreen) View.GONE else View.VISIBLE
    }

    /** 鞦韆視窗的大小和位置：掛了卡片就變長，靠螢幕右邊時往左縮 */
    private fun swingLayout(pet: Pet, v: SwingView, lp: WindowManager.LayoutParams) {
        val g = swingGeom(pet)
        val (sw, _) = screenSize()
        val h = g.ropeLen + 10 * density + SwingView.cardsHeight(v.cards.size) * density
        val inner = if (v.cards.isEmpty()) g.seatW else maxOf(g.seatW, (SwingView.CARD_W + 12) * density)
        var w = (inner + 2 * h * 0.14f + 24 * density).coerceAtMost(sw)
        var x = (g.cx - w / 2f).coerceIn(0f, (sw - w).coerceAtLeast(0f))
        // 側邊棍子：視窗一路延伸到螢幕邊緣，才畫得到整根棍子
        if (g.pole > 0) { w = sw - x }
        if (g.pole < 0) { w = (x + w).coerceAtLeast(g.cx + g.seatW / 2 + 12 * density); x = 0f }
        lp.width = w.toInt(); lp.height = h.toInt()
        lp.x = x.toInt(); lp.y = g.top.toInt()
        v.ropeLen = g.ropeLen; v.seatW = g.seatW
        v.pivot = g.cx - lp.x; v.pole = g.pole
    }

    private var cardsAt = -99f

    /** 坐在鞦韆上：每 2 秒更新一次掛著的提醒卡 */
    private fun refreshCards(pet: Pet, v: SwingView, clock: Float) {
        v.t = clock
        if (clock - cardsAt < 2f && clock >= cardsAt) return
        cardsAt = clock
        val now = java.time.LocalDateTime.now()
        val nowMs = System.currentTimeMillis()
        val nm = now.hour * 60 + now.minute
        v.nowMin = nm
        val cards = if (!cfg.swingCards || !pet.brain.onSwing) emptyList() else {
            val midnight = now.toLocalDate().plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            val rs = PetData.reminders.mapNotNull { r -> (DateMath.nextFire(r, nowMs) ?: r.at).let { t -> t to r.text } }
            SwingCards.build(nextClass(), rs, nowMs, midnight, nm, HomeworkLogic.dueOn(PetData.dueThings(), now.toLocalDate()).map { it.label() })
        }
        if (cards != v.cards) {
            v.cards = cards
            val lp = swingLp ?: return
            swingLayout(pet, v, lp); safeUpdate(v, lp)
        }
    }

    private fun hideSwing() { swingView?.let { runCatching { wm.removeView(it) } }; swingView = null; swingLp = null }

    /** 拖著的寵物有沒有對到鞦韆的木板 */
    private fun onSwingSeat(pet: Pet): Boolean {
        if (swingView == null) return false
        val g = swingGeom(pet)
        val b = pet.brain
        val px = b.x + b.w / 2; val bottom = b.y + b.h
        return abs(px - g.cx) < g.seatW * 0.6f && abs(bottom - (g.top + g.ropeLen)) < b.h * 0.6f
    }

    /** 每幀：鞦韆輕輕擺，坐在上面的寵物跟著擺 */
    private fun swingTick(clock: Float) {
        val pet = swingPet ?: return
        if (pet !in pets || (!pet.brain.onSwing && !pet.brain.leapingToSwing)) {   // 被叫醒了：鞦韆收起來
            swingPet = null; pet.deco = pet.deco.copy(swing = Float.NaN); hideSwing(); return
        }
        val v = swingView ?: return
        refreshCards(pet, v, clock)
        val a = sin(clock * 1.7f) * 7f
        v.angle = a
        val g = swingGeom(pet)
        val rad = Math.toRadians(a.toDouble())
        val sx = g.cx - g.ropeLen * sin(rad).toFloat()
        val sy = g.top + g.ropeLen * kotlin.math.cos(rad).toFloat()
        val b = pet.brain
        if (b.leapingToSwing) b.retarget(sx, sy - b.h * 0.98f + b.h / 2) else b.swingTo(sx - b.w / 2, sy - b.h * 0.98f)
    }

    /** 休眠：鞦韆垂下來，寵物跳上去 */
    private fun goSwing(pet: Pet) {
        showSwing(pet)
        swingPet = pet
        val g = swingGeom(pet)
        pet.brain.leapTo(g.cx, g.top + g.ropeLen - pet.brain.h * 0.98f + pet.brain.h / 2, PetBrain.LEAP_PERCH, 0.9f)
    }

    private fun onDragStart(pet: Pet) {
        // 從鞦韆上拖下來：鞦韆留著，想放回去也可以
        if (swingPet === pet) {
            swingPet = null
            swingView?.let { v -> v.angle = 0f; v.cards = emptyList(); swingLp?.let { swingLayout(pet, v, it); safeUpdate(v, it) } }
        }
        if (cfg.menuItems().isNotEmpty()) showZone()
        if (cfg.swing && swingPet == null) showSwing(pet)
    }
    /** 拖著碰到圓圈：輪盤立刻展開，手指不放開滑過去選 */
    private fun onDragMove(pet: Pet) {
        val hot = inZone(pet)
        zone?.hot = hot
        if (hot && zone != null && wheel == null) { hideZone(); hideSwing(); openWheel(pet, live = true); return }
        if (swingPet == null) swingView?.hot = onSwingSeat(pet)
    }
    /** 放手：放在鞦韆上就坐上去休息，回傳 true */
    private fun onDragEnd(pet: Pet): Boolean {
        hideZone()
        val sit = swingPet == null && onSwingSeat(pet)
        if (sit) {
            swingView?.hot = false
            swingPet = pet
            pet.perch()
            swingTick(pet.clock)
        } else if (swingPet == null) hideSwing()
        return sit
    }

    // ================= 功能輪盤 =================
    private var wheel: View? = null
    private var wheelOwner: OverlayOwner? = null
    private var wheelPet: Pet? = null
    /** 拖曳中打開的輪盤：手指還按著，放開時才決定選哪個 */
    private var wheelLive = false
    private val wheelHover = mutableStateOf(-1)
    /** 滑過「課表」：預覽今天的課；✏️ 編輯小按鈕 */
    private val wheelPeek = mutableStateOf(false)
    private val wheelEdit = mutableStateOf(false)
    private var wheelItems: List<MenuItem> = emptyList()
    private var wheelCx = 0f; private var wheelCy = 0f; private var wheelFanLeft = true

    /** 手指移到 (rawX, rawY)：更新指到的那顆，回傳是否換了一顆 */
    private fun wheelHoverAt(rawX: Float, rawY: Float): Boolean {
        val fx = (rawX - wheelCx) / density; val fy = (rawY - wheelCy) / density
        val ti = wheelItems.indexOf(MenuItem.TIMETABLE)
        // 課表預覽開著時，內側的 ✏️ 也能選
        val i = if (wheelEdit.value && WheelSideLogic.onEdit(fx, fy, ti, wheelItems.size, wheelFanLeft)) WheelSideLogic.EDIT
            else wheelHit(fx, fy, wheelItems.size, wheelFanLeft, cfg.wheelHit)
        if (ti >= 0) {
            if (i == ti || i == WheelSideLogic.EDIT) { main.removeCallbacks(endPeek); wheelPeek.value = cfg.ttPeek; wheelEdit.value = cfg.ttEditBtn }
            else if ((wheelPeek.value || wheelEdit.value) && (wheelHover.value == ti || wheelHover.value == WheelSideLogic.EDIT)) {
                // 離開課表：預覽再留幾秒
                main.removeCallbacks(endPeek); main.postDelayed(endPeek, cfg.ttPeekSec.coerceIn(1, 5) * 1000L)
            }
        }
        if (i == wheelHover.value) return false
        wheelHover.value = i
        return i >= 0 || i == WheelSideLogic.EDIT
    }

    private val endPeek = Runnable { wheelPeek.value = false; if (wheelLive) wheelEdit.value = false }

    /** 拖曳中的輪盤放開：在某顆上就打開它，空白處什麼都不做 */
    private fun finishLiveWheel() {
        val h = wheelHover.value
        val item = wheelItems.getOrNull(h)
        val who = wheelPet
        closeWheel()
        if (h == WheelSideLogic.EDIT) openPanel(MenuItem.TIMETABLE, ttEdit = true)
        else if (item != null) pick(item, who)
    }

    private fun pick(item: MenuItem, who: Pet? = null) {
        when (item) {
            MenuItem.TORCH -> setTorch(!Torch.on.value, who)
            else -> openPanel(item)
        }
    }

    /** 輪盤旁邊的重點卡內容 */
    private fun glanceNow(): Glance? {
        if (!cfg.wheelGlance) return null
        val now = java.time.LocalDateTime.now()
        val nowMs = System.currentTimeMillis()
        val midnight = now.toLocalDate().plusDays(1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val rs = PetData.reminders.map { r -> (DateMath.nextFire(r, nowMs) ?: r.at) to r.text }
        return WheelSideLogic.glance(PetData.notes, PetData.pinnedNote, rs, PetData.homework, now.toLocalDate(), nowMs, midnight, PetData.reports, PetData.countdowns)
    }

    /** pet = null：從側邊把手打開（寵物收起來時） */
    private fun openWheel(pet: Pet?, live: Boolean = false) {
        closeWheel()
        val items = cfg.menuItems().filter { pet != null || !it.needsPet }
        if (items.isEmpty()) { if (pet != null) pet.say("輪盤是空的，到設定裡挑幾個功能吧") else toast("輪盤是空的，到設定裡挑幾個功能吧"); return }
        val (sw, floor) = screenSize()
        // 項目多時輪盤比較大：圓圈太靠上或靠下就往中間挪，整圈都要在畫面裡
        val reach = (wheelRadius(items.size).value + 44f) * density
        fun fit(y: Float) = if (floor > reach * 2 + 24 * density) y.coerceIn(reach + 24 * density, floor - reach) else floor / 2
        val pcx: Float; val pcy: Float; val fanLeft: Boolean
        if (pet != null) {
            val b = pet.brain
            b.startDrag()
            // 不管是丟進圓圈還是雙擊，都跳到選單區圓圈的位置再展開，整圈都在畫面裡
            val (cx, zy) = zoneCenter()
            b.dragTo(if (cfg.zoneRight) cx - b.w * 0.75f else cx - b.w * 0.25f, fit(zy) - b.h * 0.6f)
            pcx = (b.x + b.w / 2) / density
            pcy = (b.y + b.h * 0.6f) / density
            fanLeft = b.x + b.w / 2 > sw / 2
        } else {
            // 從把手打開：跟寵物拖進圓圈時同一個位置（離邊緣一樣遠），高度跟著把手
            val (_, hy) = handleCenter()
            val pw = PetPainter.boxSize(cfg, density).first.toFloat()
            pcx = (if (cfg.handleRight) sw - zoneR * 0.5f - pw * 0.25f else zoneR * 0.5f + pw * 0.25f) / density
            pcy = fit(hy) / density; fanLeft = cfg.handleRight
        }
        val owner = OverlayOwner()
        wheelItems = items; wheelFanLeft = fanLeft; wheelLive = live
        wheelCx = pcx * density; wheelCy = pcy * density
        wheelHover.value = -1
        wheelPeek.value = false
        wheelEdit.value = !live && cfg.ttEditBtn   // 點選模式：✏️ 一直在（設定可關）
        val glance = glanceNow()
        val dk = dark()
        val v = owner.composeView(this) {
            PetTheme(dk) {
                Box(Modifier.fillMaxSize()) {
                    Wheel(items, pcx.dp, pcy.dp, onPick = { item -> val who = wheelPet; closeWheel(); pick(item, who) }, onClose = { closeWheel() },
                        dark = dk, fanLeft = fanLeft, hover = wheelHover.value)
                    WheelSide(
                        items, pcx.dp, pcy.dp, fanLeft, wheelHover.value, dk, glance, wheelPeek.value, wheelEdit.value, weekday(), nowMin(),
                        onGlance = { tab -> closeWheel(); openPanel(MenuItem.MEMO, tab = tab) },
                        onEdit = { closeWheel(); openPanel(MenuItem.TIMETABLE, ttEdit = true) },
                        scale = cfg.glanceScale / 100f,
                        // 用點的打開才能拖 ◢ 調大小（滑選時手指正在選功能）
                        onScale = if (live) null else { v -> cfg.copy(glanceScale = Math.round(v * 100).coerceIn(80, 150)).save(prefs) },
                    )
                }
            }
        }
        // 輪盤視窗一律可觸控：Android 12 以後「不接收觸控」的懸浮視窗會被系統壓成 80% 不透明，整個輪盤會透出後面的字。
        // 滑過去選的時候手指從寵物（或把手）視窗按下去，整個手勢都還是送到那個視窗，不會被輪盤搶走。
        val lp = overlayParams(touchable = true).apply {
            width = WindowManager.LayoutParams.MATCH_PARENT; height = WindowManager.LayoutParams.MATCH_PARENT
        }
        wm.addView(v, lp)
        wheel = v; wheelOwner = owner; wheelPet = pet
        if (!live) pet?.bringToFront()   // 手指還按著時不能重新加視窗，不然會斷掉
    }

    private fun closeWheel() {
        wheel?.let { runCatching { wm.removeView(it) } }
        wheelOwner?.destroy()
        wheelPet?.brain?.release(0f, 0f)
        wheel = null; wheelOwner = null; wheelPet = null; wheelLive = false; wheelHover.value = -1
        main.removeCallbacks(endPeek); wheelPeek.value = false; wheelEdit.value = false
    }

    // ================= 功能面板 =================
    private var panel: View? = null
    private var panelOwner: OverlayOwner? = null
    private var panelLp: WindowManager.LayoutParams? = null

    private fun openPanel(item: MenuItem, tab: Int = MemoTabs.HOMEWORK, ttEdit: Boolean = false) {
        closePanel()
        if (item == MenuItem.MEMO) PetData.memoTab = tab
        val owner = OverlayOwner()
        val host = object : PanelHost {
            override fun say(text: String) { pets.firstOrNull()?.say(text, cfg.bubbleSec.toFloat()) ?: showCard(text, cfg.bubbleSec.toFloat()) }
            override fun cheer() { pets.firstOrNull()?.brain?.poke() }
            override fun close() = closePanel()
            override fun dragBy(dx: Float, dy: Float) {
                val v = panel ?: return; val lp = panelLp ?: return
                lp.x += dx.toInt(); lp.y += dy.toInt(); safeUpdate(v, lp)
            }
            override fun startGame(id: String) { main.post { if (id == "runner") openRunner() else startIdle(expand = true) } }
        }
        val dk = dark()
        val v = owner.composeView(this) { PetTheme(dk) { Panel(item, host, cfg.waterGoal, ttEdit) } }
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

    // ================= 鞦韆位置預覽 =================
    private val hidePreview = Runnable { if (swingPet == null && pets.none { it.brain.state == PetState.DRAGGED }) hideSwing() }

    /** 改了鞦韆位置：掛出來 3 秒給你看 */
    private fun previewSwing() {
        val pet = pets.firstOrNull() ?: return
        val v = swingView
        if (v != null) swingLp?.let { swingLayout(pet, v, it); safeUpdate(v, it) } else showSwing(pet)
        main.removeCallbacks(hidePreview)
        if (swingPet == null) main.postDelayed(hidePreview, 3_000)
    }

    // ================= 🕹️ 小遊戲 =================
    private var tone: android.media.ToneGenerator? = null
    private fun beep(kind: Int, ms: Int) {
        if (!cfg.gameSound || quietNow()) return
        if (tone == null) tone = runCatching { android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 45) }.getOrNull()
        runCatching { tone?.startTone(kind, ms) }
    }

    private fun gamesTick(dt: Float) {
        runnerTick(dt)
        idleTick()
    }

    // ---- 🏃 快跑！三線道 ----
    private var runnerView: RunnerView? = null
    private var runnerLp: WindowManager.LayoutParams? = null

    private fun openRunner() {
        if (runnerView != null) return
        val (sw, sh) = screenSize()
        val v = RunnerView(this, density, cfg, custom)
        v.top = PetData.runnerTop.toList()
        v.onClose = { closeRunner() }
        v.onStart = { v.game = RunnerGame(); v.phase = RunnerView.Phase.PLAY; v.result = -1 to 0; kick() }
        val lp = overlayParams(touchable = true).apply {
            width = (sw * 0.5f).coerceAtLeast(200 * density).coerceAtMost(sw).toInt()
            height = (sh * 0.7f).toInt()
            x = ((sw - width) / 2f).toInt(); y = (sh * 0.12f).toInt()
        }
        v.onDrag = { dx, dy -> lp.x += dx.toInt(); lp.y += dy.toInt(); safeUpdate(v, lp) }
        wm.addView(v, lp)
        runnerView = v; runnerLp = lp
        kick()
    }

    private fun closeRunner() {
        runnerView?.let { runCatching { wm.removeView(it) } }
        runnerView = null; runnerLp = null
        kick()
    }

    private fun runnerTick(dt: Float) {
        val v = runnerView ?: return
        v.t += dt
        if (v.phase == RunnerView.Phase.PLAY) {
            val g = v.game
            g.tick(dt)
            for (e in g.events) when (e) {
                RunnerGame.Event.COIN -> beep(android.media.ToneGenerator.TONE_PROP_BEEP, 25)
                RunnerGame.Event.POWER -> beep(android.media.ToneGenerator.TONE_PROP_ACK, 90)
                RunnerGame.Event.SHIELD_BREAK -> beep(android.media.ToneGenerator.TONE_PROP_BEEP2, 120)
                RunnerGame.Event.OVER -> beep(android.media.ToneGenerator.TONE_PROP_NACK, 220)
                else -> Unit
            }
            g.events.clear()
            if (g.over) {
                v.result = PetData.runnerOver(this, g.meters(), g.coins)
                v.top = PetData.runnerTop.toList()
                v.phase = RunnerView.Phase.OVER
            }
        }
        v.invalidate()
    }

    // ---- ⚔️ 掛機打怪 ----
    private var idleGame: IdleGame? = null
    private var idleView: IdleView? = null
    private var idleLp: WindowManager.LayoutParams? = null
    private var idleBtn: IdleButtons? = null
    private var idleBtnLp: WindowManager.LayoutParams? = null
    private var idleCollapsed = false
    private var idleLastMs = 0L
    private var idleSavedAt = 0L
    private var upPanel: View? = null
    private var upOwner: OverlayOwner? = null
    private val upVersion = mutableStateOf(0)

    private val idleH get() = 100 * density

    /** 開始（或叫出）掛機打怪；離開期間的收益在這裡結算 */
    fun startIdle(expand: Boolean) {
        if (idleGame == null) {
            val g = IdleGame()
            if (PetData.idleSave.isNotEmpty()) g.load(PetData.idleSave)
            idleGame = g
            idleLastMs = System.currentTimeMillis()
            val gap = if (PetData.idleSeen > 0) (idleLastMs - PetData.idleSeen) / 1000 else 0
            g.offline(gap)?.let { reportOffline(it) }
            val sv = IdleView(this, density, cfg, custom).apply { game = g }
            val lp = overlayParams(touchable = false).apply { alpha = 0.8f }   // 0.8 以下手指才穿得過去（Android 12+）
            val b = IdleButtons(this, density)
            b.onUp = { openUpgrades() }
            b.onToggle = { idleCollapsed = !idleCollapsed; if (idleCollapsed) closeUpgrades(); layoutIdle(); kick() }
            b.onClose = { stopIdle() }
            val blp = overlayParams(touchable = true)
            idleView = sv; idleLp = lp; idleBtn = b; idleBtnLp = blp
            if (expand) idleCollapsed = false
            // 先算好大小位置再加進畫面（剛加進去還沒接上視窗前，更新大小會被略過，視窗就只有 1×1）
            idleWasShowing = null
            layoutIdle()
            wm.addView(sv, lp)
            wm.addView(b, blp)
            if (!cfg.idleOn) cfg.copy(idleOn = true).save(prefs)
            saveIdle()
        }
        if (expand) idleCollapsed = false
        layoutIdle()
        kick()
    }

    private fun reportOffline(r: IdleGame.Report) {
        val h = r.seconds / 3600; val m = (r.seconds % 3600) / 60
        val away = if (h > 0) "${h} 小時 ${m} 分" else "${m} 分鐘"
        val text = "你不在的 $away：打倒 ${r.kills} 隻、金幣 +${r.gold}" + if (r.levels > 0) "　升了 ${r.levels} 級！" else ""
        idleView?.let { it.banner = text; it.bannerT = 7f }
        if (idleView == null) main.postDelayed({ idleView?.let { it.banner = text; it.bannerT = 7f } ?: announce(text) }, 300)
    }

    private fun stopIdle() {
        if (idleGame == null) return
        saveIdle()
        closeUpgrades()
        idleView?.let { runCatching { wm.removeView(it) } }
        idleBtn?.let { runCatching { wm.removeView(it) } }
        idleView = null; idleLp = null; idleBtn = null; idleBtnLp = null; idleGame = null
        PetData.idleSeen = 0L; PetData.save(this)    // 結束了就不算離開收益
        if (cfg.idleOn) cfg.copy(idleOn = false).save(prefs)
        kick()
    }

    private fun saveIdle() {
        val g = idleGame ?: return
        PetData.idleSave = g.toJson(); PetData.idleSeen = System.currentTimeMillis(); PetData.save(this)
        idleSavedAt = SystemClock.elapsedRealtime()
    }

    /** 戰鬥列在最下面（導覽列上方）或最上面；收起來時只剩右下角的小標籤 */
    private fun layoutIdle() {
        val sv = idleView ?: return; val lp = idleLp ?: return
        val b = idleBtn ?: return; val blp = idleBtnLp ?: return
        val (sw, floor) = screenSize()
        lp.width = sw.toInt(); lp.height = idleH.toInt(); lp.x = 0
        lp.y = if (cfg.idleTop) (28 * density).toInt() else (floor - idleH).toInt()
        safeUpdate(sv, lp)
        b.collapsed = idleCollapsed
        blp.width = (IdleButtons.widthDp(idleCollapsed) * density).toInt()
        blp.height = (IdleButtons.heightDp(idleCollapsed) * density).toInt()
        blp.x = (sw - blp.width - (if (idleCollapsed) 0f else 4 * density)).toInt()
        blp.y = if (idleCollapsed) (floor - 150 * density).toInt() else lp.y + (2 * density).toInt()
        sv.buttonsW = blp.width.toFloat()
        safeUpdate(b, blp)
    }

    private var idleWasShowing: Boolean? = null
    private var idleWasCollapsed = false
    private fun idleVisibility(showing: Boolean, fullscreen: Boolean) {
        val sv = idleView ?: return; val b = idleBtn ?: return
        val tabOk = idleCollapsed && !fullscreen
        if (showing == idleWasShowing && idleWasCollapsed == tabOk) return
        idleWasShowing = showing; idleWasCollapsed = tabOk
        sv.visibility = if (showing) View.VISIBLE else View.GONE
        b.visibility = if (showing || tabOk) View.VISIBLE else View.GONE
        if (!showing) closeUpgrades()
    }

    private fun idleTick() {
        val g = idleGame ?: return
        val now = System.currentTimeMillis()
        val gap = (now - idleLastMs) / 1000f
        idleLastMs = now
        // 關螢幕太久（畫面停了）：當成離開，用離線收益算
        if (gap > 60f) g.offline(gap.toLong())?.let { reportOffline(it) } else g.tick(gap)
        val sv = idleView
        if (sv != null) {
            sv.feed(g.events); sv.age(gap.coerceAtMost(0.2f)); sv.t += gap.coerceAtMost(0.2f)
            if (sv.visibility == View.VISIBLE) sv.invalidate()
        }
        if (g.events.isNotEmpty() && upPanel != null) upVersion.value++
        if (g.events.any { it == IdleGame.Event.LevelUp }) beep(android.media.ToneGenerator.TONE_PROP_ACK, 120)
        g.events.clear()
        idleBtn?.level = g.level
        if (SystemClock.elapsedRealtime() - idleSavedAt > 15_000) saveIdle()
    }

    private fun openUpgrades() {
        if (upPanel != null) { closeUpgrades(); return }
        val g = idleGame ?: return
        val owner = OverlayOwner()
        val v = owner.composeView(this) {
            IdleUpgradePanel(g, upVersion.value, onUp = { st -> if (g.upgrade(st)) { upVersion.value++; saveIdle() } }, onClose = { closeUpgrades() })
        }
        val (sw, floor) = screenSize()
        val lp = overlayParams(touchable = true).apply {
            width = WindowManager.LayoutParams.WRAP_CONTENT; height = WindowManager.LayoutParams.WRAP_CONTENT
            x = (sw - 292 * density).toInt().coerceAtLeast(0)
            y = if (cfg.idleTop) (idleH + 34 * density).toInt() else (floor - idleH - 300 * density).toInt()
        }
        wm.addView(v, lp)
        upPanel = v; upOwner = owner
    }

    private fun closeUpgrades() {
        upPanel?.let { runCatching { wm.removeView(it) } }
        upOwner?.destroy()
        upPanel = null; upOwner = null
    }

    // ================= 寵物本體：畫圖與手勢 =================
    @SuppressLint("ViewConstructor")
    private inner class PetView(private val pet: Pet) : View(this@PetService) {
        private var downX = 0f; private var downY = 0f
        private var offX = 0f; private var offY = 0f
        private var dragging = false
        private var longFired = false
        private var lastTapAt = 0L
        private var tracker: VelocityTracker? = null
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private val doubleWindow = 300L
        private val longPress = Runnable { longFired = true; onLong() }
        private val pendingSingle = Runnable { lastTapAt = 0L; onSingle() }

        override fun onDraw(canvas: Canvas) {
            val b = pet.brain
            PetPainter.draw(canvas, cfg, custom, b.pose(), width.toFloat(), height.toFloat(), b.facing, pet.clock, pet.deco)
        }

        private fun onSingle() {
            if (pet === torchHolder && Torch.on.value) { setTorch(false); return }   // 手電筒開著：點一下關掉
            when (pet.brain.state) {
                PetState.STANDBY -> if (!cfg.wakeDouble) pet.wakeUp()
                PetState.TYPING, PetState.LEAP, PetState.ALERT -> Unit
                else -> pet.perform(GestureAction.of(cfg.tap))
            }
        }

        private fun onDouble() {
            when (pet.brain.state) {
                PetState.STANDBY -> pet.wakeUp()
                PetState.TYPING, PetState.LEAP, PetState.ALERT -> Unit
                else -> pet.perform(GestureAction.of(cfg.doubleTap))
            }
        }

        private fun onLong() {
            val s = pet.brain.state
            if (s == PetState.STANDBY || s == PetState.TYPING || s == PetState.LEAP || s == PetState.ALERT) return
            performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
            pet.perform(GestureAction.of(cfg.longPress))
        }

        /** 需不需要等等看是不是雙擊 */
        private fun waitForDouble(): Boolean = if (pet === torchHolder && Torch.on.value) false else when (pet.brain.state) {
            PetState.STANDBY -> cfg.wakeDouble
            PetState.TYPING, PetState.LEAP, PetState.ALERT -> false
            else -> GestureAction.of(cfg.doubleTap) != GestureAction.NONE
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val b = pet.brain
            if (wheelPet === pet) {
                if (wheelLive) {      // 拖進圓圈打開的輪盤：手指滑過去選，放開決定
                    when (e.actionMasked) {
                        MotionEvent.ACTION_MOVE -> if (wheelHoverAt(e.rawX, e.rawY)) performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                        MotionEvent.ACTION_UP -> { dragging = false; finishLiveWheel() }
                        MotionEvent.ACTION_CANCEL -> { dragging = false; closeWheel() }
                    }
                } else if (e.actionMasked == MotionEvent.ACTION_UP) closeWheel()   // 點寵物＝關掉輪盤
                return true
            }
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    kick()
                    downX = e.rawX; downY = e.rawY
                    offX = e.rawX - b.x; offY = e.rawY - b.y
                    dragging = false; longFired = false
                    tracker?.recycle(); tracker = VelocityTracker.obtain().also { it.addMovement(e) }
                    if (GestureAction.of(cfg.longPress) != GestureAction.NONE) postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                }
                MotionEvent.ACTION_MOVE -> {
                    tracker?.addMovement(e)
                    // 坐在鞦韆上休眠時可以直接拖下來
                    val movable = cfg.canDrag && b.state != PetState.TYPING && (b.state != PetState.STANDBY || b.onSwing) &&
                        b.state != PetState.LEAP && b.state != PetState.ALERT && !longFired
                    if (!dragging && (abs(e.rawX - downX) > slop || abs(e.rawY - downY) > slop)) {
                        removeCallbacks(longPress)
                        if (movable) {
                            dragging = true
                            removeCallbacks(pendingSingle); lastTapAt = 0L
                            b.startDrag()
                            onDragStart(pet)
                        }
                    }
                    if (dragging) { b.dragTo(e.rawX - offX, e.rawY - offY); onDragMove(pet) }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    removeCallbacks(longPress)
                    tracker?.addMovement(e)
                    pet.touched()
                    if (dragging && !onDragEnd(pet)) {
                        tracker?.computeCurrentVelocity(1000)
                        b.release(tracker?.xVelocity ?: 0f, tracker?.yVelocity ?: 0f, density)
                    } else if (e.actionMasked == MotionEvent.ACTION_UP && !longFired &&
                        abs(e.rawX - downX) <= slop && abs(e.rawY - downY) <= slop) {
                        val now = System.currentTimeMillis()
                        if (lastTapAt != 0L && now - lastTapAt < doubleWindow) {
                            removeCallbacks(pendingSingle); lastTapAt = 0L; onDouble()
                        } else if (waitForDouble()) {
                            lastTapAt = now; postDelayed(pendingSingle, doubleWindow)
                        } else onSingle()
                    }
                    tracker?.recycle(); tracker = null
                    dragging = false
                }
            }
            return true
        }
    }

    // ================= 睡眠提醒 =================
    private var sleepPet: Pet? = null
    private var sleepView: View? = null
    private var sleepOwner: OverlayOwner? = null
    private val sleepPrefs by lazy { getSharedPreferences("sleep", MODE_PRIVATE) }
    private val autoClose = Runnable { closeSleep(false) }

    private fun saveSleep(st: Pair<String, Long>) = sleepPrefs.edit().putString("done", st.first).putLong("next", st.second).apply()

    private fun sleepCheck() {
        if (!cfg.sleepOn || sleepView != null || !screenOn) return   // 螢幕關著就等打開再提醒
        val now = LocalDateTime.now()
        if (!SleepRemind.due(now, cfg.sleepAt, cfg.sleepUntil, cfg.sleepDays,
                sleepPrefs.getString("done", "") ?: "", sleepPrefs.getLong("next", 0L))) return
        // 打字、全螢幕、開著輪盤或面板時先等等
        if (hiddenForFullscreen || KeyboardWatcher.keyboardTop > 0 || wheel != null || panel != null) return
        // 寵物收起來了也照樣跳出來（換成月亮）
        val pet = pets.firstOrNull()
        if (pet != null && (pet.brain.state == PetState.DRAGGED || pet.brain.state == PetState.TYPING)) return
        saveSleep(SleepRemind.afterShow(now, cfg.sleepAt, cfg.sleepUntil, cfg.sleepEvery, sleepPrefs.getString("done", "") ?: ""))
        showSleep(pet, now)
    }

    /** 設定頁的「現在試一次」：不影響今天的提醒紀錄 */
    fun previewSleep() = main.post { if (sleepView == null) showSleep(pets.firstOrNull(), LocalDateTime.now(), preview = true) }

    /** 跳到畫面中間、放大兩倍，提醒去睡覺 */
    private fun showSleep(pet: Pet?, now: LocalDateTime, preview: Boolean = false) {
        closeSleep(false)
        if (Torch.on.value) setTorch(false)
        val (sw, floor) = screenSize()
        val cx = sw / 2; val cy = floor * 0.42f
        if (pet != null) {
            pet.bubble.visibility = View.GONE
            pet.brain.leapTo(cx, cy, PetBrain.LEAP_ALERT, 0.8f)
        }
        sleepPet = pet
        val (_, h2) = PetPainter.boxSize(cfg, density, 2f)
        val head = PetPainter.HEADROOM * PetPainter.unitPx(cfg, density, 2f)
        val text = "%02d:%02d 了，%s".format(now.hour, now.minute, cfg.sleepText)
        val owner = OverlayOwner()
        val dk = dark()
        val snooze = if (cfg.sleepEvery > 0) cfg.sleepEvery else 15
        val v = owner.composeView(this) {
            PetTheme(dk) {
                SleepAlert(
                    text, ((cy - h2 / 2 + head) / density).dp, ((cy + h2 / 2) / density).dp, snooze, dk, moon = pet == null,
                    onSleep = { if (!preview) saveSleep(SleepRemind.skipToday(LocalDateTime.now(), cfg.sleepAt, cfg.sleepUntil)); closeSleep(true) },
                    onSnooze = { if (!preview) saveSleep(SleepRemind.snooze(LocalDateTime.now(), cfg.sleepEvery)); closeSleep(false) },
                    onSkip = { if (!preview) saveSleep(SleepRemind.skipToday(LocalDateTime.now(), cfg.sleepAt, cfg.sleepUntil)); closeSleep(false) },
                )
            }
        }
        val lp = overlayParams(touchable = true).apply {
            width = WindowManager.LayoutParams.MATCH_PARENT; height = WindowManager.LayoutParams.MATCH_PARENT
        }
        wm.addView(v, lp)
        sleepView = v; sleepOwner = owner
        pet?.bringToFront()         // 寵物疊在變暗的背景上面
        main.postDelayed(autoClose, (SleepRemind.SHOW_SEC * 1000).toLong())
    }

    /** 收起提醒：縮回原本大小；去睡了就上鞦韆（或走到地上）待機，不然撐傘飄下來 */
    private fun closeSleep(goSleep: Boolean) {
        main.removeCallbacks(autoClose)
        sleepView?.let { runCatching { wm.removeView(it) } }
        sleepOwner?.destroy()
        sleepView = null; sleepOwner = null
        val pet = sleepPet ?: return
        sleepPet = null
        if (pet !in pets) return
        pet.resize(1f)
        val b = pet.brain
        if (!goSleep) { b.dismissAlert(); pet.touched(); return }
        if (cfg.swing && swingPet == null) { goSwing(pet); return }
        val (_, floor) = screenSize()
        if (cfg.gravity) b.leapTo(b.x + b.w / 2, floor - b.h / 2, PetBrain.LEAP_STANDBY, 0.6f) else { b.standby(); pet.applyConfig() }
    }

    // ---- 手電筒 ----
    private var torchShown = false
    private var torchAsked = 0L

    /** 拿著手電筒的那隻：從輪盤打開的那隻，沒有就第一隻 */
    private var torchPet: Pet? = null
    private val torchHolder: Pet? get() = torchPet?.takeIf { it in pets } ?: pets.firstOrNull()

    /** 開燈：停在現在的位置（開輪盤的地方）舉著手電筒，播開燈動畫 */
    private fun beginTorch(pet: Pet) {
        if (pet.brain.torchHold) return
        pet.torchAt = pet.clock
        pet.brain.hold()
    }

    private fun setTorch(on: Boolean, who: Pet? = null) {
        if (on && who != null) torchPet = who
        val pet = torchHolder
        if (!Torch.set(this, on, cfg.torchLevel)) { pet?.say(if (on) "這支手機好像沒有閃光燈耶 😢" else "關不掉…"); return }
        if (pet != null) {
            if (on) beginTorch(pet) else { pet.brain.unhold(); torchPet = null }
        }
        torchAsked = System.currentTimeMillis()
    }

    /** 每幀：通知列跟著手電筒狀態；開太久問一下 */
    private fun torchTick() {
        val on = Torch.on.value
        // 從快速設定開關手電筒也一樣：開了就站好舉著，關了就恢復自由
        torchHolder?.let { if (on) beginTorch(it) else if (it.brain.torchHold) { it.brain.unhold(); torchPet = null } }
        if (on != torchShown) {
            torchShown = on
            if (on) torchAsked = System.currentTimeMillis()
            getSystemService(NotificationManager::class.java).notify(NOTI_ID, buildNotification())
        }
        if (on && cfg.torchRemind && System.currentTimeMillis() - torchAsked > 5 * 60_000L) {
            torchAsked = System.currentTimeMillis()
            pets.firstOrNull()?.say("還要照嗎？點我或旁邊的「關燈」就關掉喔 🔦", 6f)
        }
        updateTorchBtn()
    }

    // ---- 手電筒的「關燈」按鈕（寵物旁邊；收起來時在把手旁邊；可以拖） ----
    private var torchBtn: TorchOffView? = null
    private var torchBtnLp: WindowManager.LayoutParams? = null
    /** 被拖過就停在拖到的地方，不再跟著寵物 */
    private var torchBtnMoved = false

    private fun updateTorchBtn() {
        if (!Torch.on.value || !running.value) { hideTorchBtn(); return }
        val v = torchBtn ?: TorchOffView(this, density).also { b -> b.setOnTouchListener { _, e -> torchBtnTouch(b, e); true } }
        v.dark = dark()
        val lp = torchBtnLp ?: overlayParams(touchable = true).apply { width = v.wPx; height = v.hPx }
        val ox = lp.x; val oy = lp.y
        if (!torchBtnMoved) placeTorchBtn(lp)
        if (torchBtn == null) { wm.addView(v, lp); torchBtn = v; torchBtnLp = lp }
        else if (lp.x != ox || lp.y != oy) safeUpdate(v, lp)
    }

    /** 放在拿手電筒那隻的旁邊（右邊放不下就放左邊）；沒有寵物就放在把手旁邊 */
    private fun placeTorchBtn(lp: WindowManager.LayoutParams) {
        val (sw, floor) = screenSize()
        val w = lp.width.toFloat(); val h = lp.height.toFloat(); val gap = 8 * density
        val pet = torchHolder
        val (x, y) = when {
            pet != null -> {
                val b = pet.brain
                val right = b.x + b.w + gap
                Pair(if (right + w <= sw) right else b.x - gap - w, b.y + b.h / 2 - h / 2)
            }
            cfg.handleOn -> {
                val (_, hy) = handleCenter()
                Pair(if (cfg.handleRight) sw - handleShow - gap - w else handleShow + gap, hy - h / 2)
            }
            else -> Pair(sw - w - gap, floor / 2 - h / 2)
        }
        lp.x = x.coerceIn(0f, (sw - w).coerceAtLeast(0f)).toInt()
        lp.y = y.coerceIn(0f, (floor - h).coerceAtLeast(0f)).toInt()
    }

    private fun hideTorchBtn() {
        torchBtn?.let { runCatching { wm.removeView(it) } }
        torchBtn = null; torchBtnLp = null; torchBtnMoved = false
    }

    private var tbDownX = 0f; private var tbDownY = 0f; private var tbX0 = 0; private var tbY0 = 0
    private var tbDrag = false

    /** 點一下關燈；拖著走就換位置 */
    private fun torchBtnTouch(v: TorchOffView, e: MotionEvent) {
        val lp = torchBtnLp ?: return
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { tbDownX = e.rawX; tbDownY = e.rawY; tbX0 = lp.x; tbY0 = lp.y; tbDrag = false; v.down = true }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - tbDownX; val dy = e.rawY - tbDownY
                if (!tbDrag && abs(dx) + abs(dy) > ViewConfiguration.get(this).scaledTouchSlop) { tbDrag = true; v.down = false }
                if (tbDrag) {
                    val (sw, floor) = screenSize()
                    lp.x = (tbX0 + dx).toInt().coerceIn(0, (sw - lp.width).toInt().coerceAtLeast(0))
                    lp.y = (tbY0 + dy).toInt().coerceIn(0, (floor - lp.height).toInt().coerceAtLeast(0))
                    torchBtnMoved = true
                    safeUpdate(v, lp)
                }
            }
            MotionEvent.ACTION_UP -> {
                v.down = false
                if (!tbDrag) { v.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); torchOffByButton() }
            }
            MotionEvent.ACTION_CANCEL -> v.down = false
        }
    }

    private fun torchOffByButton() {
        val pet = torchHolder
        setTorch(false)
        if (Torch.on.value) return
        if (pet != null && !cfg.stashed) pet.say("關燈囉") else showCard("🔦 關燈囉", 2f)
        updateTorchBtn()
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
        val wake = PendingIntent.getService(
            this, 2, Intent(this, PetService::class.java).setAction(ACTION_WAKE), PendingIntent.FLAG_IMMUTABLE,
        )
        fun act(code: Int, action: String) = PendingIntent.getService(
            this, code, Intent(this, PetService::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE,
        )
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_pet)
            .setContentTitle(when { Torch.on.value -> "🔦 手電筒開著"; cfg.stashed -> "${cfg.name} 收起來了"; else -> "${cfg.name} 正在桌面上散步" })
            .setContentText(when {
                !cfg.stashed -> "點這裡調整設定；拖到圓圈或雙擊打開功能輪盤"
                cfg.handleOn -> "按住側邊的把手往內滑，打開工具輪盤"
                else -> "提醒照樣會跳出來；按「顯示把手」就能開輪盤"
            })
            .setContentIntent(open)
            .setOngoing(true)
        val torchOff = if (Torch.on.value) Notification.Action.Builder(null, "關手電筒", act(3, ACTION_TORCH_OFF)).build() else null
        if (cfg.stashed) {
            b.addAction(Notification.Action.Builder(null, "放出寵物", act(4, ACTION_SHOW)).build())
            b.addAction(torchOff ?: Notification.Action.Builder(null, if (cfg.handleOn) "隱藏把手" else "顯示把手", act(5, ACTION_HIDE_HANDLE)).build())
            return b.addAction(Notification.Action.Builder(null, "完全關閉", stop).build()).build()
        }
        b.addAction(Notification.Action.Builder(null, "叫醒", wake).build())
        b.addAction(Notification.Action.Builder(null, "收起來", act(6, ACTION_STASH)).build())
        return b.addAction(torchOff ?: Notification.Action.Builder(null, "完全關閉", stop).build()).build()
    }
}
