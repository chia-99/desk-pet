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
    // 互動與手勢
    val tap: String = GestureAction.TALK.id,
    val doubleTap: String = GestureAction.MENU.id,
    val longPress: String = GestureAction.STANDBY.id,
    val canDrag: Boolean = true,
    val standbyAlpha: Int = 35,
    val wakeDouble: Boolean = true,   // true：雙擊喚醒；false：單擊喚醒
    val standbyPass: Boolean = false, // 待機時點擊穿透
    val autoStandby: Int = 0,         // 閒置幾分鐘自動待機，0 = 關閉
    val edgeHide: Boolean = true,     // 甩到邊緣會躲起來
    val edgeOut: Int = 0,             // 躲幾分鐘後自己出來，0 = 不會
    // 功能輪盤
    val menu: String = MenuItem.entries.joinToString(",") { it.id },
    val zoneRight: Boolean = true,
    val zonePos: Int = 50,            // 選單區的上下位置（%）
    val zoneSize: Int = 48,           // 選單區半徑 dp
    // 鍵盤模式
    val typingDodge: Boolean = true,
    val kbRight: Boolean = true,
    val kbScale: Int = 60,
    val typeAnim: Boolean = true,
    val thinkAnim: Boolean = true,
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
    // 對話
    val chatty: Boolean = true,
    val chatFreq: Int = 1,            // 0 少、1 中、2 多
    val name: String = "小螃",
    val phrases: String = DEFAULT_PHRASES,
    // App
    val theme: String = "system",     // system / light / dark
    val bootStart: Boolean = false,
) {
    fun phraseList(): List<String> = phrases.lines().map { it.trim() }.filter { it.isNotEmpty() }
    fun menuItems(): List<MenuItem> = menu.split(",").mapNotNull { id -> MenuItem.entries.find { it.id == id } }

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
        "useCustomImage" to useCustomImage, "customStamp" to customStamp, "color" to color, "size" to size,
        "alpha" to alpha, "count" to count, "bubbleSize" to bubbleSize, "bubbleSec" to bubbleSec,
        "speed" to speed, "activity" to activity, "gravity" to gravity, "sleepy" to sleepy,
        "sleepAfter" to sleepAfter, "sleepLen" to sleepLen,
        "tap" to tap, "doubleTap" to doubleTap, "longPress" to longPress, "canDrag" to canDrag,
        "standbyAlpha" to standbyAlpha, "wakeDouble" to wakeDouble, "standbyPass" to standbyPass,
        "autoStandby" to autoStandby, "edgeHide" to edgeHide, "edgeOut" to edgeOut,
        "menu" to menu, "zoneRight" to zoneRight, "zonePos" to zonePos, "zoneSize" to zoneSize,
        "typingDodge" to typingDodge, "kbRight" to kbRight, "kbScale" to kbScale, "typeAnim" to typeAnim, "thinkAnim" to thinkAnim,
        "quiet" to quiet, "quietStart" to quietStart, "quietEnd" to quietEnd,
        "weather" to weather, "battery" to battery, "batteryLow" to batteryLow, "waterGoal" to waterGoal,
        "hungry" to hungry, "routine" to routine, "morning" to morning, "lunch" to lunch, "dinner" to dinner,
        "night" to night, "fullscreenHide" to fullscreenHide,
        "chatty" to chatty, "chatFreq" to chatFreq, "name" to name, "phrases" to phrases,
        "theme" to theme, "bootStart" to bootStart,
    )

    companion object {
        const val PREFS = "pet"
        const val CUSTOM_FILE = "custom_pet.png"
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
                useCustomImage = get("useCustomImage"), customStamp = get("customStamp"), color = get("color"), size = get("size"),
                alpha = get("alpha"), count = get("count"), bubbleSize = get("bubbleSize"), bubbleSec = get("bubbleSec"),
                speed = get("speed"), activity = get("activity"), gravity = get("gravity"), sleepy = get("sleepy"),
                sleepAfter = get("sleepAfter"), sleepLen = get("sleepLen"),
                tap = get("tap"), doubleTap = get("doubleTap"), longPress = get("longPress"), canDrag = get("canDrag"),
                standbyAlpha = get("standbyAlpha"), wakeDouble = get("wakeDouble"), standbyPass = get("standbyPass"),
                autoStandby = get("autoStandby"), edgeHide = get("edgeHide"), edgeOut = get("edgeOut"),
                menu = get("menu"), zoneRight = get("zoneRight"), zonePos = get("zonePos"), zoneSize = get("zoneSize"),
                typingDodge = get("typingDodge"), kbRight = get("kbRight"), kbScale = get("kbScale"), typeAnim = get("typeAnim"), thinkAnim = get("thinkAnim"),
                quiet = get("quiet"), quietStart = get("quietStart"), quietEnd = get("quietEnd"),
                weather = get("weather"), battery = get("battery"), batteryLow = get("batteryLow"), waterGoal = get("waterGoal"),
                hungry = get("hungry"), routine = get("routine"), morning = get("morning"), lunch = get("lunch"), dinner = get("dinner"),
                night = get("night"), fullscreenHide = get("fullscreenHide"),
                chatty = get("chatty"), chatFreq = get("chatFreq"), name = get("name"), phrases = get("phrases"),
                theme = get("theme"), bootStart = get("bootStart"),
            )
        }

        /** 現在是否落在某個時段（可以跨午夜，例如 22:00–07:00） */
        fun inRange(now: Int, start: Int, end: Int): Boolean =
            if (start <= end) now in start until end else now >= start || now < end
    }
}

/** 功能輪盤上的項目；focusable = 面板裡有輸入框，需要叫出鍵盤 */
enum class MenuItem(val id: String, val icon: String, val label: String, val focusable: Boolean) {
    REMIND("remind", "⏰", "提醒", true),
    CALC("calc", "🧮", "計算機", false),
    NOTE("note", "📝", "便利貼", true),
    DECIDE("decide", "🎲", "幫我決定", true),
    WATER("water", "💧", "喝水", false),
    FEED("feed", "🍤", "餵食", false),
    COUNTDOWN("countdown", "⏳", "倒數日", true),
}
