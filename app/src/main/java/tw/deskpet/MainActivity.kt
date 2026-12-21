package tw.deskpet

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.max

class MainActivity : ComponentActivity() {
    private val canDraw = mutableStateOf(false)
    private val a11yOn = mutableStateOf(false)
    private val exactOk = mutableStateOf(true)
    private val notifyOk = mutableStateOf(true)
    private val batteryOk = mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        PetData.load(this)
        setContent {
            val ctx = LocalContext.current
            val prefs = remember { PetConfig.prefs(ctx) }
            var cfg by remember { mutableStateOf(PetConfig.load(prefs)) }
            // 寵物那邊改的設定（通知列收起來、拖把手）也要跟著更新，不然之後存檔會蓋掉
            DisposableEffect(prefs) {
                val l = android.content.SharedPreferences.OnSharedPreferenceChangeListener { p, _ -> cfg = PetConfig.load(p) }
                prefs.registerOnSharedPreferenceChangeListener(l)
                onDispose { prefs.unregisterOnSharedPreferenceChangeListener(l) }
            }
            val dark = when (cfg.theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
            LaunchedEffect(dark) {
                val t = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
                    navigationBarStyle = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t),
                )
            }
            val askOverlay = { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
            val openA11y = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            val notifyPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
            PetTheme(dark) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    if (!cfg.onboarded) Onboarding(
                        cfg, Perms(notifyOk.value, canDraw.value, batteryOk.value, a11yOn.value, exactOk.value),
                        askNotify = { if (Build.VERSION.SDK_INT >= 33) notifyPerm.launch(Manifest.permission.POST_NOTIFICATIONS) },
                        askOverlay = askOverlay,
                        askBattery = { askBattery() },
                        openA11y = openA11y,
                        askExact = { if (Build.VERSION.SDK_INT >= 31) startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))) },
                    ) { start ->
                        cfg = cfg.copy(onboarded = true); cfg.save(prefs)
                        if (start && canDraw.value) PetService.start(this@MainActivity)
                    } else SettingsApp(
                        cfg = cfg, update = { cfg = it; it.save(prefs) },
                        canDraw = canDraw.value, a11yOn = a11yOn.value, exactOk = exactOk.value,
                        askOverlay = askOverlay, openA11y = openA11y,
                    )
                }
            }
        }
    }

    /** 把桌寵從電池最佳化排除；不行的話打開電池最佳化清單 */
    @android.annotation.SuppressLint("BatteryLife")
    private fun askBattery() {
        runCatching { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
            .onFailure { runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
    }

    private fun refresh() {
        canDraw.value = Settings.canDrawOverlays(this)
        a11yOn.value = KeyboardWatcher.isEnabled(this)
        exactOk.value = Build.VERSION.SDK_INT < 31 || getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        notifyOk.value = Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        batteryOk.value = getSystemService(android.os.PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }
}

/** 把挑選的圖片縮到最長邊 512px 存進 App 內部 */
private fun importImage(ctx: Context, uri: Uri): Boolean = runCatching {
    val src = ctx.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) } ?: return false
    val s = 512f / max(src.width, src.height)
    val bmp = if (s < 1f) Bitmap.createScaledBitmap(src, (src.width * s).toInt(), (src.height * s).toInt(), true) else src
    File(ctx.filesDir, PetConfig.CUSTOM_FILE).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    true
}.getOrDefault(false)

/** 設定分類 */
enum class Page(val icon: String, val title: String, val desc: String) {
    LOOK("🎨", "外觀", "角色、顏色、大小、配件、泡泡樣式"),
    BEHAVE("🦀", "行為", "速度、活潑度、重力、睡覺、爬牆"),
    GESTURE("👆", "互動與手勢", "單擊／雙擊／長按、待機模式"),
    MENU("🎡", "功能輪盤", "選單區、項目與順序、決定清單、小遊戲"),
    KEYBOARD("⌨️", "鍵盤模式", "位置、縮小比例、動畫、點擊穿透"),
    NOTIFY("🔔", "通知與提醒", "提醒音效、勿擾時段、精確鬧鐘"),
    AUTO("🌦️", "自動反應", "睡眠提醒、課表、音樂、電量、天氣、早晚作息"),
    CHAT("💬", "對話", "名字、台詞、說話頻率"),
    APP("🌓", "App", "主題（系統／淺色／深色）、開機自動放出"),
    DATA("💾", "資料", "備份、還原、重設"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsApp(
    cfg: PetConfig, update: (PetConfig) -> Unit,
    canDraw: Boolean, a11yOn: Boolean = false, exactOk: Boolean = true,
    askOverlay: () -> Unit = {}, openA11y: () -> Unit = {}, startPage: Page? = null, startHelp: Int? = null,
) {
    var page by rememberSaveable { mutableStateOf(startPage) }
    var help by rememberSaveable { mutableStateOf(startHelp != null) }
    var helpTab by rememberSaveable { mutableStateOf(startHelp ?: 0) }
    // 首頁有自己的捲動位置，從分類頁返回時停在原本的地方；分類頁每次都從頂端開始
    val homeScroll = rememberScrollState()
    val pageScroll = remember(page) { ScrollState(0) }
    val helpScroll = remember(help, helpTab) { ScrollState(0) }
    BackHandler(page != null || help) { if (help) help = false else page = null }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(if (help) "📖 使用說明書" else page?.let { "${it.icon} ${it.title}" } ?: "桌寵", fontWeight = FontWeight.Bold) },
            navigationIcon = {
                if (help) TextButton(onClick = { help = false }) { Text("‹ 返回", fontSize = 16.sp) }
                else if (page != null) TextButton(onClick = { page = null }) { Text("‹ 返回", fontSize = 16.sp) }
            },
            actions = {
                if (page == null && !help) HelpButton(cfg.helpSeen != Manual.CURRENT) {
                    help = true
                    if (cfg.helpSeen != Manual.CURRENT) { helpTab = 1; update(cfg.copy(helpSeen = Manual.CURRENT)) }   // 有新版本：先看更新日誌
                }
            },
        )
    }) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(if (help) helpScroll else if (page == null) homeScroll else pageScroll).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (help) HelpPage(helpTab, { helpTab = it }) { help = false; page = it }
            else when (page) {
                null -> HomePage(cfg, update, canDraw, askOverlay) { page = it }
                Page.LOOK -> LookPage(cfg, update)
                Page.BEHAVE -> BehavePage(cfg, update)
                Page.GESTURE -> GesturePage(cfg, update, a11yOn, openA11y)
                Page.MENU -> MenuPage(cfg, update)
                Page.KEYBOARD -> KeyboardPage(cfg, update, a11yOn, openA11y)
                Page.NOTIFY -> NotifyPage(cfg, update, exactOk)
                Page.AUTO -> AutoPage(cfg, update, a11yOn, openA11y)
                Page.CHAT -> ChatPage(cfg, update)
                Page.APP -> AppPage(cfg, update)
                Page.DATA -> DataPage(update)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ================= 使用說明書＋更新日誌 =================

/** 主頁右上角的「📖 說明」；出新版本時亮紅點 */
@Composable
private fun HelpButton(dot: Boolean, onClick: () -> Unit) {
    Box(Modifier.padding(end = 10.dp)) {
        OutlinedButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp), modifier = Modifier.height(34.dp)) {
            Text("📖 說明", fontWeight = FontWeight.Bold)
        }
        if (dot) Box(Modifier.align(Alignment.TopEnd).size(10.dp).clip(CircleShape).background(Color(0xFFE53935)))
    }
}

