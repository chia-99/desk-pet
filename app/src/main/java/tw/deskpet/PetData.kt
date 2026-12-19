package tw.deskpet

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

data class Reminder(val id: Long, val text: String, val at: Long, val repeat: String, val everyMin: Int) {
    companion object { const val ONCE = "once"; const val DAILY = "daily"; const val EVERY = "every" }
}
data class Note(val id: Long, val text: String)
data class Countdown(val id: Long, val name: String, val date: LocalDate, val yearly: Boolean)

/** 配件：需要多少親密度才解鎖 */
enum class Accessory(val id: String, val label: String, val need: Int) {
    SCARF("scarf", "🧣 圍巾", 20),
    PARTY("party", "🎉 派對帽", 60),
    GLASSES("glasses", "🕶️ 墨鏡", 120),
    CROWN("crown", "👑 皇冠", 200),
}

/** 不依賴 Android 的計算，方便測試 */
object DateMath {
    /** 倒數日：距離下一次還有幾天（每年重複的會自動找下一個） */
    fun daysLeft(c: Countdown, today: LocalDate): Long {
        var d = c.date
        if (c.yearly) {
            d = d.withYear(today.year)
            if (d.isBefore(today)) d = d.plusYears(1)
        }
        return ChronoUnit.DAYS.between(today, d)
    }

    /** 重複提醒的下一次時間；一次性的回傳 null */
    fun nextFire(r: Reminder, now: Long): Long? {
        val step = when (r.repeat) {
            Reminder.DAILY -> 24 * 3600_000L
            Reminder.EVERY -> r.everyMin.coerceAtLeast(1) * 60_000L
            else -> return null
        }
        var t = r.at
        while (t <= now) t += step
        return t
    }

    /** 到現在這個時間，照理該喝幾杯（8 點到 22 點平均分配） */
    fun expectedCups(goal: Int, hour: Int): Int =
        (goal * ((hour - 8).coerceIn(0, 14) / 14f)).toInt()
}

/**
 * App 裡所有功能的資料（提醒、便利貼、倒數日、喝水、親密度…）。
 * 用 Compose 的 state 存，懸浮面板和設定頁會自動更新。
 */
object PetData {
    private const val PREFS = "data"
    private var loaded = false

    val reminders = mutableStateListOf<Reminder>()
    val notes = mutableStateListOf<Note>()
    var pinnedNote by mutableLongStateOf(-1L)
    val countdowns = mutableStateListOf<Countdown>()
    var holdCountdown by mutableStateOf(true)
    var decideOptions by mutableStateOf("火鍋\n拉麵\n便當\n滷肉飯\n義大利麵")
    var waterDate by mutableStateOf("")
    var waterCupsRaw by mutableIntStateOf(0)
    var affection by mutableIntStateOf(0)
    var lastFeed by mutableLongStateOf(0L)
    var pokeDate by mutableStateOf("")
    var pokesToday by mutableIntStateOf(0)
    var hat by mutableStateOf("")
    var glasses by mutableStateOf(false)
    var scarf by mutableStateOf(false)
    var celebrated by mutableStateOf("")

