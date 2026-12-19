package tw.deskpet

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.io.File
import kotlin.math.max

class MainActivity : ComponentActivity() {
    private val canDraw = mutableStateOf(false)
    private val a11yOn = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PetData.load(this)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFFD9622B), secondary = Color(0xFF2E7D6B))) {
                SettingsScreen(
                    canDraw = canDraw.value,
                    a11yOn = a11yOn.value,
                    openA11y = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                    askOverlay = {
                        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                    },
                )
            }
        }
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
    }

    override fun onResume() {
        super.onResume()
        canDraw.value = Settings.canDrawOverlays(this)
        a11yOn.value = KeyboardWatcher.isEnabled(this)
    }
}

/** 把挑選的圖片縮到最長邊 512px 存進 App 內部 */
private fun importImage(ctx: android.content.Context, uri: Uri): Boolean = runCatching {
    val src = ctx.contentResolver.openInputStream(uri).use { BitmapFactory.decodeStream(it) } ?: return false
    val s = 512f / max(src.width, src.height)
    val bmp = if (s < 1f) Bitmap.createScaledBitmap(src, (src.width * s).toInt(), (src.height * s).toInt(), true) else src
    File(ctx.filesDir, PetConfig.CUSTOM_FILE).outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    true
}.getOrDefault(false)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(canDraw: Boolean, askOverlay: () -> Unit, a11yOn: Boolean = false, openA11y: () -> Unit = {}) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { PetConfig.prefs(ctx) }
    var cfg by remember { mutableStateOf(PetConfig.load(prefs)) }
    fun update(c: PetConfig) { cfg = c; c.save(prefs) }
    var custom by remember { mutableStateOf(PetPainter.loadCustom(ctx)) }
    val running by PetService.running

    val locPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        update(cfg.copy(weather = ok))
        if (ok) Weather.refresh(ctx, force = true)
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && importImage(ctx, uri)) {
            custom = PetPainter.loadCustom(ctx)
            update(cfg.copy(useCustomImage = true, customStamp = System.currentTimeMillis()))
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("桌寵", fontWeight = FontWeight.Bold) }) }) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Preview(cfg, custom)

            if (!canDraw) {
                Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0))) {
                    Column(Modifier.padding(16.dp)) {
                        Text("需要「顯示在其他應用程式上層」權限", fontWeight = FontWeight.Bold)
                        Text("寵物才能出現在桌面和其他 App 上面。", style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = askOverlay) { Text("前往授權") }
                    }
                }
            }
            Button(
                onClick = { if (running) PetService.stop(ctx) else PetService.start(ctx) },
                enabled = canDraw,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = if (running) ButtonDefaults.buttonColors(containerColor = Color(0xFF757575)) else ButtonDefaults.buttonColors(),
            ) { Text(if (running) "收起寵物" else "放出寵物！") }

            Section("外觀") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(!cfg.useCustomImage, { update(cfg.copy(useCustomImage = false)) }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("像素螃蟹") }
                    SegmentedButton(cfg.useCustomImage, {
                        if (custom == null) picker.launch("image/*") else update(cfg.copy(useCustomImage = true))
                    }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("自訂圖片") }
                }
                if (cfg.useCustomImage) {
                    OutlinedButton(onClick = { picker.launch("image/*") }) { Text("換一張圖片") }
                    Hint("建議用去背的 PNG，角色面朝左。寵物會自動彈跳、擠壓、翻面。")
                } else {
                    Label("顏色")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(PetConfig.COLORS) { c ->
                            Box(
                                Modifier.size(36.dp).clip(CircleShape).background(Color(c))
                                    .border(if (c == cfg.color) 3.dp else 0.dp, Color.Black.copy(alpha = 0.6f), CircleShape)
                                    .clickable { update(cfg.copy(color = c)) },
                            )
                        }
                    }
                    val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(cfg.color, it) }
                    Label("色相微調")
                    Slider(hsv[0], { h -> update(cfg.copy(color = android.graphics.Color.HSVToColor(floatArrayOf(h, max(hsv[1], 0.5f), max(hsv[2], 0.6f))))) }, valueRange = 0f..360f)
                }
                IntSlider("大小", cfg.size, 2..12) { update(cfg.copy(size = it)) }
                IntSlider("不透明度", cfg.alpha, 30..100, "%") { update(cfg.copy(alpha = it)) }
                IntSlider("數量", cfg.count, 1..5, " 隻") { update(cfg.copy(count = it)) }
            }

            Section("個性") {
                IntSlider("走路速度", cfg.speed, 20..200) { update(cfg.copy(speed = it)) }
                IntSlider("活潑度", cfg.activity, 0..100, "%") { update(cfg.copy(activity = it)) }
                SwitchRow("重力（放手後掉到底部）", cfg.gravity) { update(cfg.copy(gravity = it)) }
                SwitchRow("閒太久會睡覺", cfg.sleepy) { update(cfg.copy(sleepy = it)) }
                SwitchRow("偶爾自言自語", cfg.chatty) { update(cfg.copy(chatty = it)) }
            }

            Section("功能輪盤") {
                Hint("把寵物拖到螢幕右側中間的圓圈裡放開，就會打開輪盤。勾選要放進去的功能：")
                val chosen = cfg.menuItems()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MenuItem.entries.forEach { m ->
                        FilterChip(m in chosen, {
                            val list = if (m in chosen) chosen - m else MenuItem.entries.filter { it in chosen || it == m }
                            update(cfg.copy(menu = list.joinToString(",") { it.id }))
                        }, label = { Text("${m.icon} ${m.label}") })
                    }
                }
                IntSlider("每日喝水目標", cfg.waterGoal, 4..12, " 杯") { update(cfg.copy(waterGoal = it)) }
            }

            Section("自動反應") {
                SwitchRow("打字時避開鍵盤＋打字動畫", cfg.typingDodge) { update(cfg.copy(typingDodge = it)) }
                if (cfg.typingDodge && !a11yOn) {
                    Hint("需要打開「無障礙 → 桌寵：打字時避開鍵盤」。只用來知道鍵盤的位置，不會讀取你打的字。")
                    OutlinedButton(onClick = openA11y) { Text("前往無障礙設定") }
                } else if (cfg.typingDodge) Hint("✅ 已開啟")
                SwitchRow("電量反應（沒電會累、充電會開心）", cfg.battery) { update(cfg.copy(battery = it)) }
                SwitchRow("天氣反應（下雨撐傘、很熱拿扇子）", cfg.weather) {
                    if (it && !Weather.hasPermission(ctx)) locPerm.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    else { update(cfg.copy(weather = it)); if (it) Weather.refresh(ctx, force = true) }
                }
                if (cfg.weather) Hint("用大概位置查天氣（Open-Meteo），每 30 分鐘更新一次。")
            }

            Section("對話") {
                OutlinedTextField(cfg.name, { update(cfg.copy(name = it)) }, label = { Text("名字") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    cfg.phrases, { update(cfg.copy(phrases = it)) },
                    label = { Text("台詞（一行一句，點牠或自言自語時隨機說）") },
                    minLines = 4, modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { update(cfg.copy(phrases = PetConfig.DEFAULT_PHRASES)) }) { Text("恢復預設台詞") }
            }

            Hint("玩法：點一下牠會跳起來說話；按住可以拖著走，甩出去會飛；拖到右側圓圈打開功能輪盤；放著不管會睡著。")
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** 設定頁頂端的即時預覽，會輪流播放各種動作 */
@Composable
private fun Preview(cfg: PetConfig, custom: Bitmap?) {
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) { while (true) { delay(33); t += 0.033f } }
    val cycle = t % 8.5f
    val pose = when {
        cycle < 2.5f -> if ((t / 0.6f).toInt() % 2 == 0) Pose.IDLE_B else Pose.IDLE_A
        cycle < 5f -> if ((t / 0.15f).toInt() % 2 == 0) Pose.WALK_A else Pose.WALK_B
        cycle < 6f -> Pose.HAPPY
        cycle < 7f -> if ((t / 0.12f).toInt() % 2 == 0) Pose.TYPE_A else Pose.TYPE_B
        else -> Pose.SLEEP
    }
    val density = LocalDensity.current.density
    val (w, h) = PetPainter.boxSize(cfg, density)
    Box(
        Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFFF1ECE4)),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Text(cfg.name + if (pose == Pose.SLEEP) "  Zzz…" else "", Modifier.align(Alignment.TopStart).padding(12.dp), fontWeight = FontWeight.Bold)
        Canvas(Modifier.padding(bottom = 16.dp).size((w / density).dp, (h / density).dp)) {
            drawIntoCanvas { c ->
                c.nativeCanvas.save()
                c.nativeCanvas.saveLayerAlpha(0f, 0f, size.width, size.height, (cfg.alpha * 255 / 100))
                val deco = Deco(hat = PetData.hat, glasses = PetData.glasses, scarf = PetData.scarf)
                PetPainter.draw(c.nativeCanvas, cfg, custom, pose, size.width, size.height, if (cycle in 3.75f..5f) 1 else -1, t, deco)
                c.nativeCanvas.restore()
                c.nativeCanvas.restore()
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@Composable private fun Label(s: String) = Text(s, style = MaterialTheme.typography.labelLarge)
@Composable private fun Hint(s: String) = Text(s, style = MaterialTheme.typography.bodySmall, color = Color.Gray)

@Composable
private fun IntSlider(label: String, value: Int, range: IntRange, unit: String = "", onChange: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Label(label); Spacer(Modifier.weight(1f)); Text("$value$unit", style = MaterialTheme.typography.bodyMedium)
    }
    Slider(
        value.toFloat(), { onChange(it.toInt()) },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        steps = if (range.last - range.first <= 12) range.last - range.first - 1 else 0,
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f)); Switch(checked, onChange)
    }
}
