package tw.deskpet

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.cos
import kotlin.math.sin

/** 面板要叫寵物做的事 */
interface PanelHost {
    fun say(text: String)
    fun cheer()
    fun close()
    fun dragBy(dx: Float, dy: Float)
    /** 打開小遊戲："runner" 快跑、"idle" 掛機打怪 */
    fun startGame(id: String) {}
}

val Orange = Color(0xFFD9622B)

@Composable
fun PetTheme(dark: Boolean = false, content: @Composable () -> Unit) = MaterialTheme(
    // 像素風：米白底、深咖啡字和框、橘色重點；所有形狀都是方角
    colorScheme = if (dark) darkColorScheme(
        primary = Color(0xFFFF8A50), onPrimary = Color(0xFF3B1500), secondary = Color(0xFF80CBC4),
        surface = Px.FaceDark, onSurface = Px.InkDark, surfaceVariant = Color(0xFF3A302A), onSurfaceVariant = Px.MutedDark,
        background = Px.PageDark, onBackground = Px.InkDark, outline = Px.InkDark, outlineVariant = Color(0xFF5A4C42),
        surfaceContainer = Px.FaceDark, surfaceContainerHigh = Px.FaceDark, surfaceContainerHighest = Color(0xFF3A302A),
        surfaceContainerLow = Px.FaceDark, secondaryContainer = Color(0xFF5A3A28),
    ) else lightColorScheme(
        primary = Orange, secondary = Color(0xFF2E7D6B),
        surface = Px.Face, onSurface = Px.Ink, surfaceVariant = Px.Page, onSurfaceVariant = Px.Muted,
        background = Px.Page, onBackground = Px.Ink, outline = Px.Ink, outlineVariant = Color(0xFFD8C9B0),
        surfaceContainer = Px.Face, surfaceContainerHigh = Px.Face, surfaceContainerHighest = Px.Page,
        surfaceContainerLow = Px.Face, secondaryContainer = Color(0xFFFBD9C6),
    ),
    shapes = Px.Shapes,
    content = content,
)

private val Cream @Composable get() = MaterialTheme.colorScheme.surfaceVariant
private val Muted @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
private val dark @Composable get() = MaterialTheme.colorScheme.surface.luminance() < 0.5f

// ================= 面板外框 =================

@Composable
fun PanelFrame(item: MenuItem, host: PanelHost, content: @Composable ColumnScope.() -> Unit) {
    PxCard(
        Modifier.width(if (item == MenuItem.TIMETABLE) 340.dp else 304.dp).padding(6.dp),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().pointerInput(Unit) {
                    detectDragGestures { change, d -> change.consume(); host.dragBy(d.x, d.y) }
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${item.icon} ${item.label}", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Text("✕", fontSize = 18.sp, modifier = Modifier.clip(CircleShape).clickable { host.close() }.padding(6.dp))
            }
            content()
        }
    }
}

@Composable
fun Panel(item: MenuItem, host: PanelHost, waterGoal: Int, ttEdit: Boolean = false) = PanelFrame(item, host) {
    when (item) {
        MenuItem.MEMO -> MemoPanel(host)
        MenuItem.CALC -> CalcPanel(host)
        MenuItem.DECIDE -> DecidePanel(host)
        MenuItem.WATER -> WaterPanel(host, waterGoal)
        MenuItem.FEED -> FeedPanel(host)
        MenuItem.TORCH -> TorchPanel(host)
        MenuItem.MARQUEE -> MarqueePanel(host)
        MenuItem.TIMETABLE -> TimetablePanel(host, edit = ttEdit)
        MenuItem.GAME -> GamePanel(host)
    }
}

@Composable
private fun Chip(text: String, selected: Boolean, onClick: () -> Unit) =
    PxChip(selected, onClick, label = { Text(text, fontSize = 12.sp) }, modifier = Modifier.height(30.dp))

@Composable
private fun Stepper(label: String, value: Int, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SmallBtn("−") { onChange(value - 1) }
        Text("$value$label", Modifier.widthIn(min = 44.dp), textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
        SmallBtn("+") { onChange(value + 1) }
    }
}

@Composable
private fun SmallBtn(t: String, onClick: () -> Unit) =
    Box(Modifier.size(30.dp).background(Cream).border(2.dp, pxInk).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(t, fontWeight = FontWeight.Bold)
    }

@Composable
private fun ListRow(main: String, sub: String, onDelete: () -> Unit) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(main, Modifier.weight(1f), fontSize = 13.sp, maxLines = 2)
        Text(sub, color = Muted, fontSize = 12.sp)
        Text("✕", color = Muted, modifier = Modifier.clip(CircleShape).clickable(onClick = onDelete).padding(6.dp))
    }
}

// ================= 🗒️ 記事（提醒＋便利貼＋倒數日） =================

