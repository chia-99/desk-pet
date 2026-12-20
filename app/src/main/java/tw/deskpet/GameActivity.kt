package tw.deskpet

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import kotlin.math.sin
import kotlin.random.Random

/** 🕹️ 小遊戲「往上爬！」：全螢幕的古早街機畫面，主角是你的寵物 */
class GameActivity : ComponentActivity() {
    companion object {
        /** 玩遊戲時桌面上的寵物先躲起來 */
        @Volatile var showing = false
            private set

        fun start(ctx: Context) = ctx.startActivity(
            Intent(ctx, GameActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
    }

    private val paused = mutableStateOf(false)
    private var tone: ToneGenerator? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        PetData.load(this)
        val cfg = PetConfig.load(PetConfig.prefs(this))
        val custom = PetPainter.loadCustom(this)
        tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 55) }.getOrNull()
        val gp = getSharedPreferences("game", MODE_PRIVATE)
        setContent {
            var mute by remember { mutableStateOf(gp.getBoolean("mute", false)) }
            GameScreen(
                cfg, custom, mute = mute, paused = paused.value,
                onMute = { mute = !mute; gp.edit().putBoolean("mute", mute).apply() },
                onResume = { paused.value = false },
                onSound = { if (!mute) play(it) },
                onOver = { floor -> PetData.gameOver(this, floor) },
                onExit = { finish() },
            )
        }
    }

    private fun play(e: ClimbGame.Event) {
        val t = tone ?: return
        when (e) {
            ClimbGame.Event.BOUNCE -> t.startTone(ToneGenerator.TONE_PROP_BEEP, 35)
            ClimbGame.Event.SPRING -> t.startTone(ToneGenerator.TONE_PROP_BEEP2, 90)
            ClimbGame.Event.CRUMBLE -> t.startTone(ToneGenerator.TONE_CDMA_PIP, 60)
            ClimbGame.Event.HURT -> t.startTone(ToneGenerator.TONE_PROP_NACK, 160)
            ClimbGame.Event.FLOOR10 -> t.startTone(ToneGenerator.TONE_PROP_ACK, 120)
            ClimbGame.Event.OVER -> t.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 400)
        }
    }

    override fun onResume() { super.onResume(); showing = true }
    override fun onPause() { showing = false; paused.value = true; super.onPause() }
    override fun onDestroy() { tone?.release(); tone = null; super.onDestroy() }
}

private enum class Phase { TITLE, PLAY, OVER }

private val Bg = Color(0xFF12142B)
private val Neon = Color(0xFFFF4D9D)
private val Gold = Color(0xFFFFD23F)
private val Cyan = Color(0xFF4DE1FF)
private val Pixel = TextStyle(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = Color.White)

/**
 * @param demo 截圖用：直接顯示這一局的畫面（不會動）
 * @param startPhase 截圖用
 */
