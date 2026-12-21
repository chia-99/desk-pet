package tw.deskpet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextAlign
import java.time.LocalDate
import kotlin.math.cos
import kotlin.math.sin

/** 輪盤旁邊的重點卡：每一行文字，late = 過期（紅色） */
data class GlanceLine(val text: String, val late: Boolean = false)
data class Glance(val notes: List<GlanceLine>, val reminders: List<GlanceLine>, val homework: List<GlanceLine>, val reports: List<GlanceLine> = emptyList()) {
    val isEmpty get() = notes.isEmpty() && reminders.isEmpty() && homework.isEmpty() && reports.isEmpty()
}

/** 輪盤旁邊顯示什麼（不依賴 Android，方便測試） */
object WheelSideLogic {
    /** 「✏️ 編輯課表」小按鈕：在課表按鈕往圓心方向約一半的地方（相對中心，dp） */
    const val EDIT_AT = 0.55f
    /** 手指指著 ✏️ 時的 hover 值（不是任何一顆按鈕） */
    const val EDIT = -2
    const val EDIT_HIT = 28f

    /** 卡片的位置和大小（dp）：x, y 左上角，w 寬，maxH 最高 */
    data class CardSpot(val x: Float, val y: Float, val w: Float, val maxH: Float)

    /**
     * 卡片放哪裡才不會蓋到輪盤按鈕：輪盤另一側的空間夠（≥ 104dp）就放旁邊、跟輪盤中心對齊；
     * 不夠就放到輪盤上面或下面比較大的那塊。
     */
    fun cardSpot(cx: Float, cy: Float, n: Int, fanLeft: Boolean, sw: Float, sh: Float, wide: Boolean = false): CardSpot? {
        val r = wheelRadius(n).value
        val halfW = 31f + 6f; val halfH = 26f + 6f            // 按鈕一半大小＋一點空隙
        val margin = 10f; val top = 36f
        val side = if (fanLeft) cx - r - halfW - margin * 2 else sw - (cx + r + halfW) - margin * 2
        val above0 = cy - r - halfH - top - margin
        val below0 = sh - (cy + r + halfH) - margin * 2
        // 整週課表要寬：上面或下面放得下（≥ 120dp 高，可以捲）就優先放上下
        val roomyUpDown = wide && maxOf(above0, below0) >= 120f
        if (side >= 104f && !roomyUpDown) {
            val w = minOf(side, 170f)
            val maxH = minOf(320f, sh - top - margin)
            val y = (cy - 120f).coerceIn(top, maxOf(top, sh - maxH - margin))
            return CardSpot(if (fanLeft) margin else sw - w - margin, y, w, maxH)
        }
        val above = cy - r - halfH - top - margin
        val below = sh - (cy + r + halfH) - margin * 2
        val w = minOf(560f, sw - margin * 2)              // 上下：整排寬，三類並排
        val x = if (fanLeft) margin else sw - w - margin
        if (maxOf(above, below) < 70f) {
            // 上下都塞不下：旁邊還有一點空間就窄窄地放旁邊，不然就不顯示（不能蓋到按鈕）
            if (side < 72f) return null
            val maxH = minOf(320f, sh - top - margin)
            return CardSpot(if (fanLeft) margin else sw - side - margin, (cy - 120f).coerceIn(top, maxOf(top, sh - maxH - margin)), side, maxH)
        }
        return if (below >= above) CardSpot(x, cy + r + halfH + margin, w, below)
        else CardSpot(x, top + maxOf(0f, above - 260f), w, minOf(above, 260f))
    }

    fun editSpot(index: Int, n: Int, fanLeft: Boolean): Pair<Float, Float> {
        val (x, y) = wheelSlot(index, n, fanLeft)
        return Pair(x * EDIT_AT, y * EDIT_AT)
    }

    fun onEdit(fx: Float, fy: Float, index: Int, n: Int, fanLeft: Boolean): Boolean {
        if (index < 0) return false
        val (x, y) = editSpot(index, n, fanLeft)
        return (fx - x) * (fx - x) + (fy - y) * (fy - y) < EDIT_HIT * EDIT_HIT
    }