@Composable
fun ColumnScope.MemoPanel(host: PanelHost, today: LocalDate = remember { LocalDate.now() }) {
    val tab = PetData.memoTab.coerceIn(0, 4)
    val counts = listOf(
        HomeworkLogic.pending(PetData.homework), ReportLogic.pending(PetData.reports), PetData.reminders.size, PetData.notes.size,
        PetData.countdowns.count { DateMath.daysLeft(it, today) >= 0 },
    )
    val ink = pxInk
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).border(2.dp, ink)) {
        // 作業、報告放字，其他三個只放圖示
        listOf("📚 作業", "📑 報告", "⏰", "📝", "⏳").forEachIndexed { i, t ->
            val on = i == tab
            if (i > 0) Box(Modifier.width(2.dp).fillMaxHeight().background(ink))
            Row(
                Modifier.weight(if (i < 2) 1.5f else 1f).background(if (on) Orange else Cream)
                    .clickable { PetData.memoTab = i }.padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(t, fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal, color = if (on) Color.White else MaterialTheme.colorScheme.onSurface, maxLines = 1)
                if (counts[i] > 0) Text(
                    " ${counts[i]}", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    color = if (on) Color.White.copy(alpha = 0.85f) else Orange, maxLines = 1,
                )
            }
        }
    }
    val names = listOf("作業", "報告", "提醒", "便利貼", "倒數日")
    Text(names[tab], fontSize = 11.sp, color = Muted)
    when (tab) {
        MemoTabs.HOMEWORK -> HomeworkTab(host, today)
        MemoTabs.REPORT -> ReportTab(host, today)
        MemoTabs.REMIND -> RemindPanel(host)
        MemoTabs.NOTE -> NotePanel(host)
        else -> CountdownPanel(host)
    }
}

