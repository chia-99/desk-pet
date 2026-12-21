package tw.deskpet

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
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
/** 幫我決定的一組選項 */
data class DecideList(val id: Long, val name: String, val options: String) {
    fun optionList() = options.lines().map { it.trim() }.filter { it.isNotEmpty() }
}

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

    /** 抽一個選項；noRepeat 時跳過抽過的，全部抽過就重來。回傳 (結果, 新的已抽集合) */
    fun draw(options: List<String>, drawn: Set<String>, noRepeat: Boolean, rnd: kotlin.random.Random = kotlin.random.Random): Pair<String?, Set<String>> {
        if (options.isEmpty()) return null to drawn
        if (!noRepeat) return options.random(rnd) to drawn
        val left = options.filter { it !in drawn }.ifEmpty { options }
        val base = if (left.size == options.size) emptySet() else drawn
        val pick = left.random(rnd)
        return pick to (base + pick)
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
    val decideLists = mutableStateListOf<DecideList>()
    var currentList by mutableLongStateOf(0L)
    var noRepeat by mutableStateOf(false)
    /** 各清單已經抽過的選項（不重複模式用） */
    val drawn = mutableMapOf<Long, Set<String>>()
    /** 作息：今天已經做過的事（例如 "morning:2026-12-19"） */
    val routineDone = mutableSetOf<String>()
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
    /** 課表：key = "星期-節次"（例如 "3-2"） */
    val courses = mutableStateMapOf<String, Course>()
    /** 按了「今天不上課」的日期 */
    var noClassDate by mutableStateOf("")
    /** 作業（完成的隔天自動清掉） */
    val homework = mutableStateListOf<Homework>()
    /** 報告（全部步驟做完的隔天自動清掉） */
    val reports = mutableStateListOf<Report>()
    /** 🗒️ 記事要打開哪個分頁（[MemoTabs]，預設作業） */
    var memoTab by mutableIntStateOf(MemoTabs.HOMEWORK)
    /** 小遊戲：快跑前 5 名（公尺）、今天拿了多少親密度、掛機進度 */
    val runnerTop = mutableStateListOf<Int>()
    var idleSave by mutableStateOf("")
    var idleSeen by mutableLongStateOf(0L)
    var gameDate by mutableStateOf("")
    var gameGiven by mutableIntStateOf(0)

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
        runCatching {
            JSONArray(p.getString("decideLists", "[]")).forEachObj {
                decideLists += DecideList(it.getLong("id"), it.getString("name"), it.getString("options"))
            }
            val d = JSONObject(p.getString("drawn", "{}"))
            d.keys().forEach { k -> val a = d.getJSONArray(k); drawn[k.toLong()] = (0 until a.length()).map { a.getString(it) }.toSet() }
            val r = JSONArray(p.getString("routineDone", "[]")); for (i in 0 until r.length()) routineDone += r.getString(i)
        }
        if (decideLists.isEmpty()) {
            // 舊版只有一組選項，搬進「午餐」
            val old = p.getString("decideOptions", null)
            decideLists += DecideList(1, "🍜 午餐", old ?: "火鍋\n拉麵\n便當\n滷肉飯\n義大利麵")
            decideLists += DecideList(2, "🥤 飲料", "珍珠奶茶\n紅茶\n綠茶\n咖啡\n果汁\n水就好")
            decideLists += DecideList(3, "🗺️ 週末去哪", "爬山\n看電影\n逛街\n咖啡廳\n在家耍廢")
            decideLists += DecideList(4, "🧹 誰做家事", "我\n你\n猜拳決定")
        }
        currentList = p.getLong("currentList", decideLists.first().id)
        noRepeat = p.getBoolean("noRepeat", false)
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
        runCatching {
            val o = JSONObject(p.getString("courses", "{}"))
            o.keys().forEach { k ->
                val c = o.getJSONObject(k)
                courses[k] = Course(c.getString("name"), c.optString("room"), c.optString("teacher"), c.optInt("color"))
            }
            val h = JSONArray(p.getString("runnerTop", "[]")); for (i in 0 until h.length()) runnerTop += h.getInt(i)
        }
        noClassDate = p.getString("noClassDate", "") ?: ""
        gameDate = p.getString("gameDate", "") ?: ""
        gameGiven = p.getInt("gameGiven", 0)
        idleSave = p.getString("idleSave", "") ?: ""
        idleSeen = p.getLong("idleSeen", 0L)
        homework += HomeworkLogic.prune(HomeworkLogic.decode(p.getString("homework", "") ?: ""), LocalDate.now())
        reports += ReportLogic.prune(ReportLogic.decode(p.getString("reports", "") ?: ""), LocalDate.now())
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
            .putString("decideLists", JSONArray().apply {
                decideLists.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("options", it.options)) }
            }.toString())
            .putLong("currentList", currentList)
            .putBoolean("noRepeat", noRepeat)
            .putString("drawn", JSONObject().apply { drawn.forEach { (k, v) -> put(k.toString(), JSONArray(v.toList())) } }.toString())
            .putString("routineDone", JSONArray(routineDone.filter { it.endsWith(today()) }).toString())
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
            .putString("courses", JSONObject().apply {
                courses.forEach { (k, c) -> put(k, JSONObject().put("name", c.name).put("room", c.room).put("teacher", c.teacher).put("color", c.color)) }
            }.toString())
            .putString("noClassDate", noClassDate)
            .putString("runnerTop", JSONArray(runnerTop.toList()).toString())
            .putString("idleSave", idleSave)
            .putLong("idleSeen", idleSeen)
            .putString("gameDate", gameDate)
            .putInt("gameGiven", gameGiven)
            .putString("homework", HomeworkLogic.encode(homework))
            .putString("reports", ReportLogic.encode(reports))
            .apply()
    }

    // ---- 各功能的動作 ----

    fun addReminder(ctx: Context, r: Reminder) { reminders += r; save(ctx); Reminders.schedule(ctx, r) }
    fun removeReminder(ctx: Context, r: Reminder) { reminders.removeAll { it.id == r.id }; save(ctx); Reminders.cancel(ctx, r) }

    // ---- 幫我決定 ----
    fun current(): DecideList? = decideLists.find { it.id == currentList } ?: decideLists.firstOrNull()
    fun updateList(ctx: Context, l: DecideList) {
        val i = decideLists.indexOfFirst { it.id == l.id }
        if (i >= 0) { if (decideLists[i].options != l.options) drawn.remove(l.id); decideLists[i] = l }
        save(ctx)
    }
    fun addList(ctx: Context, name: String) {
        val l = DecideList(System.currentTimeMillis(), name, "")
        decideLists += l; currentList = l.id; save(ctx)
    }
    fun removeList(ctx: Context, l: DecideList) {
        decideLists.removeAll { it.id == l.id }; drawn.remove(l.id)
        if (decideLists.isEmpty()) decideLists += DecideList(System.currentTimeMillis(), "清單", "")
        currentList = decideLists.first().id; save(ctx)
    }
    /** 從目前清單抽一個 */
    fun drawFromCurrent(ctx: Context): String? {
        val l = current() ?: return null
        val (pick, set) = DateMath.draw(l.optionList(), drawn[l.id] ?: emptySet(), noRepeat)
        drawn[l.id] = set; save(ctx)
        return pick
    }

    /** 作息：今天還沒做過就標記並回傳 true */
    fun once(ctx: Context, key: String): Boolean {
        val k = "$key:${today()}"
        if (k in routineDone) return false
        routineDone += k; save(ctx); return true
    }

    /** 重新從儲存讀一次（匯入備份後用） */
    fun reload(ctx: Context) {
        reminders.clear(); notes.clear(); countdowns.clear(); decideLists.clear(); drawn.clear(); routineDone.clear()
        courses.clear(); runnerTop.clear(); homework.clear(); reports.clear()
        loaded = false; load(ctx)
    }

    // ---- 課表 ----
    fun setCourse(ctx: Context, day: Int, period: Int, c: Course?) {
        val k = Timetable.key(day, period)
        if (c == null || c.name.isBlank()) courses.remove(k) else courses[k] = c
        save(ctx)
    }
    fun classOffToday() = noClassDate == today()

    // ---- 作業 ----
    fun addHomework(ctx: Context, h: Homework) { homework += h; save(ctx) }
    fun removeHomework(ctx: Context, h: Homework) { homework.removeAll { it.id == h.id }; save(ctx) }
    /** 打勾／取消打勾 */
    fun toggleHomework(ctx: Context, h: Homework) {
        val i = homework.indexOfFirst { it.id == h.id }
        if (i < 0) return
        homework[i] = h.copy(done = if (h.done == null) LocalDate.now() else null)
        save(ctx)
    }
    /** 每天清一次已完成的 */
    fun pruneHomework(ctx: Context) {
        val keep = HomeworkLogic.prune(homework.toList(), LocalDate.now())
        if (keep.size != homework.size) { homework.clear(); homework += keep; save(ctx) }
    }
    // ---- 報告 ----
    fun addReport(ctx: Context, r: Report) { reports += r; save(ctx) }
    fun removeReport(ctx: Context, r: Report) { reports.removeAll { it.id == r.id }; save(ctx) }
    fun updateReport(ctx: Context, r: Report) {
        val i = reports.indexOfFirst { it.id == r.id }
        if (i >= 0) { reports[i] = r; save(ctx) }
    }
    /** 點一格步驟 */
    fun toggleReportStep(ctx: Context, r: Report, step: Int) = updateReport(ctx, ReportLogic.toggle(r, step, LocalDate.now()))
    fun pruneReports(ctx: Context) {
        val keep = ReportLogic.prune(reports.toList(), LocalDate.now())
        if (keep.size != reports.size) { reports.clear(); reports += keep; save(ctx) }
    }
    /** 課表紅點、鞦韆卡片：作業加上還沒做完的報告 */
    fun dueThings(): List<Homework> = homework.toList() + ReportLogic.asHomework(reports.toList())
    fun toggleClassOff(ctx: Context) { noClassDate = if (classOffToday()) "" else today(); save(ctx) }

    // ---- 小遊戲 ----
    /** 快跑一場結束：記分數、加親密度。回傳 (名次 0–4 或 -1, 加了幾點) */
    fun runnerOver(ctx: Context, meters: Int, coins: Int): Pair<Int, Int> {
        val (list, rank) = GameReward.insert(runnerTop.toList(), meters)
        runnerTop.clear(); runnerTop += list
        if (gameDate != today()) { gameDate = today(); gameGiven = 0 }
        val add = GameReward.grant(GameReward.runnerPoints(meters, coins), gameGiven)
        gameGiven += add; affection += add
        save(ctx)
        return rank to add
    }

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
