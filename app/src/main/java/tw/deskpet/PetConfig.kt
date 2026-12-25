package tw.deskpet

import android.content.Context
import android.content.SharedPreferences

/** 手勢可以指定的動作 */
enum class GestureAction(val id: String, val label: String) {
    TALK("talk", "說一句話"),
    MENU("menu", "打開輪盤"),
    DECIDE("decide", "幫我抽一個"),
    WATER("water", "喝水 +1"),
    WEATHER("weather", "報天氣"),
    NOTE("note", "唸便利貼"),
    STANDBY("standby", "進入待機"),
    NONE("none", "什麼都不做");

    companion object { fun of(id: String) = entries.find { it.id == id } ?: NONE }
}

/**
 * 所有可以自訂的設定，存在 SharedPreferences，改了以後懸浮寵物會即時更新。
 * 時間類的欄位都用「一天中的第幾分鐘」表示。
 */
data class PetConfig(
    // 外觀
    val useCustomImage: Boolean = false,
    val species: String = "crab",     // 內建角色："crab" 螃蟹、"penguin" 企鵝、"snowman" 雪人
    val scarfOn: Boolean = true,      // 企鵝、雪人戴圍巾（顏色用 color）
    val customStamp: Long = 0L,
    val color: Int = 0xFFE8743B.toInt(),
    val size: Int = 5,
    val alpha: Int = 100,
    val count: Int = 1,
    val bubbleSize: Int = 13,         // 對話泡泡字體 sp
    val bubbleSec: Int = 3,           // 泡泡停留秒數
    // 行為
    val speed: Int = 60,
    val activity: Int = 50,
    val gravity: Boolean = true,
    val sleepy: Boolean = true,
    val sleepAfter: Int = 30,         // 閒置幾秒後睡覺
    val sleepLen: Int = 30,           // 平均睡幾秒
    val climb: Boolean = true,        // 走到牆邊有機會爬上去
    val climbFreq: Int = 1,           // 0 少、1 中、2 多
    val struggle: Boolean = true,     // 抓起來會掙扎、甩出去會頭暈
    val swing: Boolean = true,        // 拖曳時右上角出現鞦韆，放上去就休息
    val chute: Boolean = true,        // 往下掉時打開降落傘（甩到轉圈時不開）
    val swingCards: Boolean = true,   // 坐鞦韆時下面掛今天的提醒卡
    val swingPole: Boolean = false,   // false：從螢幕上緣吊下來；true：從側邊伸出棍子
    val swingX: Int = 100,            // 從上面吊：左右位置 %
    val swingRight: Boolean = true,   // 側邊棍子：靠右邊
    val swingY: Int = 30,             // 側邊棍子：高度（螢幕的 %）
    // 小遊戲
    val gameSound: Boolean = true,
    val idleOn: Boolean = false,      // 掛機打怪開著（重開也會繼續）
    val idleTop: Boolean = false,     // 戰鬥列放在最上面
    // 互動與手勢
    val tap: String = GestureAction.TALK.id,
    val doubleTap: String = GestureAction.MENU.id,
    val longPress: String = GestureAction.STANDBY.id,
    val canDrag: Boolean = true,
    val standbyAlpha: Int = 35,
    val wakeDouble: Boolean = true,   // true：雙擊喚醒；false：單擊喚醒
    val autoStandby: Int = 0,         // 閒置幾分鐘自動待機，0 = 關閉
    // 功能輪盤
    val menu: String = MenuItem.entries.joinToString(",") { it.id },
    /** 設定輪盤時已經存在的項目；之後新加的功能會自動放進輪盤 */
    val menuKnown: String = MenuItem.entries.joinToString(",") { it.id },
    val zoneRight: Boolean = true,
    val zonePos: Int = 50,            // 選單區的上下位置（%）
    val zoneSize: Int = 48,           // 選單區半徑 dp
    val wheelHit: Int = 1,            // 滑動選取範圍：0 只有按鈕、1 環狀、2 扇形
    val wheelGlance: Boolean = true,  // 輪盤另一邊顯示便利貼／提醒／作業
    val ttPeekSec: Int = 2,           // 滑過「課表」的預覽，手指離開後再留幾秒
    val ttPeek: Boolean = true,       // 滑過「課表」時預覽今天的課
    val ttEditBtn: Boolean = true,    // 課表按鈕內側的 ✏️ 編輯鈕
    val reportRemind: Boolean = true, // 報告：前 3 天、前 1 天、當天早上提醒
    val hideOnShot: Boolean = true,   // 按截圖組合鍵時先藏起來（要開無障礙服務）
    val glanceScale: Int = 100,       // 輪盤重點卡大小 %（80～150）
    // 鍵盤模式
    val typingDodge: Boolean = true,
    val kbRight: Boolean = true,
    val kbScale: Int = 60,
    val typeAnim: Boolean = true,
    val thinkAnim: Boolean = true,
    val typePass: Boolean = true,     // 打字模式點擊穿透
    // 手電筒
    val torchLevel: Int = 1,          // 0 暗、1 中、2 亮（Android 13 以上）
    val torchRemind: Boolean = true,  // 開太久會問要不要關
    // 跑馬燈
    val mqText: String = "我在這裡！👋",
    val mqColor: Int = 0xFFFFE100.toInt(),
    val mqBg: Int = 0xFF000000.toInt(),
    val mqSpeed: Int = 1,             // 0 慢、1 中、2 快、3 不動
    val mqFx: String = "glow",        // glow / blink / rainbow / none
    val mqRecent: String = "",        // 最近用過，一行一句
    // 通知與勿擾
    val quiet: Boolean = false,
    val quietStart: Int = 22 * 60,
    val quietEnd: Int = 7 * 60,
    // 自動反應
    val weather: Boolean = false,
    val battery: Boolean = true,
    val batteryLow: Int = 15,
    val waterGoal: Int = 8,
    val hungry: Boolean = true,
    val routine: Boolean = true,
    val morning: Int = 6 * 60,
    val lunch: Int = 12 * 60,
    val dinner: Int = 18 * 60 + 30,
    val night: Int = 23 * 60,
    val fullscreenHide: Boolean = true,
    // 音樂
    val musicNotes: Boolean = true,   // 手機在放音樂時冒音符
    val musicAmount: Int = 1,         // 0 少、1 中、2 多
    // 課表
    val ttPeriods: Int = 8,
    val ttTimes: String = Timetable.timesCsv(Timetable.DEFAULT_TIMES),
    val ttDays: Int = 5,              // 一～五 或 一～六
    val ttRemind: Int = 5,            // 上課前幾分鐘提醒，0 = 關
    val ttBoard: Boolean = false,     // 舉牌顯示下一節課
    // 作業提醒
    val hwEve: Boolean = true,        // 前一天晚上提醒明天要交的
    val hwEveAt: Int = 20 * 60,
    val hwMorn: Boolean = true,       // 當天早上提醒今天要交的
    val hwMornAt: Int = 7 * 60,
    // 輪盤把手（寵物收起來時露在側邊）
    val handleOn: Boolean = true,
    val handleRight: Boolean = true,
    val handlePos: Int = 50,          // 上下位置（%）
    val handleSize: Int = 1,          // 0 小、1 中、2 大
    val handleAlpha: Int = 1,         // 0 淡、1 中、2 深
    val stashed: Boolean = false,     // 寵物收起來了（只留把手）
    // 睡眠提醒
    val sleepOn: Boolean = true,
    val sleepAt: Int = 23 * 60 + 30,
    val sleepEvery: Int = 15,         // 之後每隔幾分鐘再提醒，0 = 不再提醒
    val sleepUntil: Int = 60,         // 提醒到幾點（01:00）
    val sleepDays: Int = SleepRemind.ALL_DAYS,
    val sleepText: String = "該睡覺囉 🌙",
    // 對話
    val chatty: Boolean = true,
    val chatFreq: Int = 1,            // 0 少、1 中、2 多
    val name: String = "小螃",
    val phrases: String = DEFAULT_PHRASES,
    // App
    val theme: String = "system",     // system / light / dark
    val bootStart: Boolean = false,
    val helpSeen: String = "",        // 看過哪一版的更新日誌（說明按鈕的紅點）
    val onboarded: Boolean = false,   // 看過第一次打開的權限引導
) {
    fun phraseList(): List<String> = phrases.lines().map { it.trim() }.filter { it.isNotEmpty() }
    fun menuItems(): List<MenuItem> {
        // v1.9：提醒、便利貼、倒數日合成「記事」，放在三個裡第一個的位置
        val known = menuKnown.split(",").map { if (it in MenuItem.MERGED_INTO_MEMO) MenuItem.MEMO.id else it }.toSet()
        val chosen = menu.split(",").map { if (it in MenuItem.MERGED_INTO_MEMO) MenuItem.MEMO.id else it }.distinct()
            .mapNotNull { id -> MenuItem.entries.find { it.id == id } }
        return chosen + MenuItem.entries.filter { it.id !in known && it !in chosen }
    }
    /** 把手大小（半徑 dp） */
    fun handleRadius(): Int = when (handleSize) { 0 -> 26; 2 -> 40; else -> 32 }
    fun handleOpacity(): Float = when (handleAlpha) { 0 -> 0.4f; 2 -> 0.9f; else -> 0.65f }
    /** 存輪盤項目時一併記住「目前有哪些功能」 */
    fun withMenu(items: List<MenuItem>) = copy(menu = items.joinToString(",") { it.id }, menuKnown = MenuItem.entries.joinToString(",") { it.id })
    fun periodTimes(): List<Int> = Timetable.times(ttTimes, ttPeriods)
    fun mqRecentList(): List<String> = mqRecent.lines().filter { it.isNotBlank() }

    fun save(p: SharedPreferences) {
        val e = p.edit()
        for ((k, v) in toMap()) when (v) {
            is Boolean -> e.putBoolean(k, v)
            is Int -> e.putInt(k, v)
            is Long -> e.putLong(k, v)
            is String -> e.putString(k, v)
        }
        e.apply()
    }

    fun toMap(): Map<String, Any> = mapOf(
        "useCustomImage" to useCustomImage, "species" to species, "scarfOn" to scarfOn, "swing" to swing, "customStamp" to customStamp, "color" to color, "size" to size,
        "alpha" to alpha, "count" to count, "bubbleSize" to bubbleSize, "bubbleSec" to bubbleSec,
        "speed" to speed, "activity" to activity, "gravity" to gravity, "sleepy" to sleepy,
        "sleepAfter" to sleepAfter, "sleepLen" to sleepLen,
        "climb" to climb, "climbFreq" to climbFreq, "struggle" to struggle, "chute" to chute,
        "tap" to tap, "doubleTap" to doubleTap, "longPress" to longPress, "canDrag" to canDrag,
        "standbyAlpha" to standbyAlpha, "wakeDouble" to wakeDouble,
        "autoStandby" to autoStandby,
        "menu" to menu, "menuKnown" to menuKnown, "zoneRight" to zoneRight, "zonePos" to zonePos, "zoneSize" to zoneSize, "wheelHit" to wheelHit, "wheelGlance" to wheelGlance, "ttPeekSec" to ttPeekSec, "ttPeek" to ttPeek, "ttEditBtn" to ttEditBtn, "reportRemind" to reportRemind, "hideOnShot" to hideOnShot, "glanceScale" to glanceScale,
        "typingDodge" to typingDodge, "kbRight" to kbRight, "kbScale" to kbScale, "typeAnim" to typeAnim, "thinkAnim" to thinkAnim,
        "typePass" to typePass, "torchLevel" to torchLevel, "torchRemind" to torchRemind,
        "mqText" to mqText, "mqColor" to mqColor, "mqBg" to mqBg, "mqSpeed" to mqSpeed, "mqFx" to mqFx, "mqRecent" to mqRecent,
        "quiet" to quiet, "quietStart" to quietStart, "quietEnd" to quietEnd,
        "weather" to weather, "battery" to battery, "batteryLow" to batteryLow, "waterGoal" to waterGoal,
        "hungry" to hungry, "routine" to routine, "morning" to morning, "lunch" to lunch, "dinner" to dinner,
        "night" to night, "fullscreenHide" to fullscreenHide,
        "swingCards" to swingCards, "swingPole" to swingPole, "swingX" to swingX, "swingRight" to swingRight, "swingY" to swingY,
        "gameSound" to gameSound, "idleOn" to idleOn, "idleTop" to idleTop, "musicNotes" to musicNotes, "musicAmount" to musicAmount,
        "ttPeriods" to ttPeriods, "ttTimes" to ttTimes, "ttDays" to ttDays, "ttRemind" to ttRemind, "ttBoard" to ttBoard,
        "hwEve" to hwEve, "hwEveAt" to hwEveAt, "hwMorn" to hwMorn, "hwMornAt" to hwMornAt,
        "handleOn" to handleOn, "handleRight" to handleRight, "handlePos" to handlePos, "handleSize" to handleSize, "handleAlpha" to handleAlpha, "stashed" to stashed,
        "sleepOn" to sleepOn, "sleepAt" to sleepAt, "sleepEvery" to sleepEvery, "sleepUntil" to sleepUntil, "sleepDays" to sleepDays, "sleepText" to sleepText,
        "chatty" to chatty, "chatFreq" to chatFreq, "name" to name, "phrases" to phrases,
        "theme" to theme, "bootStart" to bootStart, "helpSeen" to helpSeen, "onboarded" to onboarded,
    )

    companion object {
        const val PREFS = "pet"
        const val CUSTOM_FILE = "custom_pet.png"
        const val LEGACY_MENU = "remind,calc,note,decide,water,feed,countdown"
        val DEFAULT_PHRASES = listOf(
            "嗨～", "喀嚓喀嚓！", "今天也要加油喔", "橫著走比較快啦", "摸我幹嘛～", "陪你一起工作 💪",
        ).joinToString("\n")

        val COLORS = listOf(
            0xFFE8743B, 0xFFE53935, 0xFFF6B93B, 0xFF7CB342,
            0xFF29B6F6, 0xFF5C6BC0, 0xFFAB47BC, 0xFFEC6FA0, 0xFF8D6E63, 0xFF78909C,
        ).map { it.toInt() }

        fun prefs(ctx: Context): SharedPreferences = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        /** 依照預設值的型別逐一讀出，新加的欄位會自動用預設值 */
        fun load(p: SharedPreferences): PetConfig {
            val d = PetConfig().toMap()
            val all = p.all
            fun <T> get(k: String): T {
                val v = all[k]
                @Suppress("UNCHECKED_CAST")
                return (if (v != null && v::class == d.getValue(k)::class) v else d.getValue(k)) as T
            }
            return PetConfig(
                useCustomImage = get("useCustomImage"), species = get("species"), scarfOn = get("scarfOn"), swing = get("swing"), customStamp = get("customStamp"), color = get("color"), size = get("size"),
                alpha = get("alpha"), count = get("count"), bubbleSize = get("bubbleSize"), bubbleSec = get("bubbleSec"),
                speed = get("speed"), activity = get("activity"), gravity = get("gravity"), sleepy = get("sleepy"),
                sleepAfter = get("sleepAfter"), sleepLen = get("sleepLen"),
                climb = get("climb"), climbFreq = get("climbFreq"), struggle = get("struggle"), chute = get("chute"),
                tap = get("tap"), doubleTap = get("doubleTap"), longPress = get("longPress"), canDrag = get("canDrag"),
                standbyAlpha = get("standbyAlpha"), wakeDouble = get("wakeDouble"),
                autoStandby = get("autoStandby"),
                menu = get("menu"),
                // v1.2 以前沒有這個欄位：當時只有前 7 個功能
                menuKnown = if (all.containsKey("menu") && !all.containsKey("menuKnown")) LEGACY_MENU else get("menuKnown"),
                zoneRight = get("zoneRight"), zonePos = get("zonePos"), zoneSize = get("zoneSize"), wheelHit = get("wheelHit"), wheelGlance = get("wheelGlance"), ttPeekSec = get("ttPeekSec"), ttPeek = get("ttPeek"), ttEditBtn = get("ttEditBtn"), reportRemind = get("reportRemind"), hideOnShot = get("hideOnShot"), glanceScale = get("glanceScale"),
                typingDodge = get("typingDodge"), kbRight = get("kbRight"), kbScale = get("kbScale"), typeAnim = get("typeAnim"), thinkAnim = get("thinkAnim"),
                typePass = get("typePass"), torchLevel = get("torchLevel"), torchRemind = get("torchRemind"),
                mqText = get("mqText"), mqColor = get("mqColor"), mqBg = get("mqBg"), mqSpeed = get("mqSpeed"), mqFx = get("mqFx"), mqRecent = get("mqRecent"),
                quiet = get("quiet"), quietStart = get("quietStart"), quietEnd = get("quietEnd"),
                weather = get("weather"), battery = get("battery"), batteryLow = get("batteryLow"), waterGoal = get("waterGoal"),
                hungry = get("hungry"), routine = get("routine"), morning = get("morning"), lunch = get("lunch"), dinner = get("dinner"),
                night = get("night"), fullscreenHide = get("fullscreenHide"),
                swingCards = get("swingCards"), swingPole = get("swingPole"), swingX = get("swingX"), swingRight = get("swingRight"), swingY = get("swingY"),
                gameSound = get("gameSound"), idleOn = get("idleOn"), idleTop = get("idleTop"), musicNotes = get("musicNotes"), musicAmount = get("musicAmount"),
                ttPeriods = get("ttPeriods"), ttTimes = get("ttTimes"), ttDays = get("ttDays"), ttRemind = get("ttRemind"), ttBoard = get("ttBoard"),
                hwEve = get("hwEve"), hwEveAt = get("hwEveAt"), hwMorn = get("hwMorn"), hwMornAt = get("hwMornAt"),
                handleOn = get("handleOn"), handleRight = get("handleRight"), handlePos = get("handlePos"), handleSize = get("handleSize"), handleAlpha = get("handleAlpha"), stashed = get("stashed"),
                sleepOn = get("sleepOn"), sleepAt = get("sleepAt"), sleepEvery = get("sleepEvery"), sleepUntil = get("sleepUntil"), sleepDays = get("sleepDays"), sleepText = get("sleepText"),
                chatty = get("chatty"), chatFreq = get("chatFreq"), name = get("name"), phrases = get("phrases"),
                theme = get("theme"), bootStart = get("bootStart"), helpSeen = get("helpSeen"),
                // v1.6 以前就在用的人（已經有設定）不再跳出引導
                onboarded = if (!all.containsKey("onboarded") && all.isNotEmpty()) true else get("onboarded"),
            )
        }

        /** 現在是否落在某個時段（可以跨午夜，例如 22:00–07:00） */
        fun inRange(now: Int, start: Int, end: Int): Boolean =
            if (start <= end) now in start until end else now >= start || now < end
    }
}

/** 功能輪盤上的項目；focusable = 面板裡有輸入框，需要叫出鍵盤 */
enum class MenuItem(val id: String, val icon: String, val label: String, val focusable: Boolean) {
    MEMO("memo", "🗒️", "記事", true),
    CALC("calc", "🧮", "計算機", false),
    DECIDE("decide", "🎲", "幫我決定", true),
    WATER("water", "💧", "喝水", false),
    FEED("feed", "🍤", "餵食", false),
    TORCH("torch", "🔦", "手電筒", false),
    MARQUEE("marquee", "📢", "跑馬燈", true),
    TIMETABLE("timetable", "📅", "課表", true),
    GAME("game", "🕹️", "小遊戲", false);

    /** 沒有寵物也能用（餵食要有寵物） */
    val needsPet get() = this == FEED

    companion object {
        /** v1.8 以前的三個功能，v1.9 合成「記事」 */
        val MERGED_INTO_MEMO = setOf("remind", "note", "countdown")
    }
}