/** 記事 → 📑 報告：科目、題目、繳交日（下週／選日期）、進度步驟（可以增減）；下面是全部報告，點步驟格子打勾 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.ReportTab(host: PanelHost, today: LocalDate = remember { LocalDate.now() }) {
    val ctx = LocalContext.current
    val subjects = HomeworkLogic.subjects(PetData.courses)
    var title by remember { mutableStateOf("") }
    var course by remember { mutableStateOf(subjects.firstOrNull() ?: "") }
    var pickDate by remember { mutableStateOf(false) }
    val week = ReportLogic.nextWeek(today)
    var month by remember { mutableIntStateOf(week.monthValue) }
    var dayOfMonth by remember { mutableIntStateOf(week.dayOfMonth) }
    var steps by remember { mutableStateOf(ReportLogic.DEFAULT_STEPS) }
    var editSteps by remember { mutableStateOf(false) }
    var newStep by remember { mutableStateOf("") }
    PxField(title, { title = it }, placeholder = { Text("題目，例如：植物觀察報告") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("科目", fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterVertically).padding(end = 2.dp))
        subjects.forEach { n -> Chip(n, course == n) { course = n } }
        Chip("其他", course == "") { course = "" }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("繳交", fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterVertically).padding(end = 2.dp))
        Chip("下週 ${week.monthValue}/${week.dayOfMonth}", !pickDate) { pickDate = false }
        Chip("選日期", pickDate) { pickDate = true }
    }
    if (pickDate) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Stepper(" 月", month) { month = (it + 11) % 12 + 1 }
        Stepper(" 日", dayOfMonth) { dayOfMonth = (it + 30) % 31 + 1 }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("步驟", fontSize = 13.sp, modifier = Modifier.padding(end = 6.dp))
        Text(steps.joinToString("→"), fontSize = 12.sp, color = Muted, maxLines = 2, modifier = Modifier.weight(1f))
        PxTextButton(onClick = { editSteps = !editSteps }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
            Text(if (editSteps) "好了" else "改步驟", fontSize = 12.sp)
        }
    }
    if (editSteps) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            steps.forEachIndexed { i, st -> Chip("$st ✕", false) { if (steps.size > 1) steps = steps.filterIndexed { k, _ -> k != i } } }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PxField(newStep, { newStep = it }, placeholder = { Text("新增步驟，例如：做簡報") }, singleLine = true, modifier = Modifier.weight(1f))
            PxButton(onClick = { steps = steps + newStep.trim(); newStep = "" }, enabled = newStep.isNotBlank() && steps.size < 8,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) { Text("＋") }
        }
        Text("點步驟可以刪掉（至少留一步，最多 8 步）", fontSize = 11.sp, color = Muted)
    }
    PxButton(onClick = {
        val due = if (pickDate) HomeworkLogic.pickDue(2, today, week, month, dayOfMonth) else week
        PetData.addReport(ctx, Report(System.currentTimeMillis(), course, title.trim(), due, steps))
        host.cheer(); host.say("報告加油！${ReportLogic.dueText(Report(0, course, title, due), today)}")
        title = ""
    }, enabled = title.isNotBlank(), modifier = Modifier.align(Alignment.End)) { Text("加入") }
    val list = ReportLogic.sorted(PetData.reports.toList(), today)
    Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        list.forEach { ReportRow(it, today) { host.cheer(); host.say("報告完成！好厲害 🎉") } }
    }
    if (list.isNotEmpty()) Text("做完一步就點那一格；全部做完隔天自動清掉", fontSize = 11.sp, color = Muted)
}

/** 一份報告：上面是科目＋題目＋剩幾天，下面一格一格是步驟 */
@Composable
fun ReportRow(r: Report, today: LocalDate, onComplete: () -> Unit = {}) {
    val ctx = LocalContext.current
    val late = ReportLogic.overdue(r, today)
    val red = Color(0xFFE53935)
    val ink = pxInk
    Column(Modifier.fillMaxWidth().background(Cream).border(2.dp, if (late) red else ink).padding(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                r.label(), Modifier.weight(1f), fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2,
                color = if (r.complete) Muted else if (late) red else MaterialTheme.colorScheme.onSurface,
                textDecoration = if (r.complete) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
            )
            Text("${ReportLogic.progress(r)} · ${ReportLogic.dueText(r, today)}", fontSize = 11.sp, color = if (late) red else Muted,
                fontWeight = if (late) FontWeight.Bold else FontWeight.Normal)
            Text("✕", color = Muted, modifier = Modifier.clickable { PetData.removeReport(ctx, r) }.padding(start = 6.dp, end = 2.dp))
        }
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            r.steps.forEachIndexed { i, st ->
                val on = i in r.done
                Box(
                    Modifier.weight(1f).fillMaxHeight().background(if (on) Orange else pxFace).border(2.dp, ink)
                        .clickable {
                            PetData.toggleReportStep(ctx, r, i)
                            if (!r.complete && PetData.reports.find { it.id == r.id }?.complete == true) onComplete()
                        }.padding(horizontal = 2.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text((if (on) "✓" else "") + st, fontSize = 11.sp, maxLines = 2, textAlign = TextAlign.Center,
                        color = if (on) Color.White else MaterialTheme.colorScheme.onSurface, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
}

/** 記事 → 📚 作業：選科目（從課表抓）、寫內容、選繳交日；下面是全部作業 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.HomeworkTab(host: PanelHost, today: LocalDate = remember { LocalDate.now() }) {
    val ctx = LocalContext.current
    val cfg = remember { PetConfig.load(PetConfig.prefs(ctx)) }
    val subjects = HomeworkLogic.subjects(PetData.courses)
    var text by remember { mutableStateOf("") }
    var course by remember { mutableStateOf(subjects.firstOrNull() ?: "") }
    var mode by remember { mutableIntStateOf(if (subjects.isEmpty()) 1 else 0) }   // 0 下次上課、1 明天、2 選日期
    var month by remember { mutableIntStateOf(today.plusDays(1).monthValue) }
    var dayOfMonth by remember { mutableIntStateOf(today.plusDays(1).dayOfMonth) }
    val inTable = course in subjects
    if (!inTable && mode == 0) mode = 1
    val nextDate = HomeworkLogic.nextClassDate(PetData.courses, course, today, cfg.ttDays)
    PxField(text, { text = it }, placeholder = { Text("作業內容，例如：習作 p.32") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("科目", fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterVertically).padding(end = 2.dp))
        subjects.forEach { n -> Chip(n, course == n) { course = n } }
        Chip("其他", course == "") { course = "" }
    }
    if (subjects.isEmpty()) Text("在課表填好課，這裡就能直接選科目、自動算下次上課。", fontSize = 11.sp, color = Muted)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("繳交", fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterVertically).padding(end = 2.dp))
        if (inTable) Chip("下次上課 ${nextDate.monthValue}/${nextDate.dayOfMonth}", mode == 0) { mode = 0 }
        Chip("明天", mode == 1) { mode = 1 }
        Chip("選日期", mode == 2) { mode = 2 }
    }
    if (mode == 2) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Stepper(" 月", month) { month = (it + 11) % 12 + 1 }
        Stepper(" 日", dayOfMonth) { dayOfMonth = (it + 30) % 31 + 1 }
    }
    PxButton(onClick = {
        PetData.addHomework(ctx, Homework(System.currentTimeMillis(), course, text.trim(), HomeworkLogic.pickDue(mode, today, nextDate, month, dayOfMonth)))
        host.cheer(); text = ""
    }, enabled = text.isNotBlank(), modifier = Modifier.align(Alignment.End)) { Text("加入") }
    val list = HomeworkLogic.sorted(PetData.homework.toList(), today)
    Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
        list.forEach { HomeworkRow(it, today, showCourse = true) }
    }
    if (list.isNotEmpty()) Text("勾起來就完成；完成的隔天自動清掉", fontSize = 11.sp, color = Muted)
}

// ================= ⏰ 提醒 =================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColumnScope.RemindPanel(host: PanelHost) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var mins by remember { mutableIntStateOf(15) }
    var fixed by remember { mutableStateOf(false) }
    val now = remember { LocalDateTime.now() }
    var hour by remember { mutableIntStateOf((now.hour + 1) % 24) }
    var minute by remember { mutableIntStateOf(0) }
    var repeat by remember { mutableStateOf(Reminder.ONCE) }

    PxField(text, { text = it }, placeholder = { Text("要提醒什麼？例如：喝水") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(5, 15, 30, 60).forEach { m -> Chip(if (m < 60) "$m 分" else "1 小時", !fixed && mins == m) { fixed = false; mins = m; if (repeat == Reminder.DAILY) repeat = Reminder.ONCE } }
        Chip("指定時間", fixed) { fixed = true; if (repeat == Reminder.EVERY) repeat = Reminder.ONCE }
    }
    if (fixed) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Stepper(" 點", hour) { hour = (it + 24) % 24 }
        Stepper(" 分", minute) { minute = (it + 60) % 60 }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Chip("只一次", repeat == Reminder.ONCE) { repeat = Reminder.ONCE }
        if (fixed) Chip("每天", repeat == Reminder.DAILY) { repeat = Reminder.DAILY }
        else Chip("每 $mins 分鐘", repeat == Reminder.EVERY) { repeat = Reminder.EVERY }
    }
    PxButton(
        onClick = {
            val at = if (fixed) {
                var t = LocalDateTime.now().withHour(hour).withMinute(minute).withSecond(0).withNano(0)
                if (!t.isAfter(LocalDateTime.now())) t = t.plusDays(1)
                t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            } else System.currentTimeMillis() + mins * 60_000L
            PetData.addReminder(ctx, Reminder(System.currentTimeMillis(), text.trim(), at, repeat, mins))
            host.cheer()
            text = ""
        },
        enabled = text.isNotBlank(), modifier = Modifier.align(Alignment.End),
    ) { Text("加入") }

    Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
        PetData.reminders.sortedBy { it.at }.forEach { r ->
            val t = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(r.at), ZoneId.systemDefault())
            val sub = when (r.repeat) {
                Reminder.DAILY -> "每天 %02d:%02d".format(t.hour, t.minute)
                Reminder.EVERY -> "每 ${r.everyMin} 分"
                else -> "%02d:%02d".format(t.hour, t.minute)
            }
            ListRow(r.text, sub) { PetData.removeReminder(ctx, r) }
        }
    }
}

// ================= 🧮 計算機 =================

@Composable
fun CalcPanel(host: PanelHost) {
    var expr by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf("0") }
    val clip = LocalClipboardManager.current
    Text(expr.ifEmpty { " " }, Modifier.fillMaxWidth(), textAlign = TextAlign.End, color = Muted, fontSize = 13.sp, maxLines = 1)
    Text(shown, Modifier.fillMaxWidth(), textAlign = TextAlign.End, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    val keys = listOf("C", "⌫", "%", "÷", "7", "8", "9", "×", "4", "5", "6", "−", "1", "2", "3", "+", "0", ".", "📋", "=")
    keys.chunked(4).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { k ->
                val op = k in listOf("%", "÷", "×", "−", "+")
                val bg = when { k == "=" -> Orange; op -> MaterialTheme.colorScheme.secondaryContainer; else -> Cream }
                val fg = when { k == "=" -> Color.White; op -> if (dark) Color(0xFFFFB08A) else Color(0xFFB8461A); else -> MaterialTheme.colorScheme.onSurface }
                Box(
                    Modifier.weight(1f).height(44.dp).background(bg).border(2.dp, pxInk).clickable {
                        when (k) {
                            "C" -> { expr = ""; shown = "0" }
                            "⌫" -> { expr = expr.dropLast(1); shown = Calc.eval(expr)?.let(Calc::format) ?: shown }
                            "📋" -> { clip.setText(AnnotatedString(shown.replace(",", ""))) }
                            "=" -> Calc.eval(expr)?.let { v ->
                                shown = Calc.format(v); host.say("${Calc.format(v)}！"); host.cheer()
                            } ?: host.say("咦？算式怪怪的")
                            else -> { expr += k; Calc.eval(expr)?.let { shown = Calc.format(it) } }
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) { Text(k, color = fg, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
            }
        }
    }
}

// ================= 📝 便利貼 =================

@Composable
fun NotePanel(host: PanelHost) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        PxField(text, { text = it }, placeholder = { Text("記一句話…") }, singleLine = true, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(6.dp))
        PxButton(onClick = { PetData.addNote(ctx, text.trim()); host.cheer(); text = "" }, enabled = text.isNotBlank()) { Text("貼") }
    }
    Text("選一張讓牠拿著，點寵物就會唸出來。", fontSize = 11.sp, color = Muted)
    Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
        PetData.notes.forEach { n ->
            val pinned = PetData.pinnedNote == n.id
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp)
                    .background(if (pinned) Color(0xFFFFF59D) else Color(0xFFFFFDE7)).border(2.dp, pxInk)
                    .clickable { PetData.pinnedNote = if (pinned) -1L else n.id; PetData.save(ctx) }.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (pinned) "📌" else "　", fontSize = 13.sp)
                Text(n.text, Modifier.weight(1f).padding(start = 4.dp), fontSize = 13.sp, color = Color.Black)
                PxTextButton(onClick = { PetData.removeNote(ctx, n) }, contentPadding = PaddingValues(4.dp)) { Text("撕掉", fontSize = 12.sp) }
            }
        }
    }
}

// ================= 🎲 幫我決定 =================

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DecidePanel(host: PanelHost) {
    val ctx = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf("") }
    var dice by remember { mutableIntStateOf(1) }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf("抽選項", "骰子", "硬幣").forEachIndexed { i, t -> Chip(t, tab == i) { tab = i; result = "" } }
    }
    when (tab) {
        0 -> {
            DecideListEditor()
            PxButton(onClick = {
                result = PetData.drawFromCurrent(ctx) ?: ""
                if (result.isNotEmpty()) { host.cheer(); host.say("就決定是…$result！") } else host.say("清單是空的耶")
            }, modifier = Modifier.fillMaxWidth()) { Text("幫我抽！") }
        }
        1 -> {
            Row(verticalAlignment = Alignment.CenterVertically) { Text("幾顆：", fontSize = 13.sp); Stepper(" 顆", dice) { dice = it.coerceIn(1, 3) } }
            PxButton(onClick = {
                val faces = "⚀⚁⚂⚃⚄⚅"
                val r = List(dice) { (1..6).random() }
                result = r.joinToString(" ") { faces[it - 1].toString() } + if (dice > 1) "  = ${r.sum()}" else "  (${r[0]})"
                host.cheer(); host.say("擲出 ${r.joinToString("、")}！")
            }, modifier = Modifier.fillMaxWidth()) { Text("擲骰子 🎲") }
        }
        else -> PxButton(onClick = {
            result = if ((0..1).random() == 0) "正面 💰" else "反面 💰"
            host.cheer(); host.say(result)
        }, modifier = Modifier.fillMaxWidth()) { Text("擲硬幣") }
    }
    if (result.isNotEmpty()) Text(result, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
}

/** 選清單、改選項、新增／改名／刪除清單（面板和設定頁共用） */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DecideListEditor() {
    val ctx = LocalContext.current
    val cur = PetData.current()
    var naming by remember { mutableStateOf<String?>(null) }   // null = 沒在輸入；"" 開頭 = 新增；否則改名
    var renameMode by remember { mutableStateOf(false) }
    Text("清單", fontSize = 11.sp, color = Muted)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        PetData.decideLists.forEach { l -> Chip(l.name, l.id == cur?.id) { PetData.currentList = l.id; PetData.save(ctx); naming = null } }
        Chip("＋ 新增", false) { naming = ""; renameMode = false }
    }
    if (naming != null) Row(verticalAlignment = Alignment.CenterVertically) {
        PxField(naming!!, { naming = it }, placeholder = { Text(if (renameMode) "新名字" else "清單名稱，例如：🍰 甜點") }, singleLine = true, modifier = Modifier.weight(1f))
        PxTextButton(onClick = {
            val name = naming!!.trim()
            if (name.isNotEmpty()) {
                if (renameMode && cur != null) PetData.updateList(ctx, cur.copy(name = name)) else PetData.addList(ctx, name)
            }
            naming = null
        }) { Text("好") }
    }
    if (cur != null) {
        PxField(
            cur.options, { PetData.updateList(ctx, cur.copy(options = it)) },
            label = { Text("選項（一行一個）") }, minLines = 3, maxLines = 6, modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            PxTextButton(onClick = { naming = cur.name; renameMode = true }, contentPadding = PaddingValues(4.dp)) { Text("✏️ 改名", fontSize = 12.sp) }
            PxTextButton(onClick = { PetData.removeList(ctx, cur) }, contentPadding = PaddingValues(4.dp)) { Text("🗑️ 刪除這組", fontSize = 12.sp) }
            Spacer(Modifier.weight(1f))
            PxCheck(PetData.noRepeat, { PetData.noRepeat = it; PetData.save(ctx) }, Modifier.size(32.dp))
            Text("不重複", fontSize = 12.sp)
        }
    }
}

// ================= 💧 喝水 =================

@Composable
fun WaterPanel(host: PanelHost, goal: Int) {
    val ctx = LocalContext.current
    val cups = PetData.waterCups
    Text("今天 $cups / $goal 杯", fontSize = 20.sp, fontWeight = FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(maxOf(goal, cups)) { i -> Text(if (i < cups) "💧" else "○", fontSize = 20.sp, color = Color(0xFF90CAF9)) }
    }
    PxProgress({ (cups / goal.toFloat()).coerceIn(0f, 1f) }, Modifier.fillMaxWidth(), color = Color(0xFF29B6F6))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PxButton(onClick = {
            PetData.drink(ctx, 1); host.cheer()
            host.say(if (PetData.waterCups >= goal) "今天的目標達成了！🎉" else "咕嚕咕嚕～")
        }, modifier = Modifier.weight(1f)) { Text("+1 杯") }
        PxOutlinedButton(onClick = { PetData.drink(ctx, -1) }) { Text("少記一杯") }
    }
    Text("喝太少的話，牠會變得乾巴巴、沒什麼顏色喔。", fontSize = 11.sp, color = Muted)
}

// ================= 🍤 餵食與親密度 =================

@Composable
fun FeedPanel(host: PanelHost) {
    val ctx = LocalContext.current
    val pts = PetData.affection
    val next = Accessory.entries.firstOrNull { pts < it.need }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("親密度 ❤️ $pts", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
        PxButton(onClick = { val msg = PetData.feed(ctx); host.say(msg); if (!msg.startsWith("吃飽")) host.cheer() }) { Text("餵食 🍤") }
    }
    if (next != null) {
        val prev = Accessory.entries.lastOrNull { pts >= it.need }?.need ?: 0
        PxProgress({ (pts - prev) / (next.need - prev).toFloat() }, Modifier.fillMaxWidth())
        Text("再 ${next.need - pts} 點解鎖 ${next.label}", fontSize = 12.sp, color = Muted)
    } else Text("全部配件都解鎖了！", fontSize = 12.sp, color = Muted)
    Text("摸摸牠、餵食、喝水都會增加親密度。", fontSize = 11.sp, color = Muted)
    HorizontalDivider()
    Text("配件", fontWeight = FontWeight.Bold)
    Accessory.entries.forEach { a ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(a.label, Modifier.weight(1f), color = if (PetData.unlocked(a)) MaterialTheme.colorScheme.onSurface else Muted.copy(alpha = 0.5f))
            if (PetData.unlocked(a)) PxToggle(PetData.wearing(a), { PetData.setAccessory(ctx, a, it); if (it) host.cheer() })
            else Text("🔒 ${a.need}", color = Muted, fontSize = 12.sp)
        }
    }
}

// ================= ⏳ 倒數日 =================

@Composable
fun ColumnScope.CountdownPanel(host: PanelHost) {
    val ctx = LocalContext.current
    val today = remember { LocalDate.now() }
    var name by remember { mutableStateOf("") }
    var month by remember { mutableIntStateOf(today.monthValue) }
    var day by remember { mutableIntStateOf(today.dayOfMonth) }
    var yearly by remember { mutableStateOf(false) }
    PxField(name, { name = it }, placeholder = { Text("例如：旅行、生日") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Stepper(" 月", month) { month = (it + 11) % 12 + 1 }
        Stepper(" 日", day) { day = (it + 30) % 31 + 1 }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        PxCheck(yearly, { yearly = it }); Text("每年重複（生日、紀念日）", fontSize = 13.sp)
    }
    PxButton(onClick = {
        val d = runCatching { LocalDate.of(today.year, month, day.coerceAtMost(java.time.YearMonth.of(today.year, month).lengthOfMonth())) }.getOrNull() ?: return@PxButton
        val date = if (d.isBefore(today)) d.plusYears(1) else d
        val c = Countdown(System.currentTimeMillis(), name.trim(), date, yearly)
        PetData.addCountdown(ctx, c)
        host.say("${c.name}還有 ${DateMath.daysLeft(c, today)} 天！")
        name = ""
    }, enabled = name.isNotBlank(), modifier = Modifier.align(Alignment.End)) { Text("加入") }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("讓牠舉著最近的一個", Modifier.weight(1f), fontSize = 13.sp)
        PxToggle(PetData.holdCountdown, { PetData.holdCountdown = it; PetData.save(ctx) })
    }
    Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
        PetData.countdowns.sortedBy { DateMath.daysLeft(it, today) }.forEach { c ->
            val left = DateMath.daysLeft(c, today)
            ListRow(c.name + if (c.yearly) " 🔁" else "", if (left == 0L) "就是今天！" else if (left > 0) "還有 $left 天" else "已過") {
                PetData.removeCountdown(ctx, c)
            }
        }
    }
}