    fun today(): String = LocalDate.now().toString()
    val waterCups: Int get() = if (waterDate == today()) waterCupsRaw else 0
    fun unlocked(a: Accessory) = affection >= a.need

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        runCatching {
            JSONArray(p.getString("reminders", "[]")).forEachObj {
                reminders += Reminder(it.getLong("id"), it.getString("text"), it.getLong("at"), it.getString("repeat"), it.getInt("everyMin"))
            }
            JSONArray(p.getString("notes", "[]")).forEachObj { notes += Note(it.getLong("id"), it.getString("text")) }
            JSONArray(p.getString("countdowns", "[]")).forEachObj {
                countdowns += Countdown(it.getLong("id"), it.getString("name"), LocalDate.parse(it.getString("date")), it.getBoolean("yearly"))
            }
        }
        pinnedNote = p.getLong("pinnedNote", -1L)
        holdCountdown = p.getBoolean("holdCountdown", true)
        decideOptions = p.getString("decideOptions", decideOptions) ?: decideOptions
        waterDate = p.getString("waterDate", "") ?: ""
        waterCupsRaw = p.getInt("waterCups", 0)
        affection = p.getInt("affection", 0)
        lastFeed = p.getLong("lastFeed", 0L)
        pokeDate = p.getString("pokeDate", "") ?: ""
        pokesToday = p.getInt("pokesToday", 0)
        hat = p.getString("hat", "") ?: ""
        glasses = p.getBoolean("glasses", false)
        scarf = p.getBoolean("scarf", false)
        celebrated = p.getString("celebrated", "") ?: ""
    }

    fun save(ctx: Context) {
        val rs = JSONArray().apply {
            reminders.forEach { put(JSONObject().put("id", it.id).put("text", it.text).put("at", it.at).put("repeat", it.repeat).put("everyMin", it.everyMin)) }
        }
        val ns = JSONArray().apply { notes.forEach { put(JSONObject().put("id", it.id).put("text", it.text)) } }
        val cs = JSONArray().apply {
            countdowns.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("date", it.date.toString()).put("yearly", it.yearly)) }
        }
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("reminders", rs.toString())
            .putString("notes", ns.toString())
            .putString("countdowns", cs.toString())
            .putLong("pinnedNote", pinnedNote)
            .putBoolean("holdCountdown", holdCountdown)
            .putString("decideOptions", decideOptions)
            .putString("waterDate", waterDate)
            .putInt("waterCups", waterCupsRaw)
            .putInt("affection", affection)
            .putLong("lastFeed", lastFeed)
            .putString("pokeDate", pokeDate)
            .putInt("pokesToday", pokesToday)
            .putString("hat", hat)
            .putBoolean("glasses", glasses)
            .putBoolean("scarf", scarf)
            .putString("celebrated", celebrated)
            .apply()
    }

    // ---- 各功能的動作 ----

    fun addReminder(ctx: Context, r: Reminder) { reminders += r; save(ctx); Reminders.schedule(ctx, r) }
    fun removeReminder(ctx: Context, r: Reminder) { reminders.removeAll { it.id == r.id }; save(ctx); Reminders.cancel(ctx, r) }

    fun addNote(ctx: Context, text: String) {
        val n = Note(System.currentTimeMillis(), text)
        notes.add(0, n); pinnedNote = n.id; save(ctx)
    }
    fun removeNote(ctx: Context, n: Note) {
        notes.removeAll { it.id == n.id }
        if (pinnedNote == n.id) pinnedNote = -1L
        save(ctx)
    }

    fun addCountdown(ctx: Context, c: Countdown) { countdowns += c; save(ctx) }
    fun removeCountdown(ctx: Context, c: Countdown) { countdowns.removeAll { it.id == c.id }; save(ctx) }
    /** 最近一個還沒過的倒數日 */
    fun nearestCountdown(today: LocalDate = LocalDate.now()): Pair<Countdown, Long>? =
        countdowns.map { it to DateMath.daysLeft(it, today) }.filter { it.second >= 0 }.minByOrNull { it.second }

    fun drink(ctx: Context, delta: Int) {
        val t = today()
        if (waterDate != t) { waterDate = t; waterCupsRaw = 0 }
        waterCupsRaw = (waterCupsRaw + delta).coerceAtLeast(0)
        if (delta > 0) affection += 1
        save(ctx)
    }

    /** 被摸：每天最多加 30 點親密度 */
    fun poked(ctx: Context) {
        val t = today()
        if (pokeDate != t) { pokeDate = t; pokesToday = 0 }
        if (pokesToday < 30) { pokesToday++; affection++; save(ctx) }
    }

    /** 餵食：3 小時內只能吃一次。回傳寵物要說的話 */
    fun feed(ctx: Context): String {
        val now = System.currentTimeMillis()
        if (now - lastFeed < 3 * 3600_000L) return "吃飽了啦～等等再吃 😋"
        lastFeed = now; affection += 5; save(ctx)
        return listOf("🍤 好好吃！", "🐟 謝謝招待～", "🍙 嗯嗯～最喜歡你了", "🦐 喀嚓喀嚓，好吃！").random()
    }
    fun hungry(): Boolean = lastFeed > 0 && System.currentTimeMillis() - lastFeed > 12 * 3600_000L

    fun setAccessory(ctx: Context, a: Accessory, on: Boolean) {
        when (a) {
            Accessory.SCARF -> scarf = on
            Accessory.GLASSES -> glasses = on
            Accessory.PARTY, Accessory.CROWN -> hat = if (on) a.id else if (hat == a.id) "" else hat
        }
        save(ctx)
    }
    fun wearing(a: Accessory) = when (a) {
        Accessory.SCARF -> scarf
        Accessory.GLASSES -> glasses
        Accessory.PARTY, Accessory.CROWN -> hat == a.id
    }

    private inline fun JSONArray.forEachObj(f: (JSONObject) -> Unit) { for (i in 0 until length()) f(getJSONObject(i)) }
}
