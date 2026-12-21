package tw.deskpet

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 各個權限現在的狀態（回到 App 時重新檢查） */
data class Perms(
    val notify: Boolean, val overlay: Boolean, val battery: Boolean, val a11y: Boolean, val exact: Boolean,
)

/** 權限引導的一步 */
private data class Step(
    val icon: String, val title: String, val why: String, val ok: Boolean?, val button: String?,
    val required: Boolean = false, val extra: String? = null, val action: () -> Unit = {},
)

/**
 * 第一次打開的權限引導：一步一步開權限。每一步都能略過，最後可以直接放出寵物。
 * 設定 → App 可以再看一次。
 */
@Composable
fun Onboarding(
    cfg: PetConfig, perms: Perms,
    askNotify: () -> Unit, askOverlay: () -> Unit, askBattery: () -> Unit, openA11y: () -> Unit, askExact: () -> Unit,
    startStep: Int = 0,
    finish: (start: Boolean) -> Unit,
) {
    val steps = buildList {
        add(Step("👋", "嗨！我是${cfg.name}", "我會住在你的桌面上陪你。先花一分鐘幫我開幾個權限，之後都能在設定裡改。", null, null))
        if (Build.VERSION.SDK_INT >= 33) add(Step("🔔", "通知", "通知列會有一個常駐的「桌寵」，可以從那裡叫醒我、收起來、關手電筒；提醒時間到也會通知你。",
            perms.notify, "允許通知", action = askNotify))
        add(Step("📱", "顯示在其他應用程式上層", "這個一定要開，我才能出現在桌面和其他 App 上面。按下去後，在清單裡找到「桌寵」打開，再回來。",
            perms.overlay, "前往授權", required = true, action = askOverlay))
        add(Step("🔋", "電池：不限制", "有些手機會在背景把我關掉，讓我突然不見。設成「不限制」我就能一直陪你。",
            perms.battery, "設成不限制", extra = "小米、OPPO、vivo 等手機還要在手機管家裡打開「自啟動」。", action = askBattery))
        add(Step("⌨️", "無障礙服務（可略過）", "打字時我會跳到鍵盤上方不擋路、看全螢幕影片時自動躲起來。只看鍵盤位置和是否全螢幕，不會讀取你打的字。",
            perms.a11y, "前往無障礙設定", extra = "在清單裡找到「桌寵」打開。", action = openA11y))
        if (Build.VERSION.SDK_INT >= 31) add(Step("⏰", "準時提醒（可略過）", "讓「提醒」和睡眠提醒準時跳出來，不會晚幾分鐘。",
            perms.exact, "允許準時提醒", action = askExact))
        add(Step("🎉", "準備好了！", "天氣反應要用到大概位置，打開時才會問你。\n主頁右上角「📖 說明」有每個功能的教學。", null, null))
    }
    var i by rememberSaveable { mutableIntStateOf(startStep) }
    val s = steps[i.coerceIn(0, steps.lastIndex)]
    val last = i >= steps.lastIndex

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 16.dp)) {
        // 進度點
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            steps.indices.forEach { k ->
                Box(Modifier.padding(end = 6.dp).size(if (k == i) 22.dp else 8.dp, 8.dp).border(1.dp, pxInk)
                    .background(if (k <= i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant))
            }
            Spacer(Modifier.weight(1f))
            if (!last) PxTextButton(onClick = { finish(false) }) { Text("全部略過") }
        }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
        ) {
            if (i == 0 || last) Box(Modifier.fillMaxWidth()) { PetPreview(cfg) }
            else Text(s.icon, fontSize = 64.sp)
            Spacer(Modifier.height(16.dp))
            Text(s.title, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(s.why, fontSize = 16.sp, lineHeight = 24.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            s.extra?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, fontSize = 13.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(20.dp))
            when (s.ok) {
                true -> Text("✅ 已經開好了", fontWeight = FontWeight.Bold, color = Color(0xFF2E7D32), fontSize = 16.sp)
                false -> PxOutlinedButton(onClick = s.action) { Text(s.button ?: "") }
                null -> Unit
            }
            if (s.required && s.ok == false) {
                Spacer(Modifier.height(8.dp))
                Text("沒開這個寵物出不來喔", fontSize = 13.sp, color = MaterialTheme.colorScheme.error)
            }
        }
        // 下面的按鈕
        if (last) {
            PxButton(onClick = { finish(true) }, enabled = perms.overlay, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("放出寵物！", fontSize = 17.sp) }
            PxTextButton(onClick = { finish(false) }, modifier = Modifier.fillMaxWidth()) { Text(if (perms.overlay) "先不要，進設定" else "進設定（之後再開權限）") }
        } else Row(Modifier.fillMaxWidth()) {
            if (i > 0) PxTextButton(onClick = { i-- }) { Text("‹ 上一步") }
            Spacer(Modifier.weight(1f))
            PxButton(onClick = { i++ }) {
                Text(if (s.ok == false) "略過 ›" else "下一步 ›")
            }
        }
    }
}