// ================= 🔦 手電筒 =================
// 輪盤上選手電筒會直接開關，這個面板只在其他地方叫出時用

@Composable
private fun TorchPanel(host: PanelHost) {
    val ctx = LocalContext.current
    val cfg = remember { PetConfig.load(PetConfig.prefs(ctx)) }
    val on by Torch.on
    if (!remember { Torch.available(ctx) }) { Text("這支手機沒有閃光燈 😢", color = Muted); return }
    PxButton(
        onClick = { if (Torch.toggle(ctx, cfg.torchLevel)) host.say(if (Torch.on.value) "我來照路！🔦" else "關燈囉") },
        modifier = Modifier.fillMaxWidth().height(56.dp),
    ) { Text(if (on) "關掉手電筒" else "打開手電筒", fontSize = 18.sp) }
}

// ================= 🪧 跑馬燈 =================

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarqueePanel(host: PanelHost) {
    val ctx = LocalContext.current
    val prefs = remember { PetConfig.prefs(ctx) }
    var cfg by remember { mutableStateOf(PetConfig.load(prefs)) }
    fun update(c: PetConfig) { cfg = c; c.save(prefs) }

    PxField(cfg.mqText, { update(cfg.copy(mqText = it)) }, label = { Text("要顯示的字") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    @Composable fun Dots(label: String, colors: List<Int>, selected: Int, pick: (Int) -> Unit) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, Modifier.width(56.dp), fontSize = 13.sp)
            colors.forEach { c ->
                Box(
                    Modifier.size(26.dp).clip(CircleShape).background(Color(c))
                        .border(if (c == selected) 3.dp else 1.dp, if (c == selected) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                        .clickable { pick(c) },
                )
            }
        }
    }
    Dots("文字顏色", MarqueeStyle.TEXT_COLORS, cfg.mqColor) { update(cfg.copy(mqColor = it)) }
    Dots("背景", MarqueeStyle.BG_COLORS, cfg.mqBg) { update(cfg.copy(mqBg = it)) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("速度", Modifier.width(56.dp), fontSize = 13.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("慢", "中", "快", "不動").forEachIndexed { i, n -> Chip(n, cfg.mqSpeed == i) { update(cfg.copy(mqSpeed = i)) } }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("效果", Modifier.width(56.dp), fontSize = 13.sp)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("glow" to "發光", "blink" to "閃爍", "rainbow" to "彩虹", "none" to "無").forEach { (id, n) -> Chip(n, cfg.mqFx == id) { update(cfg.copy(mqFx = id)) } }
        }
    }
    val recent = cfg.mqRecentList()
    if (recent.isNotEmpty()) {
        Text("最近用過", fontSize = 12.sp, color = Muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            recent.forEach { r -> Chip(r, false) { update(cfg.copy(mqText = r)) } }
        }
    }
    PxButton(
        onClick = {
            val t = cfg.mqText.trim()
            if (t.isEmpty()) { host.say("先打幾個字吧"); return@PxButton }
            val list = (listOf(t) + recent.filter { it != t }).take(5)
            update(cfg.copy(mqText = t, mqRecent = list.joinToString("\n")))
            MarqueeActivity.start(ctx)
            host.close()
        },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("▶ 全螢幕播放") }
}