    /**
     * 便利貼：釘選的那張＋最新 1 張；提醒：今天接下來 2 個；作業：還沒交的最近 3 個。
     * @param reminders (下一次觸發 ms, 文字)
     */
    /** 整週預覽要顯示幾節：到有課的最後一節為止（至少 4 節，最多 periods 節） */
    fun weekRows(courses: Map<String, Course>, days: Int, periods: Int): Int {
        val last = courses.keys.mapNotNull { k -> k.split("-").let { (d, p) -> if (d.toInt() <= days) p.toInt() else null } }.maxOrNull() ?: 0
        return last.coerceIn(minOf(4, periods), periods.coerceAtLeast(1))
    }

    fun glance(
        notes: List<Note>, pinned: Long, reminders: List<Pair<Long, String>>, homework: List<Homework>,
        today: LocalDate, nowMs: Long, midnightMs: Long, reports: List<Report> = emptyList(),
    ): Glance {
        val pin = notes.find { it.id == pinned }
        val ns = (listOfNotNull(pin?.let { GlanceLine("📌 ${it.text}") }) +
            notes.filter { it.id != pinned }.take(1).map { GlanceLine(it.text) }).take(2)
        val rs = reminders.filter { it.first in (nowMs + 1) until midnightMs }.sortedBy { it.first }.take(2)
            .map { GlanceLine("${Timestamps.hhmm(it.first)} ${it.second}") }
        val hw = HomeworkLogic.sorted(homework.filter { it.done == null }, today).take(3).map { h ->
            val late = HomeworkLogic.overdue(h, today)
            GlanceLine(h.label() + if (late) "（過期）" else " " + HomeworkLogic.dueText(h, today).substringBefore(' '), late)
        }
        // 報告：還沒做完的最近 2 份，「自然 植物觀察報告 2/4 · 還有 3 天」
        val rp = ReportLogic.sorted(reports.filter { !it.complete }, today).take(2).map { r ->
            GlanceLine("${r.label()} ${ReportLogic.progress(r)} · ${ReportLogic.dueText(r, today)}", ReportLogic.overdue(r, today))
        }
        return Glance(ns, rs, hw, rp)
    }
}

/**
 * 輪盤外面那一層：另一邊的重點卡或課表預覽、課表按鈕內側的 ✏️。
 * cx, cy 是輪盤中心（dp）。
 */