@Composable
fun GameScreen(
    cfg: PetConfig, custom: Bitmap?, mute: Boolean, paused: Boolean = false,
    onMute: () -> Unit = {}, onResume: () -> Unit = {}, onSound: (ClimbGame.Event) -> Unit = {},
    onOver: (Int) -> Pair<Int, Int> = { -1 to 0 }, onExit: () -> Unit = {},
    demo: ClimbGame? = null, startPhase: String = "title", frozenTime: Float? = null, overResult: Pair<Int, Int>? = null,
) {
    var size by remember { mutableStateOf(IntSize.Zero) }
    var phase by remember { mutableStateOf(Phase.valueOf(startPhase.uppercase())) }
    var game by remember { mutableStateOf(demo) }
    var frame by remember { mutableIntStateOf(0) }
    var clock by remember { mutableFloatStateOf(frozenTime ?: 0f) }
    var dir by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf(overResult ?: (-1 to 0)) }
    var lastFloor by remember { mutableIntStateOf(demo?.floor ?: 0) }
    var overAt by remember { mutableFloatStateOf(0f) }

    fun newGame() {
        if (size.width == 0) return
        game = ClimbGame(viewH = 100f * size.height / size.width, seed = Random.nextLong())
        dir = 0; phase = Phase.PLAY
    }

    // 主迴圈：標題畫面只讓 INSERT COIN 閃，遊戲中每幀前進
    LaunchedEffect(frozenTime) {
        if (frozenTime != null) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 0.016f else ((now - last) / 1e9f).coerceAtMost(0.05f)
                last = now
                clock += dt
                val g = game
                if (phase == Phase.PLAY && g != null && !paused) {
                    g.tick(dt, dir)
                    g.events.forEach(onSound); g.events.clear()
                    if (g.over) {
                        lastFloor = g.floor; result = onOver(g.floor)
                        phase = Phase.OVER; overAt = clock
                    }
                }
                frame++
            }
        }
    }

    Box(
        Modifier.fillMaxSize().background(Bg).onSizeChanged { size = it }
            .pointerInput(Unit) {
                // 按住左半邊往左、右半邊往右；多指時看最後按下的那隻
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (phase != Phase.PLAY) return@awaitEachGesture
                    var x = down.position.x
                    dir = if (x < size.width / 2f) -1 else 1
                    while (true) {
                        val ev = awaitPointerEvent(PointerEventPass.Main)
                        val pressed = ev.changes.filter { it.pressed }
                        if (pressed.isEmpty()) { dir = 0; break }
                        x = pressed.last().position.x
                        dir = if (x < size.width / 2f) -1 else 1
                    }
                }
            },
    ) {
        val f = frame   // 每幀重畫
        Canvas(Modifier.fillMaxSize()) {
            f.hashCode()
            drawStars(clock, game?.camY ?: 0f)
            game?.let { g -> if (phase != Phase.TITLE) drawWorld(g, cfg, custom, clock, dir) }
            drawScanlines()
        }

        when (phase) {
            Phase.TITLE -> TitleScreen(clock, onStart = { newGame() })
            Phase.PLAY -> game?.let { g -> Hud(g, mute, onMute, onExit) }
            Phase.OVER -> OverScreen(lastFloor, result, clock - overAt > 0.8f || frozenTime != null, onRetry = { newGame() }, onTitle = { phase = Phase.TITLE })
        }
        if (phase == Phase.TITLE) {
            Row(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ArcadeBtn(if (mute) "🔇" else "🔊", onMute)
                ArcadeBtn("✕", onExit)
            }
        }
        if (paused && phase == Phase.PLAY) {
            Box(Modifier.fillMaxSize().background(Color(0xAA000000)).clickable(onClick = onResume), contentAlignment = Alignment.Center) {
                Text("PAUSED\n\n點一下繼續", style = Pixel.copy(fontSize = 22.sp, color = Gold, textAlign = TextAlign.Center))
            }
        }
    }
}

@Composable
private fun ArcadeBtn(t: String, onClick: () -> Unit) =
    Box(
        Modifier.size(40.dp).border(2.dp, Cyan, RoundedCornerShape(6.dp)).background(Color(0x66000000), RoundedCornerShape(6.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(t, style = Pixel.copy(fontSize = 16.sp)) }

@Composable
private fun TitleScreen(clock: Float, onStart: () -> Unit) {
    Column(
        Modifier.fillMaxSize().clickable(onClick = onStart).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text("往上爬！", style = Pixel.copy(fontSize = 46.sp, color = Neon, shadow = androidx.compose.ui.graphics.Shadow(Color(0xFF7A1048), Offset(6f, 6f), 0f)))
        Text("CLIMB  UP!", style = Pixel.copy(fontSize = 20.sp, color = Cyan, letterSpacing = 4.sp))
        Spacer(Modifier.height(10.dp))
        Text("桌 寵 街 機", style = Pixel.copy(fontSize = 13.sp, color = Color(0xFF9AA0C8)))
        Spacer(Modifier.height(34.dp))
        Text("── HI-SCORE ──", style = Pixel.copy(fontSize = 15.sp, color = Gold))
        Spacer(Modifier.height(8.dp))
        val top = PetData.hiScores.toList()
        for (i in 0 until 5) {
            val s = top.getOrNull(i)
            Text(
                "${i + 1}.  " + (if (s == null) "---  ---" else "第 %3d 層".format(s)),
                style = Pixel.copy(fontSize = 15.sp, color = if (i == 0 && s != null) Gold else Color.White),
            )
        }
        Spacer(Modifier.height(40.dp))
        if ((clock * 2f).toInt() % 2 == 0) Text("- INSERT COIN -", style = Pixel.copy(fontSize = 20.sp, color = Color.White))
        else Spacer(Modifier.height(28.dp))
        Spacer(Modifier.height(8.dp))
        Text("點畫面開始", style = Pixel.copy(fontSize = 13.sp, color = Color(0xFF9AA0C8)))
        Spacer(Modifier.height(30.dp))
        Text("按住左邊往左 ◀　▶ 按住右邊往右\n踩到台階會自己彈起來，一直往上爬！", style = Pixel.copy(fontSize = 12.sp, color = Color(0xFFB8BCE0), textAlign = TextAlign.Center))
        Spacer(Modifier.height(14.dp))
        Text("🟫 一般  🟨 彈簧  🟦 會動  ▒ 會碎  🔺 尖刺 -1❤", style = Pixel.copy(fontSize = 11.sp, color = Color(0xFFB8BCE0)))
    }
}

@Composable
private fun BoxScope.Hud(g: ClimbGame, mute: Boolean, onMute: () -> Unit, onExit: () -> Unit) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("第 ${g.floor} 層", style = Pixel.copy(fontSize = 22.sp, color = Gold))
            Text("HI ${maxOf(PetData.hiScores.firstOrNull() ?: 0, g.floor)}", style = Pixel.copy(fontSize = 12.sp, color = Color(0xFF9AA0C8)))
        }
        Text("❤".repeat(g.hp.coerceAtLeast(0)) + "♡".repeat((ClimbGame.MAX_HP - g.hp).coerceAtLeast(0)), style = Pixel.copy(fontSize = 22.sp, color = Neon))
        Spacer(Modifier.width(12.dp))
        ArcadeBtn(if (mute) "🔇" else "🔊", onMute)
        Spacer(Modifier.width(8.dp))
        ArcadeBtn("✕", onExit)
    }
    if (g.time < 3f) {
        Text(
            "◀ 按住左邊　　　按住右邊 ▶", Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 28.dp),
            style = Pixel.copy(fontSize = 14.sp, color = Cyan),
        )
    }
}

