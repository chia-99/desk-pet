package tw.deskpet

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 一份報告：哪一科、題目、繳交日；done = 完成的那天（沒完成是 null），隔天自動清掉。
 */
data class Report(val id: Long, val course: String, val title: String, val due: LocalDate, val done: LocalDate? = null) {
    fun label() = if (course.isBlank()) title else "$course $title"
    val complete get() = done != null
}

/** 報告的計算（不依賴 Android，方便測試） */
object ReportLogic {
    /** 提前幾天提醒（加上當天早上） */
    val REMIND_DAYS = setOf(3L, 1L, 0L)

    fun daysLeft(r: Report, today: LocalDate) = ChronoUnit.DAYS.between(today, r.due)
    fun overdue(r: Report, today: LocalDate) = !r.complete && r.due.isBefore(today)
    fun pending(list: List<Report>) = list.count { !it.complete }

    /** 打勾 ↔ 取消 */
    fun toggle(r: Report, today: LocalDate): Report = r.copy(done = if (r.done == null) today else null)

    /** 清單順序：沒完成的在上（過期最上面、再按繳交日），完成的放最下面 */
    fun sorted(list: List<Report>, today: LocalDate): List<Report> =
        list.sortedWith(compareBy<Report>({ it.complete }, { if (overdue(it, today)) 0 else 1 }, { it.due }, { it.id }))

    /** 完成超過一天的清掉 */
    fun prune(list: List<Report>, today: LocalDate) = list.filter { it.done == null || !it.done.isBefore(today) }

    /** 「下週」＝ 七天後 */
    fun nextWeek(today: LocalDate): LocalDate = today.plusDays(7)

    /**
     * 「第 n 次上課」：從明天開始，這科第 n 次上課的那天。
     * 課表上一週都沒有這科就當作 n 週後。
     */
    fun nthClassDate(courses: Map<String, Course>, name: String, today: LocalDate, days: Int, n: Int): LocalDate {
        val onDay = (1..7).filter { d -> d <= days && courses.any { (k, c) -> k.startsWith("$d-") && c.name == name } }.toSet()
        if (onDay.isEmpty()) return today.plusWeeks(n.toLong().coerceAtLeast(1))
        var left = n.coerceAtLeast(1)
        var d = today
        while (true) {
            d = d.plusDays(1)
            if (d.dayOfWeek.value in onDay && --left == 0) return d
        }
    }

    /** 右邊的小字：還有 N 天／明天交／今天交／過期 N 天／完成 */
    fun dueText(r: Report, today: LocalDate): String {
        if (r.complete) return "完成"
        val n = daysLeft(r, today)
        return when {
            n < 0 -> "過期 ${-n} 天"
            n == 0L -> "今天交"
            n == 1L -> "明天交"
            else -> "還有 $n 天"
        }
    }

    /** 繳交日：「週四 12/24」 */
    fun dayText(d: LocalDate) = "週${Timetable.DAY_NAMES[d.dayOfWeek.value - 1]} ${d.monthValue}/${d.dayOfMonth}"

    /** 提醒的一句話：「📑 自然 植物觀察報告 還有 3 天（週四交）」 */
    fun remindLine(r: Report, today: LocalDate): String {
        val n = daysLeft(r, today)
        return "📑 ${r.label()} " + when {
            n < 0 -> "已經過期 ${-n} 天"
            n == 0L -> "今天要交"
            n == 1L -> "明天要交"
            else -> "還有 $n 天（週${Timetable.DAY_NAMES[r.due.dayOfWeek.value - 1]}交）"
        }
    }

    /** 今天早上要提醒的：還沒完成、剛好剩 3 天、1 天或今天交 */
    fun morningLines(list: List<Report>, today: LocalDate): List<String> =
        sorted(list, today).filter { !it.complete && daysLeft(it, today) in REMIND_DAYS }.map { remindLine(it, today) }

    /** 課表紅點、鞦韆卡片共用：把報告當成同一天要交的作業 */
    fun asHomework(list: List<Report>): List<Homework> =
        list.filter { !it.complete }.map { Homework(it.id, it.course, "📑" + it.title, it.due) }

    /** 存檔：一行一份，欄位用 tab：id、科目、題目、繳交日、完成日 */
    fun encode(list: List<Report>): String = list.joinToString("\n") { r ->
        listOf(r.id.toString(), clean(r.course), clean(r.title), r.due.toString(), r.done?.toString() ?: "").joinToString("\t")
    }

    /** 也讀得懂舊格式（中間多了步驟、做完的步驟兩欄，第 7 欄才是完成日） */
    fun decode(s: String): List<Report> = s.lines().mapNotNull { line ->
        val f = line.split("\t")
        if (f.size < 4) return@mapNotNull null
        runCatching {
            val done = (if (f.size >= 7) f[6] else f.getOrNull(4))?.takeIf { it.isNotBlank() }?.let(LocalDate::parse)
            Report(f[0].toLong(), f[1], f[2], LocalDate.parse(f[3]), done)
        }.getOrNull()
    }

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')
}