// ================= 📅 課表 =================

@Composable
fun ColumnScope.TimetablePanel(host: PanelHost, today: Int = LocalDate.now().dayOfWeek.value, nowMin: Int = java.time.LocalTime.now().let { it.hour * 60 + it.minute }, edit: Boolean = false) {
    val ctx = LocalContext.current
    val cfg = remember { PetConfig.load(PetConfig.prefs(ctx)) }
    val times = cfg.periodTimes()
    val days = cfg.ttDays.coerceIn(5, 7)
    var editing by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var showHw by remember { mutableStateOf(false) }
    val off = PetData.classOffToday()
    val e = editing
    if (e != null) { CourseEditor(e.first, e.second, times.getOrNull(e.second - 1), days) { editing = null }; return }
    if (showHw) { HomeworkList { showHw = false }; return }
    val hwDots = HomeworkLogic.dotKeys(PetData.courses, PetData.dueThings())

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (edit) "✏️ 編輯：點格子新增或修改" else "點格子填課", fontSize = 12.sp, color = if (edit) Orange else Muted,
            fontWeight = if (edit) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
        Text(
            if (off) "✓ 今天不上課" else "今天不上課", fontSize = 12.sp, fontWeight = FontWeight.Bold,
            color = if (off) Color.White else Orange,
            modifier = Modifier.background(if (off) Orange else Color.Transparent)
                .border(2.dp, Orange).clickable {
                    PetData.toggleClassOff(ctx)
                    host.say(if (PetData.classOffToday()) "今天放假！不提醒上課囉 🎉" else "好，今天照常提醒上課")
                }.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
    val line = MaterialTheme.colorScheme.outlineVariant
    Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
        Row {
            Spacer(Modifier.width(40.dp))
            for (d in 1..days) {
                val isToday = d == today
                Text(
                    Timetable.DAY_NAMES[d - 1], Modifier.weight(1f).padding(1.dp)
                        .then(if (isToday) Modifier.border(2.dp, Orange, RectangleShape) else Modifier)
                        .padding(vertical = 3.dp),
                    textAlign = TextAlign.Center, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (isToday) Orange else Muted,
                )
            }
        }
        times.forEachIndexed { i, t ->
            val period = i + 1
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.width(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$period", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(Timetable.hhmm(t), fontSize = 9.sp, color = Muted)
                }
                for (d in 1..days) {
                    val c = PetData.courses[Timetable.key(d, period)]
                    val isToday = d == today
                    Box(
                        Modifier.weight(1f).height(34.dp).padding(1.dp).clip(RectangleShape)
                            .background(if (c != null) Color(Timetable.COLORS[c.color.coerceIn(0, Timetable.COLORS.size - 1)]) else Cream.copy(alpha = 0.5f))
                            .border(if (isToday) 1.5.dp else 0.5.dp, if (isToday) Orange else line, RectangleShape)
                            .clickable { editing = d to period },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (c != null) Text(c.name, fontSize = 11.sp, maxLines = 1, color = Color(0xFF3A2E28), textAlign = TextAlign.Center)
                        else if (edit) Text("＋", fontSize = 14.sp, color = Orange.copy(alpha = 0.6f))
                        if (c != null && Timetable.key(d, period) in hwDots) Box(Modifier.align(Alignment.TopEnd).padding(2.dp).size(7.dp).clip(CircleShape).background(Color(0xFFE53935)))
                    }
                }
            }
        }
    }
    val next = Timetable.next(PetData.courses, times, today, nowMin, days, off)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            when {
                off -> "今天不上課，好好休息 😴"
                next == null -> "今天沒有課了"
                else -> "下一節：第 ${next.period} 節 ${next.course.name}  ${next.course.room}  ${Timetable.hhmm(next.start)}"
            },
            fontSize = 12.sp, color = Muted, modifier = Modifier.weight(1f),
        )
        val n = HomeworkLogic.pending(PetData.homework)
        Text(
            "📚 作業 $n", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1,
            modifier = Modifier.background(Orange).border(2.dp, pxInk).clickable { showHw = true }.padding(horizontal = 12.dp, vertical = 5.dp),
        )
    }
}