@Composable
private fun OverScreen(floor: Int, result: Pair<Int, Int>, ready: Boolean, onRetry: () -> Unit, onTitle: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Color(0x99000000)).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text("GAME OVER", style = Pixel.copy(fontSize = 38.sp, color = Neon))
        Spacer(Modifier.height(18.dp))
        Text("爬到第 $floor 層", style = Pixel.copy(fontSize = 24.sp, color = Gold))
        Spacer(Modifier.height(10.dp))
        val (rank, add) = result
        if (rank == 0) Text("★ NEW RECORD ★", style = Pixel.copy(fontSize = 18.sp, color = Cyan))
        else if (rank > 0) Text("排行第 ${rank + 1} 名！", style = Pixel.copy(fontSize = 16.sp, color = Cyan))
        if (add > 0) Text("親密度 +$add 💕", style = Pixel.copy(fontSize = 15.sp, color = Color.White))
        Spacer(Modifier.height(36.dp))
        if (ready) {
            Box(Modifier.border(3.dp, Gold, RoundedCornerShape(6.dp)).clickable(onClick = onRetry).padding(horizontal = 28.dp, vertical = 12.dp)) {
                Text("▶ 再玩一次", style = Pixel.copy(fontSize = 18.sp, color = Gold))
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.clickable(onClick = onTitle).padding(10.dp)) { Text("回標題", style = Pixel.copy(fontSize = 14.sp, color = Color(0xFF9AA0C8))) }
        }
    }
}

// ================= 畫面 =================

private fun DrawScope.drawStars(t: Float, cam: Float) {
    val r = Random(7)
    val px = size.width / 120f
    repeat(60) {
        val x = r.nextFloat() * size.width
        val y0 = r.nextFloat() * size.height
        // 星星跟著鏡頭慢慢往下移（視差）
        val y = ((y0 + cam * px * 0.25f) % size.height + size.height) % size.height
        val a = 0.25f + 0.35f * ((sin(t * 2f + it) + 1f) / 2f)
        drawRect(Color.White.copy(alpha = a), Offset(x, y), Size(px * 0.6f, px * 0.6f))
    }
}

private fun DrawScope.drawScanlines() {
    val step = 3.dp.toPx()
    var y = 0f
    while (y < size.height) { drawRect(Color(0x22000000), Offset(0f, y), Size(size.width, step / 2)); y += step }
}

private val STEP_TOP = mapOf(
    ClimbGame.Kind.NORMAL to Color(0xFFB07A4A), ClimbGame.Kind.SPRING to Color(0xFFB07A4A),
    ClimbGame.Kind.CRUMBLE to Color(0xFF9C9AA8), ClimbGame.Kind.SPIKE to Color(0xFF8A5A3A),
    ClimbGame.Kind.MOVING to Color(0xFF4A90D9),
)

