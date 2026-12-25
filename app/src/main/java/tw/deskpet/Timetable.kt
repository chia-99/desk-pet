package tw.deskpet

/** 一格課：課名、教室、老師、顏色（Timetable.COLORS 的第幾個） */
data class Course(val name: String, val room: String = "", val teacher: String = "", val color: Int = 0)

/** 課表的計算（不依賴 Android，方便測試）。星期 1 = 週一 … 7 = 週日，節次從 1 開始 */
object Timetable {
    /** 預設每節開始時間（一天中的第幾分鐘） */
    val DEFAULT_TIMES = listOf(8 * 60 + 10, 9 * 60 + 10, 10 * 60 + 10, 11 * 60 + 10, 13 * 60 + 10, 14 * 60 + 10, 15 * 60 + 10, 16 * 60 + 10)
    /** 格子顏色：粉橘、粉藍、粉綠、粉紫、粉黃 */
    val COLORS = listOf(0xFFFFE0CC, 0xFFD6EAFF, 0xFFDDF3DC, 0xFFEADFFB, 0xFFFFF3C4).map { it.toInt() }
    val DAY_NAMES = listOf("一", "二", "三", "四", "五", "六", "日")
    val REMIND_CHOICES = listOf(0, 5, 10, 15)
    const val MAX_PERIODS = 12

    fun key(day: Int, period: Int) = "$day-$period"

    /** 每節開始時間：存成 "490,550,…"，不夠的往後每節加 60 分 */
    fun times(csv: String, periods: Int): List<Int> {
        val parsed = csv.split(",").mapNotNull { it.trim().toIntOrNull() }
        val out = ArrayList<Int>()
        for (i in 0 until periods.coerceIn(1, MAX_PERIODS)) {
            out += parsed.getOrNull(i) ?: DEFAULT_TIMES.getOrNull(i) ?: ((out.lastOrNull() ?: (8 * 60)) + 60)
        }
        return out
    }

    fun timesCsv(times: List<Int>) = times.joinToString(",")

    data class Slot(val period: Int, val start: Int, val course: Course)

    /** 今天還沒開始的下一節課（含現在這一分鐘開始的）；今天不上課或沒課回傳 null */
    fun next(courses: Map<String, Course>, times: List<Int>, day: Int, nowMin: Int, days: Int, off: Boolean = false): Slot? {
        if (off || day > days) return null
        return times.withIndex().firstNotNullOfOrNull { (i, t) ->
            val c = courses[key(day, i + 1)]
            if (c != null && c.name.isNotBlank() && t >= nowMin) Slot(i + 1, t, c) else null
        }
    }

    /** 上課前 remind 分鐘內、還沒開始的課（每分鐘檢查一次，配合「今天只提醒一次」） */
    fun due(courses: Map<String, Course>, times: List<Int>, day: Int, nowMin: Int, days: Int, remind: Int, off: Boolean = false): Slot? {
        if (remind <= 0) return null
        val n = next(courses, times, day, nowMin + 1, days, off) ?: return null
        return if (n.start - nowMin in 1..remind) n else null
    }

    /** 寵物說的話：「📘 5 分鐘後上課 數學 302 教室」 */
    fun line(s: Slot, nowMin: Int): String {
        val room = if (s.course.room.isBlank()) "" else " ${s.course.room} 教室"
        return "📘 ${s.start - nowMin} 分鐘後上課 ${s.course.name}$room"
    }

    /** 今天有課的每一節（照節次排） */
    fun todaySlots(courses: Map<String, Course>, times: List<Int>, day: Int): List<Slot> =
        times.mapIndexedNotNull { i, t -> courses[key(day, i + 1)]?.let { Slot(i + 1, t, it) } }

    /** 現在這一節（上課中：開始後 50 分鐘內），不在上課就是下一節 */
    fun current(slots: List<Slot>, nowMin: Int): Slot? =
        slots.lastOrNull { nowMin >= it.start && nowMin < it.start + 50 } ?: slots.firstOrNull { it.start > nowMin }

    fun hhmm(m: Int) = "%02d:%02d".format((m / 60) % 24, m % 60)
}

/** 鞦韆下掛的一張卡片 */
data class SwingCard(val text: String, val at: Int, val kind: Int) {
    companion object { const val REMIND = 0; const val CLASS = 1; const val HOMEWORK = 2 }
}

object SwingCards {
    /**
     * 今天接下來的提醒（最多 3 張），有課表的話第一張是下一節課。
     * @param reminders (觸發時間 ms, 文字)
     * @param homework 今天要交的作業（綠色卡片，排在下一節課後面）
     */
    fun build(next: Timetable.Slot?, reminders: List<Pair<Long, String>>, nowMs: Long, midnightMs: Long, nowMin: Int, homework: List<String> = emptyList()): List<SwingCard> {
        val out = ArrayList<SwingCard>()
        next?.let { out += SwingCard("第${it.period}節 ${it.course.name} ${it.course.room}".trim(), it.start, SwingCard.CLASS) }
        homework.forEach { out += SwingCard("要交 $it", -1, SwingCard.HOMEWORK) }
        reminders.filter { it.first in (nowMs + 1) until midnightMs }.sortedBy { it.first }.forEach { (t, text) ->
            val m = nowMin + ((t - nowMs + 59_999) / 60_000).toInt()
            out += SwingCard("${Timestamps.hhmm(t)} $text", m, SwingCard.REMIND)
        }
        return out.take(3)
    }

    /** 快到了（5 分鐘內）：卡片變橘色、晃動 */
    fun soon(c: SwingCard, nowMin: Int) = c.kind != SwingCard.HOMEWORK && c.at - nowMin in 0..5

    /** 太長的字省略 */
    fun clip(s: String, max: Int = 11) = if (s.length <= max) s else s.take(max - 1) + "…"
}

/** 全 App 統一的日期寫法：「12/25（五）· 還有 3 天」 */
object DateText {
    /** 「12/25（五）」 */
    fun day(d: java.time.LocalDate) = "${d.monthValue}/${d.dayOfMonth}（${Timetable.DAY_NAMES[d.dayOfWeek.value - 1]}）"
    /** 「今天」「還有 3 天」「過期 2 天」 */
    fun left(d: java.time.LocalDate, today: java.time.LocalDate, past: String = "過期"): String {
        val n = java.time.temporal.ChronoUnit.DAYS.between(today, d)
        return when { n < 0 -> "$past ${-n} 天"; n == 0L -> "今天"; else -> "還有 $n 天" }
    }
    /** 「12/25（五）· 還有 3 天」 */
    fun of(d: java.time.LocalDate, today: java.time.LocalDate, past: String = "過期") = "${day(d)}· ${left(d, today, past)}"
}

object Timestamps {
    fun hhmm(ms: Long): String {
        val t = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
        return "%02d:%02d".format(t.hour, t.minute)
    }
}