@Composable
private fun HelpPage(tab: Int, setTab: (Int) -> Unit, openPage: (Page) -> Unit) {
    // 分頁：功能教學／更新日誌
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(3.dp)) {
        listOf("功能教學", "更新日誌").forEachIndexed { i, t ->
            val on = i == tab
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(19.dp))
                    .background(if (on) MaterialTheme.colorScheme.surface else Color.Transparent)
                    .clickable { setTab(i) }.padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) { Text(t, fontWeight = FontWeight.Bold, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
    if (tab == 0) ManualList(openPage) else ChangelogList()
}

@Composable
private fun ManualList(openPage: (Page) -> Unit) {
    var q by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf(setOf<String>()) }
    OutlinedTextField(q, { q = it }, placeholder = { Text("🔍 搜尋功能，例如「鞦韆」") }, singleLine = true,
        shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth())
    val list = Manual.search(q)
    if (list.isEmpty()) Hint("找不到「$q」相關的說明")
    list.forEach { s ->
        val expanded = s.title in open || q.isNotBlank()
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.clickable { open = if (s.title in open) open - s.title else open + s.title }.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.icon, fontSize = 18.sp, modifier = Modifier.width(30.dp))
                    Text(s.title, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    Text(if (expanded) "▴" else "▾", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (expanded) {
                    Spacer(Modifier.height(6.dp))
                    s.steps.forEachIndexed { i, step ->
                        Row(Modifier.padding(start = 30.dp, top = 3.dp)) {
                            Text("${i + 1}.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(22.dp))
                            Text(step, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    s.page?.let { p ->
                        OutlinedButton(onClick = { openPage(p) }, modifier = Modifier.padding(start = 30.dp, top = 6.dp)) { Text("前往「${p.title}」設定 ›") }
                    }
                }
            }
        }
    }
}

@Composable
private fun ChangelogList() {
    Manual.CHANGELOG.forEachIndexed { i, r ->
        val now = i == 0
        Card(
            Modifier.fillMaxWidth(),
            border = if (now) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("v${r.version}", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    if (now) Text("目前版本", color = MaterialTheme.colorScheme.onPrimary, fontSize = 11.sp,
                        modifier = Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primary).padding(horizontal = 6.dp, vertical = 1.dp))
                    Spacer(Modifier.weight(1f))
                    Hint(r.date)
                }
                r.items.forEach { Text("•  $it", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 3.dp)) }
            }
        }
    }
}

// ================= 首頁 =================