private fun DrawScope.drawWorld(g: ClimbGame, cfg: PetConfig, custom: Bitmap?, t: Float, dir: Int) {
    val u = size.width / ClimbGame.WIDTH
    fun sy(wy: Float) = size.height - (wy - g.camY) * u
    val p = u * 1f   // 一個像素格
    for (s in g.steps) {
        if (s.broken && s.breakT > 0.6f) continue
        val drop = if (s.broken) s.breakT * s.breakT * 60f * u else 0f
        val top = sy(s.y) + drop
        val left = s.x * u; val w = s.w * u
        val alpha = if (s.broken) (1f - s.breakT / 0.6f).coerceIn(0f, 1f) else 1f
        val base = STEP_TOP.getValue(s.kind)
        // 台階：亮的上緣、暗的側面
        drawRect(base.copy(alpha = alpha), Offset(left, top), Size(w, 3 * p))
        drawRect(base.copy(red = base.red * 0.6f, green = base.green * 0.6f, blue = base.blue * 0.6f, alpha = alpha), Offset(left, top + 3 * p), Size(w, 2 * p))
        if (s.floor == 0) drawRect(Color(0xFF3B2A20), Offset(0f, top + 5 * p), Size(size.width, size.height))
        when (s.kind) {
            ClimbGame.Kind.SPRING -> {
                val cx = left + w / 2
                drawRect(Color(0xFFFFD23F), Offset(cx - 3 * p, top - 1.5f * p), Size(6 * p, 1.5f * p))
                for (k in 0 until 2) drawRect(Color(0xFFCFCFCF), Offset(cx - 2 * p + k * 2.5f * p, top - 3 * p), Size(1.2f * p, 1.5f * p))
                drawRect(Color(0xFFFFD23F), Offset(cx - 3 * p, top - 4 * p), Size(6 * p, 1.2f * p))
            }
            ClimbGame.Kind.SPIKE -> {
                var x = left
                while (x + 3 * p <= left + w) {
                    val path = Path().apply { moveTo(x, top); lineTo(x + 1.5f * p, top - 3 * p); lineTo(x + 3 * p, top); close() }
                    drawPath(path, Color(0xFFE53950))
                    x += 3 * p
                }
            }
            ClimbGame.Kind.CRUMBLE -> {
                var x = left + 2 * p
                while (x < left + w - 2 * p) { drawRect(Color(0xFF55546A).copy(alpha = alpha), Offset(x, top + p), Size(p * 0.8f, 2.5f * p)); x += 5 * p }
            }
            ClimbGame.Kind.MOVING -> {
                drawRect(Color(0xFFBFE3FF), Offset(left + p, top + p), Size(1.5f * p, p))
                drawRect(Color(0xFFBFE3FF), Offset(left + w - 2.5f * p, top + p), Size(1.5f * p, p))
            }
            else -> Unit
        }
    }
    // 寵物：腳底對齊 y
    if (g.blinking()) return
    val bw = ClimbGame.PET_W * 1.25f * u
    val bh = bw * PetPainter.GH / PetPainter.GW
    val left = g.x * u - bw / 2
    val bottom = sy(g.y)
    val pose = when {
        g.over -> Pose.DIZZY
        g.vy > ClimbGame.BOUNCE * 1.1f -> Pose.HAPPY
        dir != 0 -> if ((t * 8).toInt() % 2 == 0) Pose.WALK_A else Pose.WALK_B
        g.sinceLand < 0.12f -> Pose.IDLE_B
        else -> Pose.IDLE_A
    }
    drawIntoCanvas {
        val c = it.nativeCanvas
        c.save(); c.translate(left, bottom - bh)
        PetPainter.draw(c, cfg, custom, pose, bw, bh, if (g.facing == 0) 1 else g.facing, t)
        c.restore()
    }
}

/** 截圖用：跑一局到某個時間點 */
fun demoClimb(viewH: Float, seconds: Float, seed: Long = 3): ClimbGame {
    val g = ClimbGame(viewH, seed)
    var t = 0f
    var landY = 0f
    while (t < seconds && !g.over) {
        // 簡單的自動玩家：往上一層（比上次落地高）最近的安全台階移動
        if (g.sinceLand == 0f) landY = g.y
        val target = g.steps.filter { it.y > landY + 1f && !it.broken && it.kind != ClimbGame.Kind.SPIKE }.minByOrNull { it.y }
        val dx = target?.let { it.x + it.w / 2 - g.x } ?: 0f
        g.tick(1 / 60f, if (dx > 2f) 1 else if (dx < -2f) -1 else 0)
        g.events.clear()
        t += 1 / 60f
    }
    return g
}
