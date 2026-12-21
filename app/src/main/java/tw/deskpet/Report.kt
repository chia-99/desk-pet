package tw.deskpet

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * 一份報告：哪一科、題目、繳交日、進度步驟（預設 找資料 → 寫初稿 → 修改 → 完成）。
 * done = 做完的步驟編號；finished = 全部做完的那天（隔天自動清掉）。
 */
data class Report(
    val id: Long, val course: String, val title: String, val due: LocalDate,
    val steps: List<String> = ReportLogic.DEFAULT_STEPS, val done: Set<Int> = emptySet(), val finished: LocalDate? = null,
) {
    fun label() = if (course.isBlank()) title else "$course $title"
    val doneCount get() = done.count { it in steps.indices }
    val complete get() = steps.isNotEmpty() && doneCount >= steps.size
    /** 下一步要做的（全做完是 null） */
    val nextStep get() = steps.indices.firstOrNull { it !in done }?.let { steps[it] }
}

/** 報告的計算（不依賴 Android，方便測試） */
object ReportLogic {
    val DEFAULT_STEPS = listOf("找資料", "寫初稿", "修改", "完成")
    /** 提前幾天提醒（加上當天早上） */
    val REMIND_DAYS = setOf(3L, 1L, 0L)

    fun daysLeft(r: Report, today: LocalDate) = ChronoUnit.DAYS.between(today, r.due)
    fun overdue(r: Report, today: LocalDate) = !r.complete && r.due.isBefore(today)
    fun pending(list: List<Report>) = list.count { !it.complete }

    /** 點一格步驟：做完 ↔ 沒做完；全部做完就記下完成日 */
    fun toggle(r: Report, step: Int, today: LocalDate): Report {
        val d = if (step in r.done) r.done - step else r.done + step
        val n = r.copy(done = d)
        return n.copy(finished = if (n.complete) (r.finished ?: today) else null)
    }

    /** 清單順序：沒做完的在上（過期最上面、再按繳交日），做完的放最下面 */
    fun sorted(list: List<Report>, today: LocalDate): List<Report> =
        list.sortedWith(compareBy<Report>({ it.complete }, { if (overdue(it, today)) 0 else 1 }, { it.due }, { it.id }))

    /** 做完超過一天的清掉 */
    fun prune(list: List<Report>, today: LocalDate) = list.filter { it.finished == null || !it.finished.isBefore(today) }

    /** 「下週」＝ 七天後 */
    fun nextWeek(today: LocalDate): LocalDate = today.plusDays(7)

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

    fun progress(r: Report) = "${r.doneCount}/${r.steps.size}"

    /** 提醒的一句話：「📑 自然 植物觀察報告 還有 3 天，進度 2/4（寫初稿）」 */
    fun remindLine(r: Report, today: LocalDate): String {
        val n = daysLeft(r, today)
        val whenTxt = when { n < 0 -> "已經過期 ${-n} 天"; n == 0L -> "今天要交"; n == 1L -> "明天要交"; else -> "還有 $n 天" }
        return "📑 ${r.label()} $whenTxt，進度 ${progress(r)}" + (r.nextStep?.let { "（$it）" } ?: "")
    }

    /** 今天早上要提醒的：還沒做完、剛好剩 3 天、1 天或今天交 */
    fun morningLines(list: List<Report>, today: LocalDate): List<String> =
        sorted(list, today).filter { !it.complete && daysLeft(it, today) in REMIND_DAYS }.map { remindLine(it, today) }

    /** 課表紅點、鞦韆卡片共用：把報告當成同一天要交的作業 */
    fun asHomework(list: List<Report>): List<Homework> =
        list.filter { !it.complete }.map { Homework(it.id, it.course, "📑" + it.title, it.due) }

    /** 存檔：一行一份，欄位用 tab；步驟用 | 分開，做完的步驟編號用逗號 */
    fun encode(list: List<Report>): String = list.joinToString("\n") { r ->
        listOf(
            r.id.toString(), clean(r.course), clean(r.title), r.due.toString(),
            r.steps.joinToString("|") { clean(it).replace('|', '/') }, r.done.sorted().joinToString(","), r.finished?.toString() ?: "",
        ).joinToString("\t")
    }

    fun decode(s: String): List<Report> = s.lines().mapNotNull { line ->
        val f = line.split("\t")
        if (f.size < 4) return@mapNotNull null
        runCatching {
            Report(
                f[0].toLong(), f[1], f[2], LocalDate.parse(f[3]),
                f.getOrNull(4)?.split("|")?.filter { it.isNotBlank() }?.ifEmpty { null } ?: DEFAULT_STEPS,
                f.getOrNull(5)?.split(",")?.mapNotNull { it.toIntOrNull() }?.toSet() ?: emptySet(),
                f.getOrNull(6)?.takeIf { it.isNotBlank() }?.let(LocalDate::parse),
            )
        }.getOrNull()
    }

    private fun clean(s: String) = s.replace('\t', ' ').replace('\n', ' ')
}