@Composable
private fun HomePage(cfg: PetConfig, update: (PetConfig) -> Unit, canDraw: Boolean, askOverlay: () -> Unit, open: (Page) -> Unit) {
    val ctx = LocalContext.current
    val running by PetService.running
    val custom = remember(cfg.customStamp) { PetPainter.loadCustom(ctx) }
    Preview(cfg, custom)
    if (!canDraw) {
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Column(Modifier.padding(16.dp)) {
                Text("需要「顯示在其他應用程式上層」權限", fontWeight = FontWeight.Bold)
                Text("寵物才能出現在桌面和其他 App 上面。", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
                Button(onClick = askOverlay) { Text("前往授權") }
            }
        }
    }
    // 寵物在桌面上 → 收起來（有開把手就留著側邊的輪盤把手）；收起來或沒開 → 放出來
    val out = running && !cfg.stashed
    Button(
        onClick = {
            if (out) update(cfg.copy(stashed = true))
            else { if (cfg.stashed) update(cfg.copy(stashed = false)); if (!running) PetService.start(ctx) }
        },
        enabled = canDraw,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        colors = if (out) ButtonDefaults.buttonColors(containerColor = Color(0xFF757575)) else ButtonDefaults.buttonColors(),
    ) { Text(if (out) (if (cfg.handleOn) "收起寵物（留把手）" else "收起寵物") else "放出寵物！") }
    if (running) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(if (!cfg.stashed) "" else if (cfg.handleOn) "寵物收起來了，側邊的把手可以打開工具輪盤" else "寵物收起來了，提醒照樣會跳出來", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { PetService.stop(ctx) }) { Text("完全關閉") }
    }

    Card(Modifier.fillMaxWidth()) {
        Column {
            Page.entries.forEachIndexed { i, p ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    Modifier.fillMaxWidth().clickable { open(p) }.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(p.icon, fontSize = 20.sp, modifier = Modifier.width(34.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.title, fontWeight = FontWeight.Bold)
                        Text(p.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("›", fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** 權限引導用的預覽 */
@Composable
fun PetPreview(cfg: PetConfig) {
    val ctx = LocalContext.current
    val custom = remember(cfg.customStamp) { PetPainter.loadCustom(ctx) }
    Preview(cfg, custom)
}

/** 設定頁頂端的即時預覽，會輪流播放各種動作 */
@Composable
private fun Preview(cfg: PetConfig, custom: Bitmap?) {
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { while (true) { delay(33); t += 0.033f } }
    val cycle = t % 9.5f
    val pose = when {
        cycle < 2.5f -> if ((t / 0.6f).toInt() % 2 == 0) Pose.IDLE_B else Pose.IDLE_A
        cycle < 5f -> if ((t / 0.15f).toInt() % 2 == 0) Pose.WALK_A else Pose.WALK_B
        cycle < 6f -> Pose.HAPPY
        cycle < 7f -> if ((t / 0.12f).toInt() % 2 == 0) Pose.TYPE_A else Pose.TYPE_B
        cycle < 8f -> Pose.THINK
        else -> Pose.SLEEP
    }
    val thought = if (pose == Pose.THINK) 1 + ((cycle - 7f) / 0.34f).toInt().coerceAtMost(2) else 0
    val density = LocalDensity.current.density
    val (w, h) = PetPainter.boxSize(cfg, density)
    val dark = MaterialTheme.colorScheme.surface.red < 0.5f
    Box(
        Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(16.dp)).background(if (dark) Color(0xFF2A2622) else Color(0xFFF1ECE4)),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Text(cfg.name + if (pose == Pose.SLEEP) "  Zzz…" else "", Modifier.align(Alignment.TopStart).padding(12.dp), fontWeight = FontWeight.Bold)
        Canvas(Modifier.padding(bottom = 16.dp).size((w / density).dp, (h / density).dp)) {
            drawIntoCanvas { c ->
                c.nativeCanvas.saveLayerAlpha(0f, 0f, size.width, size.height, (cfg.alpha * 255 / 100))
                val deco = Deco(hat = PetData.hat, glasses = PetData.glasses, scarf = PetData.scarf, thought = thought)
                PetPainter.draw(c.nativeCanvas, cfg, custom, pose, size.width, size.height, if (cycle in 3.75f..5f) 1 else -1, t, deco)
                c.nativeCanvas.restore()
            }
        }
    }
}

// ================= 共用元件 =================

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(title, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

@Composable private fun Label(s: String) = Text(s, style = MaterialTheme.typography.labelLarge)
@Composable private fun Hint(s: String) = Text(s, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun IntSlider(label: String, value: Int, range: IntRange, unit: String = "", step: Int = 1, show: (Int) -> String = { "$it$unit" }, onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(label); Spacer(Modifier.weight(1f)); Text(show(value), style = MaterialTheme.typography.bodyMedium)
    }
    val n = (range.last - range.first) / step
    Slider(
        value.toFloat(), { onChange(range.first + ((it - range.first) / step).toInt().coerceIn(0, n) * step) },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        steps = if (n <= 12) n - 1 else 0,
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, desc: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label)
            if (desc != null) Hint(desc)
        }
        Switch(checked, onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(label: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Label(label)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (v, name) -> FilterChip(v == selected, { onSelect(v) }, label = { Text(name) }) }
    }
}

/** 下拉選單：一行一個設定 */
@Composable
private fun DropRow(label: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Box {
            TextButton(onClick = { open = true }) {
                Text((options.find { it.first == selected }?.second ?: selected) + " ▾", fontWeight = FontWeight.Bold)
            }
            DropdownMenu(open, { open = false }) {
                options.forEach { (v, name) -> DropdownMenuItem(text = { Text(name) }, onClick = { onSelect(v); open = false }) }
            }
        }
    }
}

/** 星期幾：一 … 日，可以複選 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DaysRow(days: Int, onChange: (Int) -> Unit) {
    Label("哪幾天")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf("一", "二", "三", "四", "五", "六", "日").forEachIndexed { i, d ->
            val on = days and (1 shl i) != 0
            FilterChip(on, { val n = days xor (1 shl i); if (n != 0) onChange(n) }, label = { Text(d) })
        }
    }
}

/** 時間：時、分各一組 − ＋ */
@Composable
private fun TimeRow(label: String, minutes: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        SmallStep("−") { onChange((minutes - 60 + 1440) % 1440) }
        Text("%02d".format(minutes / 60), fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
        SmallStep("+") { onChange((minutes + 60) % 1440) }
        Text(":", Modifier.padding(horizontal = 4.dp))
        SmallStep("−") { onChange(minutes / 60 * 60 + (minutes % 60 - 5 + 60) % 60) }
        Text("%02d".format(minutes % 60), fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 4.dp))
        SmallStep("+") { onChange(minutes / 60 * 60 + (minutes % 60 + 5) % 60) }
    }
}

@Composable
private fun SmallStep(t: String, onClick: () -> Unit) =
    Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(t, fontWeight = FontWeight.Bold)
    }

private val GESTURES = GestureAction.entries.map { it.id to it.label }

// ================= 各分類頁 =================

@Composable
private fun LookPage(cfg: PetConfig, update: (PetConfig) -> Unit) {
    val ctx = LocalContext.current
    var custom by remember { mutableStateOf(PetPainter.loadCustom(ctx)) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && importImage(ctx, uri)) {
            custom = PetPainter.loadCustom(ctx)
            update(cfg.copy(useCustomImage = true, customStamp = System.currentTimeMillis()))
        }
    }
    Preview(cfg, custom)
    Group("角色") {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(!cfg.useCustomImage && cfg.species == "crab", { update(cfg.copy(useCustomImage = false, species = "crab")) }, SegmentedButtonDefaults.itemShape(0, 4)) { Text("🦀 螃蟹", maxLines = 1) }
            SegmentedButton(!cfg.useCustomImage && cfg.species == "penguin", { update(cfg.copy(useCustomImage = false, species = "penguin")) }, SegmentedButtonDefaults.itemShape(1, 4)) { Text("🐧 企鵝", maxLines = 1) }
            SegmentedButton(!cfg.useCustomImage && cfg.species == "snowman", { update(cfg.copy(useCustomImage = false, species = "snowman")) }, SegmentedButtonDefaults.itemShape(2, 4)) { Text("⛄ 雪人", maxLines = 1) }
            SegmentedButton(cfg.useCustomImage, {
                if (custom == null) picker.launch("image/*") else update(cfg.copy(useCustomImage = true))
            }, SegmentedButtonDefaults.itemShape(3, 4)) { Text("🖼 自訂", maxLines = 1) }
        }
        if (cfg.useCustomImage) {
            OutlinedButton(onClick = { picker.launch("image/*") }) { Text("換一張圖片") }
            Hint("建議用去背的 PNG，角色面朝左。寵物會自動彈跳、擠壓、翻面。")
        } else {
            val penguin = cfg.species == "penguin" || cfg.species == "snowman"   // 企鵝、雪人：顏色＝圍巾
            if (penguin) SwitchRow("戴圍巾", cfg.scarfOn) { update(cfg.copy(scarfOn = it)) }
            if (!penguin || cfg.scarfOn) {
            Label(if (penguin) "圍巾顏色" else "顏色")
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(PetConfig.COLORS) { c ->
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).background(Color(c))
                            .border(if (c == cfg.color) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), CircleShape)
                            .clickable { update(cfg.copy(color = c)) },
                    )
                }
            }
            val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(cfg.color, it) }
            Label("色相微調")
            Slider(hsv[0], { h -> update(cfg.copy(color = android.graphics.Color.HSVToColor(floatArrayOf(h, max(hsv[1], 0.5f), max(hsv[2], 0.6f))))) }, valueRange = 0f..360f)
            }
        }
    }
    Group("大小與數量") {
        IntSlider("大小", cfg.size, 2..12) { update(cfg.copy(size = it)) }
        IntSlider("不透明度", cfg.alpha, 30..100, "%") { update(cfg.copy(alpha = it)) }
        IntSlider("數量", cfg.count, 1..5, " 隻") { update(cfg.copy(count = it)) }
    }
    Group("配件（親密度解鎖）") {
        Accessory.entries.forEach { a ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(a.label, Modifier.weight(1f), color = if (PetData.unlocked(a)) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                if (PetData.unlocked(a)) Switch(PetData.wearing(a), { PetData.setAccessory(ctx, a, it) })
                else Text("🔒 需要 ${a.need}（目前 ${PetData.affection}）", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    Group("對話泡泡") {
        IntSlider("字體大小", cfg.bubbleSize, 10..20, " sp") { update(cfg.copy(bubbleSize = it)) }
        IntSlider("停留時間", cfg.bubbleSec, 1..8, " 秒") { update(cfg.copy(bubbleSec = it)) }
    }
}

@Composable
private fun BehavePage(cfg: PetConfig, update: (PetConfig) -> Unit) {
    Group("移動") {
        IntSlider("走路速度", cfg.speed, 20..200) { update(cfg.copy(speed = it)) }
        IntSlider("活潑度", cfg.activity, 0..100, "%") { update(cfg.copy(activity = it)) }
        SwitchRow("重力", cfg.gravity, "放手後掉到螢幕底部") { update(cfg.copy(gravity = it)) }
    }
    Group("睡覺") {
        SwitchRow("閒太久會睡覺", cfg.sleepy) { update(cfg.copy(sleepy = it)) }
        if (cfg.sleepy) {
            IntSlider("閒置多久睡著", cfg.sleepAfter, 10..300, step = 10, show = { if (it < 60) "$it 秒" else "${it / 60} 分 ${it % 60} 秒" }) { update(cfg.copy(sleepAfter = it)) }
            IntSlider("大約睡多久", cfg.sleepLen, 10..300, step = 10, show = { if (it < 60) "$it 秒" else "${it / 60} 分 ${it % 60} 秒" }) { update(cfg.copy(sleepLen = it)) }
        }
    }
    Group("爬牆與動作") {
        SwitchRow("會爬牆", cfg.climb, "走到左右邊時有機會爬上去，掛一陣子再下來") { update(cfg.copy(climb = it)) }
        if (cfg.climb) Choice("爬牆頻率", listOf(0 to "少", 1 to "中", 2 to "多"), cfg.climbFreq) { update(cfg.copy(climbFreq = it)) }
        SwitchRow("抓起來會掙扎、甩出去會頭暈", cfg.struggle) { update(cfg.copy(struggle = it)) }
        SwitchRow("降落傘", cfg.chute, "往下掉時打開降落傘慢慢飄下來；用力甩到轉圈時不會開") { update(cfg.copy(chute = it)) }
    }
}

@Composable
private fun GesturePage(cfg: PetConfig, update: (PetConfig) -> Unit, a11yOn: Boolean, openA11y: () -> Unit) {
    Group("手勢") {
        DropRow("單擊", GESTURES, cfg.tap) { update(cfg.copy(tap = it)) }
        DropRow("雙擊", GESTURES, cfg.doubleTap) { update(cfg.copy(doubleTap = it)) }
        DropRow("長按", GESTURES, cfg.longPress) { update(cfg.copy(longPress = it)) }
        SwitchRow("可以拖曳、甩出去", cfg.canDrag) { update(cfg.copy(canDrag = it)) }
        Hint("雙擊設成「什麼都不做」時，單擊會反應得比較快。")
    }
    Group("待機模式") {
        Hint("待機時寵物變半透明、停在原地，不說話也不亂跑，提醒時間到才會醒來。")
        IntSlider("待機透明度", cfg.standbyAlpha, 10..80, "%") { update(cfg.copy(standbyAlpha = it)) }
        DropRow("喚醒方式", listOf("double" to "雙擊", "single" to "單擊"), if (cfg.wakeDouble) "double" else "single") { update(cfg.copy(wakeDouble = it == "double")) }
        SwitchRow("鞦韆", cfg.swing, "休眠時（雙擊、長按或自動待機）自己跳上右上角的鞦韆坐著；拖著寵物時也可以放上去。叫醒後跳下來") { update(cfg.copy(swing = it)) }
        if (cfg.swing) {
            Choice("鞦韆掛法", listOf(false to "從上面吊", true to "側邊棍子"), cfg.swingPole) { update(cfg.copy(swingPole = it)) }
            if (!cfg.swingPole) IntSlider("左右位置", cfg.swingX, 0..100, step = 5, show = { when (it) { 0 -> "最左"; 100 -> "最右"; else -> "$it%" } }) { update(cfg.copy(swingX = it)) }
            else {
                Choice("棍子靠哪邊", listOf(false to "左邊", true to "右邊"), cfg.swingRight) { update(cfg.copy(swingRight = it)) }
                IntSlider("高度", cfg.swingY, 5..70, "%", step = 5) { update(cfg.copy(swingY = it)) }
            }
            Hint("調整時鞦韆會掛出來 3 秒給你看位置（要先放出寵物）。")
        }
        if (cfg.swing) SwitchRow("鞦韆下掛提醒卡", cfg.swingCards, "坐在鞦韆上時，下面掛今天接下來的提醒和下一節課（最多 3 張），快到時間會變橘色晃動") { update(cfg.copy(swingCards = it)) }
        IntSlider("閒置多久自動待機", cfg.autoStandby, 0..60, step = 5, show = { if (it == 0) "關閉" else "$it 分" }) { update(cfg.copy(autoStandby = it)) }
    }
}

@Composable
private fun MenuPage(cfg: PetConfig, update: (PetConfig) -> Unit) {
    Group("選單區") {
        Hint("拖著寵物碰到圓圈，輪盤就會展開；手指不要放，滑到想要的功能上再放開。在空白處放開就取消。")
        Choice("位置", listOf(true to "右邊", false to "左邊"), cfg.zoneRight) { update(cfg.copy(zoneRight = it)) }
        IntSlider("上下位置", cfg.zonePos, 15..85, "%") { update(cfg.copy(zonePos = it)) }
        IntSlider("大小", cfg.zoneSize, 32..72, " dp") { update(cfg.copy(zoneSize = it)) }
        Choice("滑動選取範圍", listOf(0 to "小", 1 to "中", 2 to "大"), cfg.wheelHit) { update(cfg.copy(wheelHit = it)) }
        Hint(when (cfg.wheelHit) {
            0 -> "小：手指要停在按鈕上才算。"
            2 -> "大：往按鈕的方向滑過去就算，滑再遠都可以；只有在寵物旁邊放開才取消。"
            else -> "中：按鈕那一圈（內外各約一顆按鈕寬）都算，按鈕之間的縫隙算給比較近的那顆；滑太遠或在寵物旁邊放開就取消。"
        })
    }
    Group("輪盤把手（沒放寵物時）") {
        SwitchRow("寵物收起來時露出把手", cfg.handleOn, "收起寵物後，螢幕側邊露出 1/3 個圓；按住往內滑打開輪盤，滑到功能放開。只點一下輪盤會停著讓你點。") { update(cfg.copy(handleOn = it)) }
        if (cfg.handleOn) {
            Choice("靠哪邊", listOf(false to "左邊", true to "右邊"), cfg.handleRight) { update(cfg.copy(handleRight = it)) }
            IntSlider("高度", cfg.handlePos, 10..90, "%") { update(cfg.copy(handlePos = it)) }
            Choice("大小", listOf(0 to "小", 1 to "中", 2 to "大"), cfg.handleSize) { update(cfg.copy(handleSize = it)) }
            Choice("透明度", listOf(0 to "淡", 1 to "中", 2 to "深"), cfg.handleAlpha) { update(cfg.copy(handleAlpha = it)) }
            Hint("調整時把手會亮 3 秒給你看位置（要先打開桌寵）。也可以長按把手直接上下拖。")
        } else Hint("關掉的話，收起寵物後看不到把手，但提醒、睡覺提醒照樣會跳出來；要全部關掉按主頁的「完全關閉」。")
    }
    Group("輪盤旁邊") {
        SwitchRow("顯示重點卡", cfg.wheelGlance, "輪盤打開時，另一邊顯示便利貼、今天接下來的提醒、還沒交的作業；點一下打開記事那一頁") { update(cfg.copy(wheelGlance = it)) }
        IntSlider("課表預覽停留", cfg.ttPeekSec, 1..5, " 秒") { update(cfg.copy(ttPeekSec = it)) }
        Hint("手指滑到輪盤的「課表」上會預覽今天的課，離開後再留這麼久；同時內側冒出 ✏️，滑上去放開就是編輯課表。")
    }
    Group("輪盤項目與順序") {
        val chosen = cfg.menuItems()
        val others = MenuItem.entries.filter { it !in chosen }
        fun save(list: List<MenuItem>) = update(cfg.withMenu(list))
        chosen.forEachIndexed { i, m ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(true, { save(chosen - m) })
                Text("${m.icon} ${m.label}", Modifier.weight(1f))
                TextButton(onClick = { save(chosen.toMutableList().apply { add(i - 1, removeAt(i)) }) }, enabled = i > 0) { Text("↑") }
                TextButton(onClick = { save(chosen.toMutableList().apply { add(i + 1, removeAt(i)) }) }, enabled = i < chosen.size - 1) { Text("↓") }
            }
        }
        others.forEach { m ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(false, { save(chosen + m) })
                Text("${m.icon} ${m.label}", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    Group("🎲 幫我決定的清單") { DecideListEditor() }
    Group("🔦 手電筒") {
        Hint("在輪盤選手電筒就會打開閃光燈；點一下寵物或通知列的「關手電筒」就關掉。")
        if (Build.VERSION.SDK_INT >= 33) Choice("亮度", listOf(0 to "暗", 1 to "中", 2 to "亮"), cfg.torchLevel) { update(cfg.copy(torchLevel = it)) }
        SwitchRow("開太久提醒", cfg.torchRemind, "每 5 分鐘問一次「還要照嗎？」") { update(cfg.copy(torchRemind = it)) }
    }
    Group("💧 喝水") { IntSlider("每日目標", cfg.waterGoal, 4..12, " 杯") { update(cfg.copy(waterGoal = it)) } }
    Group("🕹️ 小遊戲") {
        SwitchRow("掛機打怪", cfg.idleOn, "開著時螢幕最下面有戰鬥列，寵物在裡面打怪；關掉寵物就回到桌面（進度會保留）") { update(cfg.copy(idleOn = it)) }
        SwitchRow("遊戲音效", cfg.gameSound) { update(cfg.copy(gameSound = it)) }
        Choice("掛機戰鬥列位置", listOf(false to "最下面", true to "最上面"), cfg.idleTop) { update(cfg.copy(idleTop = it)) }
        Hint("戰鬥列點不到，手指會穿過去點到底下的 App；按右邊的 ⬆ 升級、▾ 收起、✕ 結束。")
    }
}

@Composable
private fun KeyboardPage(cfg: PetConfig, update: (PetConfig) -> Unit, a11yOn: Boolean, openA11y: () -> Unit) {
    Group("鍵盤模式") {
        SwitchRow("打字時避開鍵盤", cfg.typingDodge, "跳到輸入列上方的角落，不擋到輸入框") { update(cfg.copy(typingDodge = it)) }
        A11yStatus(a11yOn, openA11y)
        Choice("停在哪個角落", listOf(true to "右邊", false to "左邊"), cfg.kbRight) { update(cfg.copy(kbRight = it)) }
        IntSlider("縮小比例", cfg.kbScale, 40..100, "%") { update(cfg.copy(kbScale = it)) }
    }
    Group("動畫") {
        SwitchRow("打字動畫", cfg.typeAnim, "你打字時牠跟著敲鍵盤，打越快敲越快") { update(cfg.copy(typeAnim = it)) }
        SwitchRow("思考動畫", cfg.thinkAnim, "停下來時抬頭托腮、冒思考泡泡") { update(cfg.copy(thinkAnim = it)) }
    }
    Group("點擊") {
        SwitchRow("打字時點擊穿透", cfg.typePass, "點到寵物會直接點到底下的 App，不會擋到按鈕或訊息") { update(cfg.copy(typePass = it)) }
    }
}

@Composable
private fun A11yStatus(on: Boolean, open: () -> Unit) {
    if (on) Hint("✅ 無障礙服務已開啟（只偵測鍵盤位置和全螢幕，不讀取文字）")
    else {
        Hint("需要打開「無障礙 → 桌寵：打字時避開鍵盤」。只用來知道鍵盤位置和是否全螢幕，不會讀取你打的字。")
        OutlinedButton(onClick = open) { Text("前往無障礙設定") }
    }
}

@Composable
private fun NotifyPage(cfg: PetConfig, update: (PetConfig) -> Unit, exactOk: Boolean) {
    val ctx = LocalContext.current
    Group("提醒") {
        Hint("提醒的聲音、震動、橫幅都由系統的通知設定控制。")
        OutlinedButton(onClick = {
            ctx.startActivity(Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, "remind"))
        }) { Text("提醒的音效與震動設定") }
        if (exactOk) Hint("✅ 提醒會準時響")
        else if (Build.VERSION.SDK_INT >= 31) {
            Hint("沒有「鬧鐘與提醒」權限，提醒可能晚幾分鐘。")
            OutlinedButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}"))) }) { Text("允許準時提醒") }
        }
    }
    Group("勿擾時段") {
        SwitchRow("勿擾時段", cfg.quiet, "時段內寵物不自言自語、不打招呼，只有提醒照常") { update(cfg.copy(quiet = it)) }
        if (cfg.quiet) {
            TimeRow("開始", cfg.quietStart) { update(cfg.copy(quietStart = it)) }
            TimeRow("結束", cfg.quietEnd) { update(cfg.copy(quietEnd = it)) }
        }
    }
}

@Composable
private fun AutoPage(cfg: PetConfig, update: (PetConfig) -> Unit, a11yOn: Boolean, openA11y: () -> Unit) {
    val ctx = LocalContext.current
    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        update(cfg.copy(weather = ok)); if (ok) Weather.refresh(ctx, force = true)
    }
    Group("🌙 睡眠提醒") {
        SwitchRow("睡眠提醒", cfg.sleepOn, "時間到了跳到畫面中間、放大提醒你去睡覺") { update(cfg.copy(sleepOn = it)) }
        if (cfg.sleepOn) {
            TimeRow("提醒時間", cfg.sleepAt) { update(cfg.copy(sleepAt = it)) }
            Choice("之後每隔", SleepRemind.INTERVALS.map { it to (if (it == 0) "不再提醒" else "$it 分") }, cfg.sleepEvery) { update(cfg.copy(sleepEvery = it)) }
            if (cfg.sleepEvery > 0) TimeRow("提醒到幾點", cfg.sleepUntil) { update(cfg.copy(sleepUntil = it)) }
            DaysRow(cfg.sleepDays) { update(cfg.copy(sleepDays = it)) }
            var t by remember(cfg.sleepText) { mutableStateOf(cfg.sleepText) }
            OutlinedTextField(t, { t = it; if (it.isNotBlank()) update(cfg.copy(sleepText = it)) }, label = { Text("提醒的話") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Hint("按「去睡了」或「今天不再提醒」今天就不會再出現；打字、看全螢幕影片時會等你結束。")
            OutlinedButton(onClick = { PetService.instance?.previewSleep() }, enabled = PetService.running.value) { Text("現在試一次") }
        }
    }
    Group("📅 課表") {
        Choice("上課前提醒", Timetable.REMIND_CHOICES.map { it to (if (it == 0) "關" else "$it 分") }, cfg.ttRemind) { update(cfg.copy(ttRemind = it)) }
        Choice("上幾天", listOf(5 to "一～五", 6 to "一～六"), cfg.ttDays) { update(cfg.copy(ttDays = it)) }
        IntSlider("一天幾節", cfg.ttPeriods, 4..Timetable.MAX_PERIODS, " 節") { update(cfg.copy(ttPeriods = it, ttTimes = Timetable.timesCsv(Timetable.times(cfg.ttTimes, it)))) }
        SwitchRow("舉牌顯示下一節", cfg.ttBoard, "沒有釘選便利貼時，寵物舉著「下一節 數學」") { update(cfg.copy(ttBoard = it)) }
        SwitchRow("📚 前一天晚上提醒作業", cfg.hwEve, "提醒明天要交的作業") { update(cfg.copy(hwEve = it)) }
        if (cfg.hwEve) TimeRow("晚上幾點", cfg.hwEveAt) { update(cfg.copy(hwEveAt = it)) }
        SwitchRow("📚 當天早上提醒作業", cfg.hwMorn, "提醒今天要交的（還有過期沒交的）") { update(cfg.copy(hwMorn = it)) }
        if (cfg.hwMorn) TimeRow("早上幾點", cfg.hwMornAt) { update(cfg.copy(hwMornAt = it)) }
        Hint("上課前的提醒也會多一句「📚 要交：…」。")
        var showTimes by remember { mutableStateOf(false) }
        TextButton(onClick = { showTimes = !showTimes }) { Text(if (showTimes) "收起每節時間 ▲" else "每節開始時間 ▼") }
        if (showTimes) {
            val times = cfg.periodTimes()
            times.forEachIndexed { i, t ->
                TimeRow("第 ${i + 1} 節", t) { v -> update(cfg.copy(ttTimes = Timetable.timesCsv(times.toMutableList().also { it[i] = v }))) }
            }
        }
        Hint("課表的內容從功能輪盤的「📅 課表」填；放假時在課表按「今天不上課」。")
    }
    Group("🎵 音樂") {
        SwitchRow("放音樂時冒音符", cfg.musicNotes, "手機在播音樂（任何播放器）時，寵物身邊飄出像素音符。只看有沒有在播，不聽內容；打字、全螢幕時不顯示") { update(cfg.copy(musicNotes = it)) }
        if (cfg.musicNotes) Choice("音符多寡", listOf(0 to "少", 1 to "中", 2 to "多"), cfg.musicAmount) { update(cfg.copy(musicAmount = it)) }
    }
    Group("🌙 早晚作息") {
        SwitchRow("早晚作息", cfg.routine, "早上說早安、提醒吃飯、晚上自己去睡") { update(cfg.copy(routine = it)) }
        if (cfg.routine) {
            TimeRow("早安（解鎖時）", cfg.morning) { update(cfg.copy(morning = it)) }
            TimeRow("午餐", cfg.lunch) { update(cfg.copy(lunch = it)) }
            TimeRow("晚餐", cfg.dinner) { update(cfg.copy(dinner = it)) }
            TimeRow("睡覺時間", cfg.night) { update(cfg.copy(night = it)) }
        }
    }
    Group("📺 全螢幕") {
        SwitchRow("全螢幕時自動隱藏", cfg.fullscreenHide, "看影片、玩遊戲時躲起來，結束後從邊緣走回來") { update(cfg.copy(fullscreenHide = it)) }
        if (cfg.fullscreenHide) A11yStatus(a11yOn, openA11y)
    }
    Group("🔋 電量") {
        SwitchRow("電量反應", cfg.battery, "沒電會累、充電會開心") { update(cfg.copy(battery = it)) }
        if (cfg.battery) IntSlider("低電量門檻", cfg.batteryLow, 5..30, "%") { update(cfg.copy(batteryLow = it)) }
    }
    Group("🌦️ 天氣") {
        SwitchRow("天氣反應", cfg.weather, "下雨撐傘、很熱拿扇子、很冷圍圍巾") {
            if (it && !Weather.hasPermission(ctx)) locPerm.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            else { update(cfg.copy(weather = it)); if (it) Weather.refresh(ctx, force = true) }
        }
        if (cfg.weather) Hint("用大概位置查天氣（Open-Meteo），每 30 分鐘更新一次。")
    }
    Group("🍤 肚子") {
        SwitchRow("太久沒餵會喊餓", cfg.hungry) { update(cfg.copy(hungry = it)) }
    }
}

@Composable
private fun ChatPage(cfg: PetConfig, update: (PetConfig) -> Unit) {
    Group("說話") {
        SwitchRow("偶爾自言自語", cfg.chatty) { update(cfg.copy(chatty = it)) }
        if (cfg.chatty) Choice("說話頻率", listOf(0 to "少", 1 to "中", 2 to "多"), cfg.chatFreq) { update(cfg.copy(chatFreq = it)) }
    }
    Group("名字與台詞") {
        OutlinedTextField(cfg.name, { update(cfg.copy(name = it)) }, label = { Text("名字") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            cfg.phrases, { update(cfg.copy(phrases = it)) },
            label = { Text("台詞（一行一句）") }, minLines = 4, modifier = Modifier.fillMaxWidth(),
        )
        TextButton(onClick = { update(cfg.copy(phrases = PetConfig.DEFAULT_PHRASES)) }) { Text("恢復預設台詞") }
    }
}

@Composable
private fun AppPage(cfg: PetConfig, update: (PetConfig) -> Unit) {
    Group("外觀主題") {
        Choice("主題", listOf("system" to "跟隨系統", "light" to "淺色", "dark" to "深色"), cfg.theme) { update(cfg.copy(theme = it)) }
        Hint("設定頁、功能面板、輪盤和對話泡泡都會跟著變。")
    }
    Group("啟動") {
        SwitchRow("開機後自動放出寵物", cfg.bootStart) { update(cfg.copy(bootStart = it)) }
        OutlinedButton(onClick = { update(cfg.copy(onboarded = false)) }) { Text("重新看一次權限引導") }
    }
    Group("關於") {
        Text("桌寵 v${Manual.CURRENT}")
    }
}

@Composable
private fun DataPage(update: (PetConfig) -> Unit) {
    val ctx = LocalContext.current
    var confirm by remember { mutableStateOf<String?>(null) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) runCatching {
            ctx.contentResolver.openOutputStream(uri)!!.use { it.write(Backup.export(ctx).toByteArray()) }
            Toast.makeText(ctx, "備份好了", Toast.LENGTH_SHORT).show()
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching { ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.getOrNull()
        val ok = text != null && Backup.import(ctx, text)
        if (ok) { update(PetConfig.load(PetConfig.prefs(ctx))); Reminders.rescheduleAll(ctx) }
        Toast.makeText(ctx, if (ok) "還原完成" else "這個檔案不是桌寵的備份", Toast.LENGTH_SHORT).show()
    }
    Group("備份") {
        Hint("設定、提醒、便利貼、倒數日、喝水紀錄、親密度都會存進一個檔案。")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { exporter.launch("桌寵備份-${java.time.LocalDate.now()}.json") }) { Text("匯出備份") }
            OutlinedButton(onClick = { importer.launch(arrayOf("application/json", "text/plain", "*/*")) }) { Text("從備份還原") }
        }
    }
    Group("重設") {
        OutlinedButton(onClick = { confirm = "affection" }) { Text("重設親密度與配件") }
        OutlinedButton(onClick = { confirm = "settings" }) { Text("所有設定恢復預設") }
        OutlinedButton(onClick = { confirm = "data" }, colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("清除所有資料") }
        Hint("清除資料會刪掉提醒、便利貼、倒數日、喝水紀錄、親密度和決定清單，設定會保留。")
    }
    confirm?.let { what ->
        val msg = when (what) { "affection" -> "親密度歸零、配件拿下來？"; "settings" -> "所有設定恢復成預設值？"; else -> "確定要清除所有資料嗎？這個動作沒辦法復原。" }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("確定嗎？") }, text = { Text(msg) },
            confirmButton = {
                TextButton(onClick = {
                    when (what) {
                        "affection" -> { PetData.affection = 0; PetData.hat = ""; PetData.glasses = false; PetData.scarf = false; PetData.save(ctx) }
                        "settings" -> update(PetConfig())
                        else -> Backup.clearData(ctx)
                    }
                    confirm = null
                }) { Text("確定") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("取消") } },
        )
    }
}
