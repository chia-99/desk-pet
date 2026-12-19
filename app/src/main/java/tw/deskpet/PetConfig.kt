package tw.deskpet

import android.content.Context
import android.content.SharedPreferences

/** 所有可以自訂的設定，存在 SharedPreferences，改了以後懸浮寵物會即時更新 */
data class PetConfig(
    val useCustomImage: Boolean = false,
    val customStamp: Long = 0L,      // 換圖時更新，讓服務知道要重新載入
    val color: Int = 0xFFE8743B.toInt(),
    val size: Int = 5,               // 每個像素幾 dp
    val alpha: Int = 100,            // 不透明度 %
    val count: Int = 1,
    val speed: Int = 60,             // dp/s
    val activity: Int = 50,          // 活潑度 %
    val gravity: Boolean = true,
    val sleepy: Boolean = true,
    val chatty: Boolean = true,
    val name: String = "小螃",
    val phrases: String = DEFAULT_PHRASES,
    val menu: String = MenuItem.entries.joinToString(",") { it.id },  // 輪盤要放哪些功能
    val typingDodge: Boolean = true,  // 打字時避開鍵盤
    val weather: Boolean = false,     // 天氣反應（要位置權限）
    val battery: Boolean = true,      // 電量反應
    val waterGoal: Int = 8,           // 每日喝水目標（杯）
) {
    fun menuItems(): List<MenuItem> = menu.split(",").mapNotNull { id -> MenuItem.entries.find { it.id == id } }

    fun phraseList(): List<String> = phrases.lines().map { it.trim() }.filter { it.isNotEmpty() }

    fun save(p: SharedPreferences) = p.edit()
        .putBoolean("useCustomImage", useCustomImage)
        .putLong("customStamp", customStamp)
        .putInt("color", color)
        .putInt("size", size)
        .putInt("alpha", alpha)
        .putInt("count", count)
        .putInt("speed", speed)
        .putInt("activity", activity)
        .putBoolean("gravity", gravity)
        .putBoolean("sleepy", sleepy)
        .putBoolean("chatty", chatty)
        .putString("name", name)
        .putString("phrases", phrases)
        .putString("menu", menu)
        .putBoolean("typingDodge", typingDodge)
        .putBoolean("weather", weather)
        .putBoolean("battery", battery)
        .putInt("waterGoal", waterGoal)
        .apply()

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

        fun load(p: SharedPreferences): PetConfig {
            val d = PetConfig()
            return PetConfig(
                useCustomImage = p.getBoolean("useCustomImage", d.useCustomImage),
                customStamp = p.getLong("customStamp", d.customStamp),
                color = p.getInt("color", d.color),
                size = p.getInt("size", d.size),
                alpha = p.getInt("alpha", d.alpha),
                count = p.getInt("count", d.count),
                speed = p.getInt("speed", d.speed),
                activity = p.getInt("activity", d.activity),
                gravity = p.getBoolean("gravity", d.gravity),
                sleepy = p.getBoolean("sleepy", d.sleepy),
                chatty = p.getBoolean("chatty", d.chatty),
                name = p.getString("name", d.name) ?: d.name,
                phrases = p.getString("phrases", d.phrases) ?: d.phrases,
                menu = p.getString("menu", d.menu) ?: d.menu,
                typingDodge = p.getBoolean("typingDodge", d.typingDodge),
                weather = p.getBoolean("weather", d.weather),
                battery = p.getBoolean("battery", d.battery),
                waterGoal = p.getInt("waterGoal", d.waterGoal),
            )
        }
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
