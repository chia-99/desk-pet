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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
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

/** 輪盤旁邊的重點卡：每一項的文字，sub = 下面一行小字的日期，late = 過期（紅色） */
data class GlanceLine(val text: String, val late: Boolean = false, val sub: String? = null)
data class Glance(
    val notes: List<GlanceLine>, val reminders: List<GlanceLine>, val homework: List<GlanceLine>,
    val reports: List<GlanceLine> = emptyList(), val countdowns: List<GlanceLine> = emptyList(),
) {
    val isEmpty get() = notes.isEmpty() && reminders.isEmpty() && homework.isEmpty() && reports.isEmpty() && countdowns.isEmpty()
}

/** 輪盤旁邊顯示什麼（不依賴 Android，方便測試） */
object WheelSideLogic {
    /** 「✏️ 編輯課表」小按鈕：在課表按鈕往圓心方向約一半的地方（相對中心，dp） */
    const val EDIT_AT = 0.55f
    /** 手指指著 ✏️ 時的 hover 值（不是任何一顆按鈕） */
    const val EDIT = -2
    const val EDIT_HIT = 28f
    /** 倒數日幾天內會出現在重點卡 */
    const val COUNTDOWN_DAYS = 30L

    /** 卡片的位置和大小（dp）：x, y 左上角，w 寬，maxH 最高 */
    data class CardSpot(val x: Float, val y: Float, val w: Float, val maxH: Float)

    /** 輪盤旁邊兩張卡：week = 看課表時的整週課表；glance = 重點卡（null = 看課表時接在課表下面）；maxScale = 重點卡最多放多大 */
    data class PeekLayout(val week: CardSpot?, val glance: CardSpot?, val maxScale: Float = SCALE_MAX)

    /** 重點卡大小：100% 時側欄寬 [SIDE_W] dp */
    const val SIDE_W = 160f
    const val SCALE_MIN = 0.8f
    const val SCALE_MAX = 1.5f