@Composable
fun WheelSide(
    items: List<MenuItem>, cx: Dp, cy: Dp, fanLeft: Boolean, hover: Int, dark: Boolean,
    glance: Glance?, peek: Boolean, showEdit: Boolean, today: Int, nowMin: Int,
    onGlance: (Int) -> Unit, onEdit: () -> Unit,
) {
    val sw = LocalConfiguration.current.screenWidthDp.dp
    val sh = LocalConfiguration.current.screenHeightDp.dp
    val ink = if (dark) Color(0xFFF1E3D3) else Color(0xFF3B2A20)
    val card = if (dark) Color(0xFF2B2420) else Color(0xFFFFF8E7)
    val muted = if (dark) Color(0xFFB9ADA4) else Color(0xFF7A6E66)
    val head = if (dark) Color(0xFFFFB08A) else Color(0xFFA2531C)
    Box(Modifier.fillMaxSize()) {
        // 卡片放在輪盤的另一邊，不能蓋到按鈕：旁邊夠寬就放旁邊，不然放輪盤上面或下面
        val spot = WheelSideLogic.cardSpot(cx.value, cy.value, items.size, fanLeft, sw.value, sh.value, wide = peek)
            ?: WheelSideLogic.CardSpot(-9999f, 0f, 0f, 0f)
        val show = spot.w > 0f
        val mod = Modifier.offset(spot.x.dp, spot.y.dp).width(spot.w.dp).heightIn(max = spot.maxH.dp)
            .pxShadow(ink).background(card).border(3.dp, ink).padding(horizontal = 8.dp, vertical = 6.dp)
        val narrow = spot.w < 140f
        val wide = spot.w >= 300f
        if (!show) Unit
        else if (peek) TimetablePeek(mod, today, nowMin, ink, muted, head, narrow, week = spot.w >= 260f)
        else if (glance != null && !glance.isEmpty) {
            @Composable fun Section(title: String, lines: List<GlanceLine>, tab: Int, m: Modifier = Modifier) = Column(m) {
                Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = head, modifier = Modifier.padding(top = 3.dp))
                lines.forEach { l ->
                    HorizontalDivider(color = muted.copy(alpha = 0.25f))
                    Text(l.text, fontSize = if (narrow) 11.sp else 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (l.late) Color(0xFFE53935) else ink,
                        modifier = Modifier.fillMaxWidth().clickable { onGlance(tab) }.padding(vertical = 2.dp))
                }
            }
            val parts = listOf(Triple("📝 便利貼", glance.notes, MemoTabs.NOTE), Triple("⏰ 提醒", glance.reminders, MemoTabs.REMIND), Triple("📚 作業", glance.homework, MemoTabs.HOMEWORK), Triple("📑 報告", glance.reports, MemoTabs.REPORT))
                .filter { it.second.isNotEmpty() }
            if (wide) Row(mod, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                parts.forEach { (t, l, tab) -> Section(t, l, tab, Modifier.weight(1f)) }
            } else Column(mod.verticalScroll(rememberScrollState())) {
                parts.forEach { (t, l, tab) -> Section(t, l, tab) }
            }
        }
        // 課表按鈕內側的 ✏️
        val ti = items.indexOf(MenuItem.TIMETABLE)
        if (showEdit && ti >= 0) {
            val (ex, ey) = WheelSideLogic.editSpot(ti, items.size, fanLeft)
            val on = hover == WheelSideLogic.EDIT
            val size = if (on) 40.dp else 32.dp
            Box(
                Modifier.offset(cx + ex.dp - size / 2, cy + ey.dp - size / 2).size(size).pxShadow(ink, 3.dp)
                    .background(if (on) Orange else card).border(3.dp, ink).clickable(onClick = onEdit),
                contentAlignment = Alignment.Center,
            ) { Text("✏️", fontSize = if (on) 17.sp else 14.sp) }
        }
    }
}

/** 課表預覽：今天每一節，現在（或下一節）框起來，加上今天要交的作業 */
@Composable
private fun TimetablePeek(mod: Modifier, today: Int, nowMin: Int, ink: Color, muted: Color, head: Color, narrow: Boolean, week: Boolean = false) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val cfg = PetConfig.load(PetConfig.prefs(ctx))
    val times = cfg.periodTimes()
    val off = PetData.classOffToday()
    val slots = Timetable.todaySlots(PetData.courses, times, today)
    val now = Timetable.current(slots, nowMin)
    // 放得下（輪盤上面或下面的全寬卡）就顯示整週，側邊窄卡才只顯示今天
    if (week && PetData.courses.isNotEmpty()) { WeekPeek(mod, cfg, today, if (off) null else now?.period, ink, muted, head); return }
    Column(mod.verticalScroll(rememberScrollState())) {
        Text("📅 今天（${Timetable.DAY_NAMES.getOrElse(today - 1) { "" }}）", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ink)
        when {
            off -> Text("今天不上課 😴", fontSize = 12.sp, color = muted)
            slots.isEmpty() -> Text("今天沒有課", fontSize = 12.sp, color = muted)
            else -> slots.forEach { s ->
                val hi = s.period == now?.period
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 1.dp).then(if (hi) Modifier.background(Orange.copy(alpha = 0.22f)).border(2.dp, Orange) else Modifier)
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${s.period}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ink, modifier = Modifier.width(14.dp))
                    if (!narrow) Text(Timetable.hhmm(s.start), fontSize = 10.sp, color = muted, modifier = Modifier.width(36.dp))
                    Text((s.course.name + if (s.course.room.isBlank()) "" else " " + s.course.room), fontSize = 12.sp, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        val due = HomeworkLogic.dueOn(PetData.dueThings(), LocalDate.now())
        if (due.isNotEmpty()) Text("📚 要交：" + due.joinToString("、") { it.label() }, fontSize = 11.sp, color = head, maxLines = 2, modifier = Modifier.padding(top = 3.dp))
    }
}

