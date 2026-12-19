package tw.deskpet

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

enum class PetState { IDLE, WALK, SLEEP, HAPPY, DRAGGED, FALLING }

/** 一隻寵物的行為與物理，不碰任何 Android API，方便單元測試 */
class PetBrain(private val rnd: Random = Random.Default) {
    data class Params(
        val speed: Float,        // 走路速度 px/s
        val activity: Float,     // 活潑度 0..1
        val gravity: Boolean,    // 放手後會掉到底部
        val sleepy: Boolean,     // 閒太久會睡覺
        val chatty: Boolean,     // 偶爾自言自語
        val g: Float = 3000f,    // 重力加速度 px/s²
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

    private var stateLen = 1f
    private var idleTotal = 0f

    private fun go(s: PetState, len: Float = 1f) {
        state = s; stateTime = 0f; stateLen = len
        if (s != PetState.HAPPY) hop = 0f
    }

    private fun rand(a: Float, b: Float) = a + rnd.nextFloat() * (b - a)
    private fun idleLen(p: Params) = rand(1.5f, 5f) * (1.6f - p.activity)

    private fun startWalk(p: Params) {
        val dir = if (rnd.nextBoolean()) 1 else -1
        vx = dir * p.speed * rand(0.7f, 1.2f)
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
                if (p.sleepy && idleTotal > 30f - 20f * p.activity) {
                    go(PetState.SLEEP, rand(15f, 40f))
                } else if (stateTime > stateLen) {
                    if (rnd.nextFloat() < 0.3f + 0.65f * p.activity) startWalk(p)
                    else go(PetState.IDLE, idleLen(p))
                }
                if (p.chatty && rnd.nextFloat() < dt * 0.02f * (0.5f + p.activity)) talkRequest = true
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
            PetState.DRAGGED -> Unit
            PetState.FALLING -> {
                if (p.gravity) vy += p.g * dt
                else { val k = exp(-4f * dt); vx *= k; vy *= k }
                x += vx * dt
                y += vy * dt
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
        if (state != PetState.DRAGGED) {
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
    /** 被點一下：醒來、開心跳一下 */
    fun poke() { idleTotal = 0f; vx = 0f; go(PetState.HAPPY) }

    fun pose(): Pose = when (state) {
        PetState.IDLE -> if ((stateTime / 0.6f).toInt() % 2 == 0) Pose.IDLE_B else Pose.IDLE_A
        PetState.WALK -> if ((stateTime / 0.15f).toInt() % 2 == 0) Pose.WALK_A else Pose.WALK_B
        PetState.SLEEP -> Pose.SLEEP
        PetState.HAPPY -> Pose.HAPPY
        PetState.DRAGGED -> if ((stateTime / 0.12f).toInt() % 2 == 0) Pose.HAPPY else Pose.IDLE_A
        PetState.FALLING -> Pose.IDLE_A
    }
}
