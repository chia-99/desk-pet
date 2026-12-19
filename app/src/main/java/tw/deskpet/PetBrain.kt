package tw.deskpet

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

enum class PetState { IDLE, WALK, SLEEP, HAPPY, DRAGGED, FALLING, TYPING, STANDBY, HIDDEN }

/** 一隻寵物的行為與物理，不碰任何 Android API，方便單元測試 */
class PetBrain(private val rnd: Random = Random.Default) {
    data class Params(
        val speed: Float,           // 走路速度 px/s
        val activity: Float,        // 活潑度 0..1
        val gravity: Boolean,       // 放手後會掉到底部
        val sleepy: Boolean,        // 閒太久會睡覺
        val chatty: Boolean,        // 偶爾自言自語
        val g: Float = 3000f,       // 重力加速度 px/s²
        val tired: Boolean = false, // 沒電了：走得慢、很快就睡
        val sleepAfter: Float = 30f,
        val sleepLen: Float = 30f,
        val night: Boolean = false, // 晚上：很快就睡、睡很久
        val chatRate: Float = 1f,   // 說話頻率倍數
        val edgeHide: Boolean = false,
        val edgeOut: Float = 0f,    // 躲幾秒後自己出來，0 = 不會
    )

    var x = 0f; var y = 0f
    var vx = 0f; var vy = 0f
    var w = 1f; var h = 1f
    var facing = -1
    var state = PetState.FALLING; private set
    var stateTime = 0f; private set
    /** 開心時往上跳的高度（只影響顯示位置） */
    var hop = 0f; private set
    /** 想說話了，由外面讀取後清掉 */
    var talkRequest = false
    /** 打字動畫每格秒數，0 表示沒在打字（在思考） */
    var typingInterval = 0f
    /** 停下來思考了幾秒 */
    var thinkTime = 0f; private set
    /** 躲在哪一邊：-1 左、1 右 */
    var hideSide = 1; private set

    private var stateLen = 1f
    private var idleTotal = 0f
    private var homeX = 0f
    private var homeY = 0f

    private fun go(s: PetState, len: Float = 1f) {
        state = s; stateTime = 0f; stateLen = len
        if (s != PetState.HAPPY) hop = 0f
    }

    private fun rand(a: Float, b: Float) = a + rnd.nextFloat() * (b - a)
    private fun idleLen(p: Params) = rand(1.5f, 5f) * (1.6f - p.activity)

    private fun startWalk(p: Params) {
        val dir = if (rnd.nextBoolean()) 1 else -1
        vx = dir * p.speed * rand(0.7f, 1.2f) * (if (p.tired) 0.4f else 1f)
        facing = dir
        go(PetState.WALK, rand(1.5f, 4.5f))
    }

    fun tick(dt: Float, screenW: Float, floor: Float, p: Params) {
        stateTime += dt
        val maxX = max(0f, screenW - w)
        val maxY = max(0f, floor - h)

        when (state) {
            PetState.IDLE -> {
                idleTotal += dt
                val sleepAfter = when { p.tired || p.night -> 5f; else -> p.sleepAfter }
                if ((p.sleepy || p.tired || p.night) && idleTotal > sleepAfter) {
                    val len = if (p.night) rand(120f, 300f) else p.sleepLen * rand(0.6f, 1.4f)
                    go(PetState.SLEEP, len)
                } else if (stateTime > stateLen) {
                    val walkChance = if (p.tired || p.night) 0.1f else 0.3f + 0.65f * p.activity
                    if (rnd.nextFloat() < walkChance) startWalk(p)
                    else go(PetState.IDLE, idleLen(p))
                }
                if (p.chatty && rnd.nextFloat() < dt * 0.02f * (0.5f + p.activity) * p.chatRate) talkRequest = true
            }
            PetState.WALK -> {
                idleTotal = 0f
                x += vx * dt
                if (x <= 0f) { x = 0f; vx = abs(vx) }
                if (x >= maxX) { x = maxX; vx = -abs(vx) }
                facing = if (vx >= 0) 1 else -1
                if (stateTime > stateLen) { vx = 0f; go(PetState.IDLE, idleLen(p)) }
            }
            PetState.SLEEP -> if (stateTime > stateLen) { idleTotal = 0f; go(PetState.IDLE, idleLen(p)) }
            PetState.HAPPY -> {
                hop = if (stateTime < 0.5f) (sin(PI * stateTime / 0.5f) * h * 0.35f).toFloat() else 0f
                if (stateTime > 1.2f) go(PetState.IDLE, idleLen(p))
            }
            PetState.DRAGGED, PetState.STANDBY -> Unit
            PetState.TYPING -> {
                if (typingInterval > 0f) thinkTime = 0f else thinkTime += dt
            }
            PetState.HIDDEN -> {
                x = if (hideSide < 0) -w * 0.5f else screenW - w * 0.5f
                y = y.coerceIn(0f, maxY)
                if (p.edgeOut > 0f && stateTime > p.edgeOut) comeOut(screenW)
            }
            PetState.FALLING -> {
                if (p.gravity) vy += p.g * dt
                else { val k = exp(-4f * dt); vx *= k; vy *= k }
                x += vx * dt
                y += vy * dt
                // 用力甩到牆上就躲起來
                if (p.edgeHide && (x < 0f || x > maxX) && abs(vx) > 1500f) {
                    hide(if (x < 0f) -1 else 1, screenW); return
                }
                if (x < 0f) { x = 0f; vx = -vx * 0.5f }
                if (x > maxX) { x = maxX; vx = -vx * 0.5f }
                if (y < 0f) { y = 0f; vy = -vy * 0.3f }
                if (p.gravity) {
                    vx *= exp(-0.8f * dt)
                    if (y >= maxY) { y = maxY; vx = 0f; vy = 0f; go(PetState.IDLE, idleLen(p)) }
                } else {
                    if (y > maxY) { y = maxY; vy = -vy * 0.3f }
                    if (hypot(vx, vy) < 40f) { vx = 0f; vy = 0f; go(PetState.IDLE, idleLen(p)) }
                }
            }
        }

        // 有重力時，停在半空中（例如剛關掉又打開重力、螢幕旋轉）就掉下去
        if (p.gravity && (state == PetState.IDLE || state == PetState.WALK || state == PetState.SLEEP) && y < maxY - 0.5f) {
            vx = 0f; vy = 0f; go(PetState.FALLING)
        }
        if (state != PetState.DRAGGED && state != PetState.TYPING && state != PetState.HIDDEN) {
            x = x.coerceIn(0f, maxX)
            y = y.coerceIn(0f, maxY)
        }
    }