/** 記事的分頁 */
object MemoTabs {
    const val HOMEWORK = 0
    const val REPORT = 1
    const val REMIND = 2
    const val NOTE = 3
    const val COUNTDOWN = 4
}

/** 整週的小課表：今天那欄橘框、現在這節粗框、有東西要交的格子打紅點 */
@Composable
private fun WeekPeek(mod: Modifier, cfg: PetConfig, today: Int, nowPeriod: Int?, ink: Color, muted: Color, head: Color) {
    val days = cfg.ttDays.coerceIn(1, 7)
    val times = cfg.periodTimes()
    val rows = WheelSideLogic.weekRows(PetData.courses, days, cfg.ttPeriods)
    val dots = HomeworkLogic.dotKeys(PetData.courses, PetData.dueThings())
    val line = muted.copy(alpha = 0.4f)
    Column(mod.verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("📅 本週課表", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = ink)
            Text(if (PetData.classOffToday()) "　今天不上課" else "　今天週${Timetable.DAY_NAMES.getOrElse(today - 1) { "" }}" + (nowPeriod?.let { "・第 $it 節框起來" } ?: ""),
                fontSize = 11.sp, color = muted, maxLines = 1)
        }
        Row(Modifier.padding(top = 3.dp)) {
            Spacer(Modifier.width(30.dp))
            for (d in 1..days) {
                val t = d == today
                Text("週${Timetable.DAY_NAMES[d - 1]}", Modifier.weight(1f).padding(horizontal = 1.dp).background(if (t) Orange else Color.Transparent),
                    fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (t) Color.White else ink, textAlign = TextAlign.Center)
            }
        }
        for (p in 1..rows) {
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$p", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ink, lineHeight = 11.sp)
                    times.getOrNull(p - 1)?.let { Text(Timetable.hhmm(it), fontSize = 8.sp, color = muted, lineHeight = 9.sp) }
                }
                for (d in 1..days) {
                    val k = Timetable.key(d, p)
                    val c = PetData.courses[k]
                    val t = d == today
                    val now = t && p == nowPeriod
                    Box(
                        Modifier.weight(1f).height(22.dp).padding(horizontal = 1.dp)
                            .background(if (c != null) Color(Timetable.COLORS[c.color.coerceIn(0, Timetable.COLORS.size - 1)]) else Color.Transparent)
                            .border(if (now) 3.dp else if (t) 2.dp else 1.dp, if (now) ink else if (t) Orange else line),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (c != null) Text(c.name, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Clip, color = Color(0xFF3B2A20),
                            fontWeight = if (now) FontWeight.Bold else FontWeight.Normal)
                        if (k in dots) Box(Modifier.align(Alignment.TopEnd).padding(2.dp).size(5.dp).background(Color(0xFFE53935)))
                    }
                }
            }
        }
        val due = HomeworkLogic.dueOn(PetData.homework.toList(), LocalDate.now()).map { "📚 " + it.label() } +
            ReportLogic.sorted(PetData.reports.filter { !it.complete && ReportLogic.daysLeft(it, LocalDate.now()) <= 3 }, LocalDate.now())
                .map { "📑 ${it.label()} ${ReportLogic.dueText(it, LocalDate.now())}" }
        if (due.isNotEmpty()) Text("要交：" + due.joinToString("　"), fontSize = 11.sp, color = head, maxLines = 2, modifier = Modifier.padding(top = 4.dp))
    }
}