/** 作業清單：過期的紅色排最上面，勾起來就完成（隔天自動清掉） */
@Composable
internal fun ColumnScope.HomeworkList(today: LocalDate = remember { LocalDate.now() }, back: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("📚 作業", fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        PxTextButton(onClick = back) { Text("← 課表") }
    }
    val list = HomeworkLogic.sorted(PetData.homework.toList(), today)
    if (list.isEmpty()) Text("還沒有作業 🎉\n在課表點那堂課的格子就能新增。", fontSize = 13.sp, color = Muted)
    Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
        list.forEach { h -> HomeworkRow(h, today, showCourse = true) }
    }
    if (list.isNotEmpty()) Text("勾起來就完成；完成的隔天自動清掉", fontSize = 11.sp, color = Muted)
}

@Composable
private fun HomeworkRow(h: Homework, today: LocalDate, showCourse: Boolean) {
    val ctx = LocalContext.current
    val late = HomeworkLogic.overdue(h, today)
    val done = h.done != null
    val red = Color(0xFFE53935)
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(Modifier.fillMaxWidth().clickable { PetData.toggleHomework(ctx, h) }, verticalAlignment = Alignment.CenterVertically) {
        PxCheck(done, { PetData.toggleHomework(ctx, h) }, modifier = Modifier.size(36.dp))
        Text(
            if (showCourse) h.label() else h.text, Modifier.weight(1f), fontSize = 13.sp, maxLines = 2,
            color = when { done -> Muted; late -> red; else -> MaterialTheme.colorScheme.onSurface },
            textDecoration = if (done) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
        )
        Text(HomeworkLogic.dueText(h, today), fontSize = 11.sp, color = if (late) red else Muted)
        Text("✕", color = Muted, modifier = Modifier.clip(CircleShape).clickable { PetData.removeHomework(ctx, h) }.padding(6.dp))
    }
}