    /**
     * 打開輪盤時就一次決定好兩張卡的位置，看課表時重點卡不用移動：
     * 整週課表放輪盤上下比較大的那邊（全寬）；重點卡放輪盤另一側（側邊 ≥ 72dp），
     * 高度只用課表沒佔到的那一段，所以兩張不會疊到。側邊太窄才放到上下另一邊。
     */
    fun sideLayout(cx: Float, cy: Float, n: Int, fanLeft: Boolean, sw: Float, sh: Float, scale: Float = 1f): PeekLayout {
        val r = wheelRadius(n).value
        val halfW = 31f + 6f; val halfH = 26f + 6f            // 按鈕一半大小＋一點空隙
        val margin = 10f; val top = 36f
        val side = if (fanLeft) cx - r - halfW - margin * 2 else sw - (cx + r + halfW) - margin * 2
        val above = cy - r - halfH - top - margin
        val below = sh - (cy + r + halfH) - margin * 2
        val w = minOf(560f, sw - margin * 2)
        val x = if (fanLeft) margin else sw - w - margin
        val belowSpot = CardSpot(x, cy + r + halfH + margin, w, below)
        fun aboveSpot(h: Float) = CardSpot(x, top + maxOf(0f, above - h), w, h)
        val weekBelow = below >= above
        val week = when {
            maxOf(above, below) < 120f -> null
            weekBelow -> belowSpot
            else -> aboveSpot(minOf(above, 320f))
        }
        // 拖大重點卡最多到輪盤按鈕旁邊（側欄寬度放得下的大小）
        val maxScale = (side / SIDE_W).coerceIn(SCALE_MIN, SCALE_MAX)
        if (side >= 72f) {
            val gw = minOf(side, SIDE_W * scale.coerceIn(SCALE_MIN, SCALE_MAX))
            val bandTop = if (week != null && !weekBelow) week.y + week.maxH + margin else top
            val bandBot = if (week != null && weekBelow) week.y - margin else sh - margin
            // 側欄可以高一點（五類都放得下），往上挪讓整張都在課表上面那段
            val h = minOf(440f * maxOf(1f, scale), bandBot - bandTop)
            if (h >= 70f) {
                val y = (cy - 160f).coerceIn(bandTop, maxOf(bandTop, bandBot - h))
                return PeekLayout(week, CardSpot(if (fanLeft) margin else sw - gw - margin, y, gw, h), maxScale)
            }
        }
        // 側邊放不下：重點卡放上下的另一邊；也放不下就看課表時接在課表下面
        val other = if (week == null) maxOf(above, below) else if (weekBelow) above else below
        val otherBelow = if (week == null) below >= above else !weekBelow
        if (other < 70f) return PeekLayout(week, null, SCALE_MAX)
        return PeekLayout(week, if (otherBelow) belowSpot else aboveSpot(minOf(above, 260f)), SCALE_MAX)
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
        countdowns: List<Countdown> = emptyList(),
    ): Glance {
        val pin = notes.find { it.id == pinned }
        val ns = (listOfNotNull(pin?.let { GlanceLine("📌 ${it.text}") }) +
            notes.filter { it.id != pinned }.take(1).map { GlanceLine(it.text) }).take(2)
        val rs = reminders.filter { it.first in (nowMs + 1) until midnightMs }.sortedBy { it.first }.take(2)
            .map { GlanceLine(it.second, sub = "${DateText.day(today)} ${Timestamps.hhmm(it.first)} · 今天") }
        val hw = HomeworkLogic.sorted(homework.filter { it.done == null }, today).take(3).map { h ->
            val late = HomeworkLogic.overdue(h, today)
            GlanceLine(h.label(), late, DateText.of(h.due, today))
        }
        // 報告：還沒完成的最近 2 份，下面一行「12/25（五）· 還有 3 天」
        val rp = ReportLogic.sorted(reports.filter { !it.complete }, today).take(2).map { r ->
            GlanceLine(r.label(), ReportLogic.overdue(r, today), DateText.of(r.due, today))
        }
        // 倒數：30 天內最近的 2 個，當天加 🎉
        val cd = countdowns.map { it to DateMath.daysLeft(it, today) }.filter { it.second in 0..COUNTDOWN_DAYS }
            .sortedBy { it.second }.take(2)
            .map { (c, d) -> GlanceLine(if (d == 0L) "${c.name} 🎉" else c.name, sub = DateText.of(today.plusDays(d), today)) }
        return Glance(ns, rs, hw, rp, cd)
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
    scale: Float = 1f, onScale: ((Float) -> Unit)? = null,
) {
    // 重點卡大小：拖右下角 ◢ 時跟著變，放開才存（onScale = null 不能拖，例如手指正在滑選功能）
    var s by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(scale) }
    val sw = LocalConfiguration.current.screenWidthDp.dp
    val sh = LocalConfiguration.current.screenHeightDp.dp
    val ink = if (dark) Color(0xFFF1E3D3) else Color(0xFF3B2A20)
    val card = if (dark) Color(0xFF2B2420) else Color(0xFFFFF8E7)
    val muted = if (dark) Color(0xFFB9ADA4) else Color(0xFF7A6E66)
    val head = if (dark) Color(0xFFFFB08A) else Color(0xFFA2531C)
    Box(Modifier.fillMaxSize()) {
        // 卡片放在輪盤的另一邊，不能蓋到按鈕：旁邊夠寬就放旁邊，不然放輪盤上面或下面
        fun boxMod(spot: WheelSideLogic.CardSpot) = Modifier.offset(spot.x.dp, spot.y.dp).width(spot.w.dp).heightIn(max = spot.maxH.dp)
            .pxShadow(ink).background(card).border(3.dp, ink).padding(horizontal = 8.dp, vertical = 6.dp)
        val parts = if (glance == null || glance.isEmpty) emptyList() else listOf(
            Triple("📝 便利貼", glance.notes, MemoTabs.NOTE), Triple("⏰ 提醒", glance.reminders, MemoTabs.REMIND),
            Triple("📚 作業", glance.homework, MemoTabs.HOMEWORK), Triple("📑 報告", glance.reports, MemoTabs.REPORT),
            Triple("⏳ 倒數", glance.countdowns, MemoTabs.COUNTDOWN),
        ).filter { it.second.isNotEmpty() }
        val red = Color(0xFFE53935)
        // 兩張卡的位置打開時就決定好：看課表時重點卡不動，課表出現在上面或下面
        val lay = WheelSideLogic.sideLayout(cx.value, cy.value, items.size, fanLeft, sw.value, sh.value, s)
        // 字的大小跟著重點卡；側欄窄的時候不能比放得下的還大
        val eff = s.coerceAtMost(maxOf(WheelSideLogic.SCALE_MIN, lay.maxScale))
        @Composable fun Section(title: String, lines: List<GlanceLine>, tab: Int, narrow: Boolean, m: Modifier = Modifier) = Column(m) {
            val k = if (narrow) eff * 0.92f else eff
            Text(title, fontSize = (12 * k).sp, fontWeight = FontWeight.Bold, color = head, modifier = Modifier.padding(top = 3.dp))
            lines.forEach { l ->
                HorizontalDivider(color = muted.copy(alpha = 0.25f))
                Column(Modifier.fillMaxWidth().clickable { onGlance(tab) }.padding(vertical = 2.dp)) {
                    Text(l.text, fontSize = (12 * k).sp, lineHeight = (15 * k).sp, maxLines = if (narrow) 2 else 1, overflow = TextOverflow.Ellipsis, color = if (l.late) red else ink)
                    // 日期一定要看得完整：側欄窄時「12/25（五）」和「還有 3 天」分兩行
                    l.sub?.let { sub ->
                        val subs = if (narrow) sub.split("· ") else listOf(sub)
                        subs.forEach { Text(it, fontSize = (10 * k).sp, lineHeight = (12 * k).sp, maxLines = 1, softWrap = false, color = if (l.late) red else muted) }
                    }
                }
            }
        }
        @Composable fun GlanceCard(spot: WheelSideLogic.CardSpot) {
            val narrow = spot.w < 140f
            val leftCard = spot.x + spot.w / 2 < sw.value / 2
            Box(Modifier.offset(spot.x.dp, spot.y.dp).width(spot.w.dp).heightIn(max = spot.maxH.dp)) {
                val face = Modifier.fillMaxWidth().pxShadow(ink).background(card).border(3.dp, ink).padding(horizontal = 8.dp, vertical = 6.dp)
                if (spot.w >= 300f) Row(face, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    parts.forEach { (t, l, tab) -> Section(t, l, tab, narrow, Modifier.weight(1f)) }
                } else Column(face.verticalScroll(rememberScrollState())) {
                    parts.forEach { (t, l, tab) -> Section(t, l, tab, narrow) }
                }
                // 右下角（卡片在右邊時是左下角）◢：拖它調大小
                if (onScale != null) Box(
                    Modifier.align(if (leftCard) Alignment.BottomEnd else Alignment.BottomStart).size(26.dp)
                        .background(Orange).border(2.dp, ink)
                        .pointerInput(Unit) {
                            detectDragGestures(onDragEnd = { onScale(s) }) { ch, d ->
                                ch.consume()
                                val dx = (if (leftCard) d.x else -d.x) / density
                                s = (s + (dx + d.y / density * 0.5f) / WheelSideLogic.SIDE_W)
                                    .coerceIn(WheelSideLogic.SCALE_MIN, maxOf(WheelSideLogic.SCALE_MIN, lay.maxScale))
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) { Text(if (leftCard) "◢" else "◣", fontSize = 13.sp, color = Color.White) }
            }
        }
        if (peek) {
            val spot = lay.week ?: lay.glance
            if (spot != null) {
                val append = (lay.week == null || lay.glance == null) && parts.isNotEmpty()
                TimetablePeek(boxMod(spot), today, nowMin, ink, muted, head, spot.w < 140f, week = spot.w >= 260f) {
                    if (append) {
                        HorizontalDivider(color = ink, thickness = 2.dp, modifier = Modifier.padding(top = 6.dp))
                        parts.forEach { (t, l, tab) -> Section(t, l, tab, spot.w < 140f) }
                    }
                }
            }
            if (lay.week != null && lay.glance != null && parts.isNotEmpty()) GlanceCard(lay.glance)
        } else if (parts.isNotEmpty()) {
            (lay.glance ?: lay.week)?.let { GlanceCard(it) }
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
private fun TimetablePeek(mod: Modifier, today: Int, nowMin: Int, ink: Color, muted: Color, head: Color, narrow: Boolean, week: Boolean = false, extra: @Composable ColumnScope.() -> Unit = {}) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val cfg = PetConfig.load(PetConfig.prefs(ctx))
    val times = cfg.periodTimes()
    val off = PetData.classOffToday()
    val slots = Timetable.todaySlots(PetData.courses, times, today)
    val now = Timetable.current(slots, nowMin)
    // 放得下（輪盤上面或下面的全寬卡）就顯示整週，側邊窄卡才只顯示今天
    if (week && PetData.courses.isNotEmpty()) { WeekPeek(mod, cfg, today, if (off) null else now?.period, ink, muted, head, extra); return }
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
         extra()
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
private fun WeekPeek(mod: Modifier, cfg: PetConfig, today: Int, nowPeriod: Int?, ink: Color, muted: Color, head: Color, extra: @Composable ColumnScope.() -> Unit) {
    val days = cfg.ttDays.coerceIn(1, 7)
    val times = cfg.periodTimes()
    val rows = WheelSideLogic.weekRows(PetData.courses, days, cfg.ttPeriods)
    val dots = HomeworkLogic.dotKeys(PetData.courses, PetData.dueThings())
    // 完全不透明：空格也填實心底色，格線用實色
    val darkCard = ink.luminance() > 0.5f
    val line = if (darkCard) Color(0xFF6A5A4E) else Color(0xFFB9A88F)
    val empty = if (darkCard) Color(0xFF3A302A) else Color(0xFFEFE4CF)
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
                        Modifier.weight(1f).height(20.dp).padding(horizontal = 1.dp)
                            .background(if (c != null) Color(Timetable.COLORS[c.color.coerceIn(0, Timetable.COLORS.size - 1)]) else empty)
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
        val td = LocalDate.now()
        val due = HomeworkLogic.dueOn(PetData.homework.toList(), td).map { "📚 ${it.label()} ${DateText.of(it.due, td)}" } +
            ReportLogic.sorted(PetData.reports.filter { !it.complete && ReportLogic.daysLeft(it, td) <= 3 }, td)
                .map { "📑 ${it.label()} ${DateText.of(it.due, td)}" }
        if (due.isNotEmpty()) Text("要交：" + due.joinToString("　"), fontSize = 10.sp, lineHeight = 12.sp, color = head, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
        extra()
    }
}
