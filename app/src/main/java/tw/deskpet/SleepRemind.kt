package tw.deskpet

import java.time.LocalDate
import java.time.LocalDateTime

/**
 * 睡眠提醒的時間判斷（不依賴 Android，方便測試）。
 *
 * 提醒時段可以跨午夜（例如 23:30–01:00）：凌晨的部分算前一天的「睡眠日」，
 * 星期幾、「今天不再提醒」都以睡眠日為準。
 */
object SleepRemind {
    /** 每隔幾分鐘再提醒的選項；0 = 只提醒一次 */
    val INTERVALS = listOf(10, 15, 30, 0)
    const val ALL_DAYS = 0x7F
    /** 沒人按的話放大提醒停留幾秒 */
    const val SHOW_SEC = 60f

    /** 現在屬於哪一天的睡眠時段 */
    fun sleepDay(now: LocalDateTime, start: Int, end: Int): LocalDate {
        val m = now.hour * 60 + now.minute
        return if (start > end && m < end) now.toLocalDate().minusDays(1) else now.toLocalDate()
    }

    fun inWindow(now: LocalDateTime, start: Int, end: Int): Boolean {
        val m = now.hour * 60 + now.minute
        if (start == end) return m == start
        return PetConfig.inRange(m, start, end)
    }

    /** 星期一 = bit 0 … 星期日 = bit 6 */
    fun dayOn(days: Int, d: LocalDate) = days and (1 shl (d.dayOfWeek.value - 1)) != 0

    /**
     * 現在該不該跳出來提醒。
     * @param done  已經「今天不再提醒」的睡眠日（yyyy-MM-dd），沒有是空字串
     * @param nextAt 下次最早可以提醒的時間（epoch 分鐘），0 = 沒限制
     */
    fun due(now: LocalDateTime, start: Int, end: Int, days: Int, done: String, nextAt: Long): Boolean {
        if (!inWindow(now, start, end)) return false
        val day = sleepDay(now, start, end)
        if (day.toString() == done || !dayOn(days, day)) return false
        return epochMin(now) >= nextAt
    }

    fun epochMin(t: LocalDateTime): Long = t.toEpochSecond(java.time.ZoneOffset.UTC) / 60

    /** 跳出來以後：回傳新的 (done, nextAt) */
    fun afterShow(now: LocalDateTime, start: Int, end: Int, interval: Int, done: String): Pair<String, Long> =
        if (interval <= 0) sleepDay(now, start, end).toString() to 0L
        else done to epochMin(now) + interval

    /** 按「再 N 分鐘」：只提醒一次的設定也照樣 15 分鐘後再來 */
    fun snooze(now: LocalDateTime, interval: Int): Pair<String, Long> =
        "" to epochMin(now) + (if (interval > 0) interval else 15)

    /** 按「去睡了」或「今天不再提醒」 */
    fun skipToday(now: LocalDateTime, start: Int, end: Int): Pair<String, Long> =
        sleepDay(now, start, end).toString() to 0L
}