    fun startDrag() { idleTotal = 0f; vx = 0f; vy = 0f; go(PetState.DRAGGED) }
    fun dragTo(nx: Float, ny: Float) { x = nx; y = ny }
    fun release(fvx: Float, fvy: Float) {
        vx = fvx.coerceIn(-4000f, 4000f); vy = fvy.coerceIn(-4000f, 4000f)
        if (abs(vx) > 30f) facing = if (vx > 0) 1 else -1
        go(PetState.FALLING)
    }

    /** 鍵盤出現：記住原本位置，跳到指定的角落 */
    fun startTyping(tx: Float, ty: Float) {
        if (state != PetState.TYPING) { homeX = x; homeY = y; thinkTime = 0f }
        x = tx; y = ty; vx = 0f; vy = 0f
        go(PetState.TYPING)
    }
    fun moveTypingSpot(tx: Float, ty: Float) { x = tx; y = ty }
    fun stopTyping() {
        if (state != PetState.TYPING) return
        x = homeX; y = homeY; typingInterval = 0f
        go(PetState.FALLING)
    }

    /** 待機：停在原地不動 */
    fun standby() { vx = 0f; vy = 0f; hop = 0f; go(PetState.STANDBY) }
    fun wake() { if (state == PetState.STANDBY) { idleTotal = 0f; go(PetState.HAPPY) } }

    /** 躲到邊緣，只露出一半 */
    fun hide(side: Int, screenW: Float) {
        hideSide = side; facing = -side; vx = 0f; vy = 0f
        x = if (side < 0) -w * 0.5f else screenW - w * 0.5f
        go(PetState.HIDDEN)
    }
    fun comeOut(screenW: Float) {
        if (state != PetState.HIDDEN) return
        x = if (hideSide < 0) 0f else screenW - w
        idleTotal = 0f
        go(PetState.HAPPY)
    }

    /** 從螢幕邊緣外面走回來（全螢幕結束時） */
    fun enterFrom(side: Int, screenW: Float, p: Params) {
        x = if (side < 0) -w else screenW
        vx = -side * p.speed; facing = -side
        go(PetState.WALK, 2.5f)
    }

    /** 被點一下：醒來、開心跳一下 */
    fun poke() {
        if (state == PetState.TYPING || state == PetState.STANDBY || state == PetState.HIDDEN) return
        idleTotal = 0f; vx = 0f; go(PetState.HAPPY)
    }

    /** 思考泡泡顯示幾顆（0–3，一顆一顆冒出來） */
    fun thoughtDots(): Int = if (state == PetState.TYPING && typingInterval <= 0f) 1 + (thinkTime / 0.5f).toInt() % 3 else 0

    fun pose(): Pose = when (state) {
        PetState.IDLE -> if ((stateTime / 0.6f).toInt() % 2 == 0) Pose.IDLE_B else Pose.IDLE_A
        PetState.WALK -> if ((stateTime / 0.15f).toInt() % 2 == 0) Pose.WALK_A else Pose.WALK_B
        PetState.SLEEP, PetState.STANDBY -> Pose.SLEEP
        PetState.HAPPY -> Pose.HAPPY
        PetState.DRAGGED -> if ((stateTime / 0.12f).toInt() % 2 == 0) Pose.HAPPY else Pose.IDLE_A
        PetState.FALLING -> Pose.IDLE_A
        PetState.HIDDEN -> if (stateTime % 3f < 0.15f) Pose.IDLE_A else Pose.IDLE_B   // 偶爾眨眼
        PetState.TYPING -> when {
            typingInterval > 0f -> if ((stateTime / typingInterval).toInt() % 2 == 1) Pose.TYPE_B else Pose.TYPE_A
            else -> Pose.THINK
        }
    }
}