@Composable
internal fun ColumnScope.CourseEditor(day: Int, period: Int, start: Int?, days: Int = 5, done: () -> Unit) {
    val ctx = LocalContext.current
    val old = PetData.courses[Timetable.key(day, period)]
    var name by remember { mutableStateOf(old?.name ?: "") }
    var room by remember { mutableStateOf(old?.room ?: "") }
    var teacher by remember { mutableStateOf(old?.teacher ?: "") }
    var color by remember { mutableIntStateOf(old?.color ?: 0) }
    Text("星期${Timetable.DAY_NAMES[day - 1]}　第 $period 節" + (start?.let { "　${Timetable.hhmm(it)}" } ?: ""), fontWeight = FontWeight.Bold)
    PxField(name, { name = it }, label = { Text("課名") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    PxField(room, { room = it }, label = { Text("教室") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    PxField(teacher, { teacher = it }, label = { Text("老師") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("顏色", fontSize = 13.sp, modifier = Modifier.width(40.dp))
        Timetable.COLORS.forEachIndexed { i, c ->
            Box(
                Modifier.size(26.dp).clip(CircleShape).background(Color(c))
                    .border(if (i == color) 3.dp else 1.dp, if (i == color) Orange else Color.LightGray, CircleShape)
                    .clickable { color = i },
            )
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
        PxTextButton(onClick = done) { Text("取消") }
        if (old != null) PxTextButton(onClick = { PetData.setCourse(ctx, day, period, null); done() }) { Text("清除", color = Muted) }
        PxButton(onClick = {
            PetData.setCourse(ctx, day, period, Course(name.trim(), room.trim(), teacher.trim(), color)); done()
        }, enabled = name.isNotBlank()) { Text("儲存") }
    }
    if (name.isNotBlank()) HomeworkEditor(name.trim(), days)
}

/** 課程格子下面的「📚 作業」：這堂課的作業，可以新增 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.HomeworkEditor(course: String, days: Int, today: LocalDate = remember { LocalDate.now() }) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var mode by remember { mutableIntStateOf(0) }    // 0 下次上課、1 明天、2 選日期
    var month by remember { mutableIntStateOf(today.plusDays(1).monthValue) }
    var dayOfMonth by remember { mutableIntStateOf(today.plusDays(1).dayOfMonth) }
    val nextDate = HomeworkLogic.nextClassDate(PetData.courses, course, today, days)
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Text("📚 作業", fontWeight = FontWeight.Bold)
    Column(Modifier.heightIn(max = 150.dp).verticalScroll(rememberScrollState())) {
        PetData.homework.filter { it.course == course }.let { HomeworkLogic.sorted(it, today) }.forEach { HomeworkRow(it, today, showCourse = false) }
    }
    PxField(text, { text = it }, placeholder = { Text("例如：習作 p.32") }, singleLine = true, modifier = Modifier.fillMaxWidth())
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.Center) {
        Text("繳交", fontSize = 13.sp, modifier = Modifier.align(Alignment.CenterVertically).padding(end = 4.dp))
        Chip("下次上課 ${nextDate.monthValue}/${nextDate.dayOfMonth}", mode == 0) { mode = 0 }
        Chip("明天", mode == 1) { mode = 1 }
        Chip("選日期", mode == 2) { mode = 2 }
    }
    if (mode == 2) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Stepper(" 月", month) { month = (it + 11) % 12 + 1 }
        Stepper(" 日", dayOfMonth) { dayOfMonth = (it + 30) % 31 + 1 }
    }
    PxButton(onClick = {
        PetData.addHomework(ctx, Homework(System.currentTimeMillis(), course, text.trim(), HomeworkLogic.pickDue(mode, today, nextDate, month, dayOfMonth)))
        text = ""
    }, enabled = text.isNotBlank(), modifier = Modifier.align(Alignment.End)) { Text("加入作業") }
}

// ================= 🕹️ 小遊戲選單 =================

@Composable
fun ColumnScope.GamePanel(host: PanelHost, idleRunning: Boolean = PetConfig.load(PetConfig.prefs(LocalContext.current)).idleOn) {
    val best = PetData.runnerTop.firstOrNull()
    val idle = remember { IdleGame(1).also { if (PetData.idleSave.isNotEmpty()) it.load(PetData.idleSave) } }
    @Composable fun Entry(icon: String, title: String, desc: String, sub: String, button: String, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().background(Cream).border(2.dp, pxInk).clickable(onClick = onClick).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(icon, fontSize = 30.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text(desc, fontSize = 12.sp, color = Muted)
                Text(sub, fontSize = 12.sp, color = Orange, fontWeight = FontWeight.Bold)
            }
            Text(button, color = Orange, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
    Entry("🏃", "快跑！三線道", "三條直的跑道，用 ◀ ▶ 換道躲障礙、吃金幣", if (best != null) "最佳 $best m" else "還沒有紀錄", "▶") {
        host.startGame("runner"); host.close()
    }
    Entry(
        "⚔️", "掛機打怪", "螢幕最下面自動打怪升級，不用一直顧",
        if (PetData.idleSave.isNotEmpty()) "Lv ${idle.level}　關 ${IdleGame.stageName(idle.stage)}" else "從 Lv 1 開始",
        if (idleRunning) "顯示" else "▶",
    ) { host.startGame("idle"); host.close() }
    Text("玩的時候桌面上的寵物會跑進遊戲裡；兩個遊戲背景都是透明的。", fontSize = 11.sp, color = Muted)
}

/** 掛機打怪的升級面板（深色底，疊在桌面上才看得清楚） */
@Composable
fun IdleUpgradePanel(game: IdleGame, version: Int, onUp: (IdleGame.Stat) -> Unit, onClose: () -> Unit) {
    val gold = Color(0xFFFFD23F); val cyan = Color(0xFF4DE1FF)
    Column(
        Modifier.width(280.dp).padding(6.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xF01C1E3C))
            .border(2.dp, cyan, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        version.hashCode()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("⬆ 升級", color = gold, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Spacer(Modifier.width(10.dp))
            Text("💰 ${java.text.NumberFormat.getIntegerInstance().format(game.gold)}", color = gold, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text("✕", color = Color.White, fontSize = 18.sp, modifier = Modifier.clip(CircleShape).clickable(onClick = onClose).padding(6.dp))
        }
        Text("Lv ${game.level}　攻擊 ${game.atk()}　血量 ${game.maxHp()}", color = Color(0xFFB8BCE0), fontSize = 12.sp)
        IdleGame.Stat.entries.forEach { st ->
            val cost = game.cost(st); val ok = game.gold >= cost
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (ok) Color(0x334DE1FF) else Color(0x22FFFFFF))
                    .clickable(enabled = ok) { onUp(st) }.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${st.icon} ${st.label} Lv ${game.lv(st)}", color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text("💰 ${java.text.NumberFormat.getIntegerInstance().format(cost)}", color = if (ok) gold else Color(0xFF8A8FB0), fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
        Text("點一項就升級；Boss 打不過會退回上一關繼續練。", color = Color(0xFF9AA0C8), fontSize = 11.sp)
    }
}
