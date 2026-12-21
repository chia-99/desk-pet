package tw.deskpet

import java.time.LocalDate

/**
 * 一份作業：哪一堂課（課名）、內容、繳交日；done = 完成的那天（沒完成是 null）。
 * 完成的作業隔天自動清掉。
 */
data class Homework(val id: Long, val course: String, val text: String, val due: LocalDate, val done: LocalDate? = null) {
    fun label() = if (course.isBlank()) text else "$course $text"
}

/** 作業的計算（不依賴 Android，方便測試） */
object HomeworkLogic {
    /**
     * 「下次上這堂課」是哪一天：從明天開始找，星期幾的課表裡有同名的課就是那天；
     * 課表上找不到就當作一週後。
     */
    fun nextClassDate(courses: Map<String, Course>, name: String, today: LocalDate, days: Int): LocalDate {
        val onDay = (1..7).associateWith { d -> d <= days && courses.any { (k, c) -> k.startsWith("$d-") && c.name == name } }
        for (i in 1..7) {
            val d = today.plusDays(i.toLong())
            if (onDay[d.dayOfWeek.value] == true) return d
        }
        return today.plusDays(7)
    }

    /** 課表上有的科目（照星期一第一節開始的順序，不重複） */
    fun subjects(courses: Map<String, Course>): List<String> =
        courses.entries.map { (k, c) -> k.split("-").let { (d, p) -> Triple(d.toInt(), p.toInt(), c.name) } }
            .sortedWith(compareBy({ it.first }, { it.second })).map { it.third }.filter { it.isNotBlank() }.distinct()

    /** 繳交日：0 下次上課、1 明天、2 指定的月日（已經過了就算明年） */
    fun pickDue(mode: Int, today: LocalDate, nextClass: LocalDate, month: Int, day: Int): LocalDate = when (mode) {
        0 -> nextClass
        1 -> today.plusDays(1)
        else -> {
            val ym = java.time.YearMonth.of(today.year, month)
            val d = LocalDate.of(today.year, month, day.coerceIn(1, ym.lengthOfMonth()))
            if (d.isBefore(today)) d.plusYears(1) else d
        }
    }

    /** 清單順序：過期沒交的最上面，再按繳交日；完成的放最下面 */
    fun sorted(list: List<Homework>, today: LocalDate): List<Homework> =
        list.sortedWith(compareBy<Homework>({ it.done != null }, { if (it.done == null && it.due.isBefore(today)) 0 else 1 }, { it.due }, { it.id }))

    /** 過了一天的「已完成」清掉 */
    fun prune(list: List<Homework>, today: LocalDate): List<Homework> = list.filter { it.done == null || !it.done.isBefore(today) }

    fun overdue(h: Homework, today: LocalDate) = h.done == null && h.due.isBefore(today)
    fun dueOn(list: List<Homework>, date: LocalDate) = list.filter { it.done == null && it.due == date }
    /** 還沒交的作業數 */
    fun pending(list: List<Homework>) = list.count { it.done == null }
    /** 有沒交作業的課名（課表格子打紅點用） */
    fun pendingCourses(list: List<Homework>): Set<String> = list.filter { it.done == null }.map { it.course }.toSet()

    /**
     * 課表上要打紅點的格子：作業繳交那天的那堂課（同一天有兩節就點第一節）。
     * 繳交日那天課表上沒有這堂課的，點在這堂課這週的第一格。
     */
    fun dotKeys(courses: Map<String, Course>, list: List<Homework>): Set<String> {
        fun slots(name: String) = courses.filter { it.value.name == name }.keys
            .map { k -> k.split("-").let { (d, p) -> Triple(k, d.toInt(), p.toInt()) } }
        return list.filter { it.done == null }.mapNotNull { h ->
            val all = slots(h.course)
            val day = h.due.dayOfWeek.value
            (all.filter { it.second == day }.minByOrNull { it.third } ?: all.minWithOrNull(compareBy({ it.second }, { it.third })))?.first
        }.toSet()
    }

    /** 清單右邊的小字：過期 N 天／今天／明天／週四 12/23 */
    fun dueText(h: Homework, today: LocalDate): String {
        if (h.done != null) return "完成"
        val n = java.time.temporal.ChronoUnit.DAYS.between(today, h.due)
        return when {
            n < 0 -> "過期 ${-n} 天"
            n == 0L -> "今天"
            n == 1L -> "明天 ${h.due.monthValue}/${h.due.dayOfMonth}"
            else -> "週${Timetable.DAY_NAMES[h.due.dayOfWeek.value - 1]} ${h.due.monthValue}/${h.due.dayOfMonth}"
        }
    }

    /** 前一天晚上：明天要交什麼；沒有就 null */
    fun eveningLine(list: List<Homework>, today: LocalDate): String? {
        val hw = dueOn(list, today.plusDays(1)).ifEmpty { return null }
        return "📚 明天要交：\n" + hw.joinToString("\n") { it.label() }
    }

    /** 當天早上：今天要交什麼（加上過期沒交的） */
    fun morningLine(list: List<Homework>, today: LocalDate): String? {
        val hw = list.filter { it.done == null && !it.due.isAfter(today) }.ifEmpty { return null }
        return "📚 今天要交：\n" + hw.joinToString("\n") { it.label() + if (it.due.isBefore(today)) "（過期了！）" else "" }
    }

    /** 上課前提醒多加一句：這堂課今天要交的 */
    fun classExtra(list: List<Homework>, course: String, today: LocalDate): String? {
        val hw = list.filter { it.done == null && it.course == course && !it.due.isAfter(today) }.ifEmpty { return null }
        return "📚 要交：" + hw.joinToString("、") { it.text }
    }

    /** 存檔格式：一行一份，欄位用 tab 分開（不用 org.json，單元測試也能跑） */
    fun encode(list: List<Homework>): String = list.joinToString("\n") {
        listOf(it.id.toString(), clean(it.course), clean(it.text), it.due.toString(), it.done?.toString() ?: "").joinToString("\t")
    }

    fun decode(s: String): List<Homework> = s.lines().mapNotNull { line ->
        val f = line.split("\t")
        if (f.size < 4) return@mapNotNull null
        runCatching {
            Homework(f[0].toLong(), f[1], f[2], LocalDate.parse(f[3]), f.getOrNull(4)?.takeIf { it.isNotBlank() }?.let(LocalDate::parse))
        }.getOrNull()
    }

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')
}
