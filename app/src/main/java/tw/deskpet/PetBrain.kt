package tw.deskpet

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

enum class PetState { IDLE, WALK, SLEEP, HAPPY, DRAGGED, FALLING, TYPING, STANDBY, CLIMB, HANG, DIZZY, LAND, HOLD, LEAP, ALERT }

/** 一隻寵物的行為與物理，不碰任何 Android API，方便單元測試 */
class PetBrain(private val rnd: Random = Random.Default) {
    companion object {
        /** 撐傘時往下飄的速度（dp/s） */
        const val CHUTE_VY = 230f
        const val LEAP_ALERT = 0
        const val LEAP_PERCH = 1
        const val LEAP_STANDBY = 2
        private const val SWAY_W = 2.6f
    }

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
        val climb: Boolean = false, // 走到牆邊有機會爬上去
        val climbChance: Float = 0.45f,
        val struggle: Boolean = true, // 抓起來掙扎、撞牆頭暈
        val unit: Float = 1f,       // 1dp 是幾 px，用來換算速度門檻
        val topY: Float = 0f,       // 爬牆最高到哪裡
        val chute: Boolean = false, // 往下掉時開降落傘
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

    /** 抓著時身體的擺盪角度、甩出去時的旋轉角度（度） */
    var tilt = 0f; private set
    /** 在哪一面牆上：-1 左、1 右 */
    var wallSide = 1; private set
    /** 掛在牆上做什麼：0 看你、1 揮鉗子、2 打瞌睡 */
    var hangMode = 0; private set

    /** 降落傘打開了 */
    var chute = false; private set
    /** 鍵盤收起的降落要說的話：1 開傘、2 安全降落，由外面讀取後清掉 */
    var chuteSay = 0
    private var chuteTime = 0f
    private var chuteTalk = false     // 這次降落是鍵盤收起來的（會說話）
    private var glide = false         // 沒有重力：撐著傘飄回原位

    /** 被抓著用力左右甩 */
    var shaking = false; private set
    /** 被抓著繞圈：軌跡的方向（度），沒在繞圈是 NaN */
    var swirl = Float.NaN; private set
    /** 坐在鞦韆上休息 */
    var onSwing = false; private set
    private var lastDragY = Float.NaN
    private var lastSignX = 0
    private var reversals = FloatArray(4) { -9f }
    private var spinAcc = 0f
    private var lastAngle = Float.NaN
    private var slowTime = 0f
    private var dizzyAfter = false

    /** 跳躍：中心點從 (leapX0, leapY0) 畫拋物線跳到 (leapX1, leapY1)，到了以後做 leapThen */
    private var leapX0 = 0f; private var leapY0 = 0f
    private var leapX1 = 0f; private var leapY1 = 0f
    private var leapLen = 0.7f
    private var leapThen = LEAP_ALERT
    /** 跳到哪了（0–1），沒在跳是 1 */
    val leapProgress get() = if (state == PetState.LEAP) (stateTime / leapLen).coerceIn(0f, 1f) else 1f
    /** 這次跳躍是不是要上鞦韆 */
    val leapingToSwing get() = state == PetState.LEAP && leapThen == LEAP_PERCH

    /** 舉著手電筒：停在原地照著，不走也不掉 */
    var torchHold = false; private set

    private var stateLen = 1f
    private var climbDir = -1f       // -1 往上爬、1 往下爬
    private var climbTarget = 0f
    private var lastDragX = Float.NaN
    private var spinning = false
    private var hardHit = false
    private var lastMaxY = 0f
    private var idleTotal = 0f
    private var homeX = 0f
    private var homeY = 0f

    private fun go(s: PetState, len: Float = 1f) {
        state = s; stateTime = 0f; stateLen = len
        if (s != PetState.HAPPY) hop = 0f
        if (s != PetState.DRAGGED && s != PetState.FALLING) { tilt = 0f; spinning = false }
        if (s != PetState.FALLING) { chute = false; glide = false }
        if (s != PetState.DRAGGED) { shaking = false; swirl = Float.NaN }
        if (s != PetState.STANDBY) onSwing = false
        if (s == PetState.DRAGGED) {
            lastDragX = Float.NaN; lastDragY = Float.NaN; tilt = 0f
            lastSignX = 0; reversals.fill(-9f); spinAcc = 0f; lastAngle = Float.NaN; slowTime = 0f; dizzyAfter = false
        }
    }

    private fun onWall() = state == PetState.CLIMB || state == PetState.HANG

    /** 走到牆邊：看情況爬上去 */
    private fun tryClimb(side: Int, p: Params, maxY: Float): Boolean {
        if (!p.climb || p.tired || p.night || y < maxY - 1f) return false
        val top = p.topY
        val highest = y - h * 1.5f
        if (highest <= top || rnd.nextFloat() >= p.climbChance) return false
        wallSide = side; facing = side; vx = 0f; vy = 0f
        climbDir = -1f
        climbTarget = rand(top, highest)
        go(PetState.CLIMB)
        return true
    }

    private fun startHang() {
        val r = rnd.nextFloat()
        hangMode = when { r < 0.5f -> 0; r < 0.8f -> 1; else -> 2 }
        go(PetState.HANG, if (hangMode == 2) rand(8f, 15f) else rand(3f, 8f))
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
        lastMaxY = maxY
        struggling = p.struggle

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
                if (x <= 0f) { x = 0f; if (!tryClimb(-1, p, maxY)) vx = abs(vx) }
                if (x >= maxX) { x = maxX; if (!tryClimb(1, p, maxY)) vx = -abs(vx) }
                if (state == PetState.WALK) {
                    facing = if (vx >= 0) 1 else -1
                    if (stateTime > stateLen) { vx = 0f; go(PetState.IDLE, idleLen(p)) }
                }
            }
            PetState.SLEEP -> if (stateTime > stateLen) { idleTotal = 0f; go(PetState.IDLE, idleLen(p)) }
            PetState.HAPPY -> {
                hop = if (stateTime < 0.5f) (sin(PI * stateTime / 0.5f) * h * 0.35f).toFloat() else 0f
                if (stateTime > 1.2f) go(PetState.IDLE, idleLen(p))
            }
            PetState.STANDBY -> Unit
            PetState.DRAGGED -> if (dt > 0f) {
                val v = if (lastDragX.isNaN()) 0f else (x - lastDragX) / dt
                val vy2 = if (lastDragY.isNaN()) 0f else (y - lastDragY) / dt
                lastDragX = x; lastDragY = y
                trackShake(v, p)
                trackCircle(v, vy2, dt, p)
                if (!swirl.isNaN()) {
                    // 繞圈：身體跟著手指轉
                } else if (p.struggle) {
                    // 拖著跑時身體跟著慣性往反方向擺；用力甩時擺得更大
                    val lim = if (shaking) 40f else 28f
                    val target = (v / p.unit * 0.03f).coerceIn(-lim, lim) + sin(stateTime * 5f) * 4f
                    tilt += (target - tilt) * (dt * (if (shaking) 14f else 8f)).coerceAtMost(1f)
                } else tilt = 0f
                if (shaking || !swirl.isNaN()) dizzyAfter = true
            }
            PetState.CLIMB -> {
                x = if (wallSide < 0) 0f else maxX
                y += climbDir * p.speed * 0.45f * dt
                if (climbDir < 0 && y <= climbTarget) { y = climbTarget; startHang() }
                else if (climbDir > 0 && y >= maxY) { y = maxY; facing = -wallSide; go(PetState.IDLE, idleLen(p)) }
            }
            PetState.HANG -> {
                x = if (wallSide < 0) 0f else maxX
                if (stateTime > stateLen) leaveWall(p.gravity)
            }
            PetState.DIZZY -> if (stateTime > 1.5f) go(PetState.IDLE, idleLen(p))
            PetState.LAND -> if (stateTime > 0.8f) go(PetState.IDLE, idleLen(p))
            PetState.HOLD -> { idleTotal = 0f; vx = 0f; vy = 0f }
            PetState.ALERT -> { idleTotal = 0f; vx = 0f; vy = 0f }
            PetState.LEAP -> {
                idleTotal = 0f
                val t = leapProgress
                val arc = (sin(PI * t) * (h * 0.8f + max(0f, leapY0 - leapY1) * 0.45f + max(0f, leapY1 - leapY0) * 0.1f)).toFloat()   // 往上跳也會越過落點再落下
                x = leapX0 + (leapX1 - leapX0) * t - w / 2
                y = leapY0 + (leapY1 - leapY0) * t - arc - h / 2
                if (leapX1 != leapX0) facing = if (leapX1 > leapX0) 1 else -1
                if (t >= 1f) {
                    x = leapX1 - w / 2; y = leapY1 - h / 2
                    when (leapThen) {
                        LEAP_PERCH -> perch(x, y)
                        LEAP_STANDBY -> standby()
                        else -> go(PetState.ALERT)
                    }
                }
            }
            PetState.TYPING -> {
                if (typingInterval > 0f) thinkTime = 0f else thinkTime += dt
            }
            PetState.FALLING -> if (glide) glideHome(dt, p) else {
                // 沒有在轉圈、離地面還有一段距離，開始往下掉就開傘
                if (p.gravity && p.chute && !chute && !spinning && !dizzyAfter && vy > 0f && stateTime > 0.15f && maxY - y > h * 0.8f) openChute()
                if (chute) {
                    chuteTime += dt
                    vy += (CHUTE_VY * p.unit - vy) * (dt * 5f).coerceAtMost(1f)
                    vx *= exp(-3f * dt)
                    x += sway(p) * dt
                } else if (p.gravity) vy += p.g * dt
                else { val k = exp(-4f * dt); vx *= k; vy *= k }
                x += vx * dt
                y += vy * dt
                // 撞牆太用力會頭暈
                val wallHit = abs(vx) > 900f * p.unit
                if (x < 0f) { x = 0f; if (wallHit) hardHit = true; vx = -vx * 0.5f }
                if (x > maxX) { x = maxX; if (wallHit) hardHit = true; vx = -vx * 0.5f }
                if (y < 0f) { y = 0f; vy = -vy * 0.3f }
                if (spinning) tilt += (if (vx >= 0) 1 else -1) * 540f * dt
                else if (chute) tilt += (sin(chuteTime * SWAY_W) * 12f - tilt) * (dt * 6f).coerceAtMost(1f)
                else tilt *= exp(-6f * dt)
                if (p.gravity) {
                    vx *= exp(-0.8f * dt)
                    if (y >= maxY) {
                        if (vy > 1500f * p.unit) hardHit = true
                        y = maxY; vx = 0f; vy = 0f; land(p)
                    }
                } else {
                    if (y > maxY) { y = maxY; vy = -vy * 0.3f }
                    if (hypot(vx, vy) < 40f) { vx = 0f; vy = 0f; land(p) }
                }
            }
        }

        // 拿著手電筒：落地後就站好照著
        if (torchHold && (state == PetState.IDLE || state == PetState.WALK || state == PetState.SLEEP)) { vx = 0f; go(PetState.HOLD) }
        // 有重力時，停在半空中（例如剛關掉又打開重力、螢幕旋轉）就掉下去
        if (p.gravity && (state == PetState.IDLE || state == PetState.WALK || state == PetState.SLEEP || state == PetState.DIZZY || state == PetState.LAND) && y < maxY - 0.5f) {
            vx = 0f; vy = 0f; go(PetState.FALLING)
        }
        if (state != PetState.DRAGGED && state != PetState.TYPING) {
            x = x.coerceIn(0f, maxX)
            y = y.coerceIn(0f, maxY)
        }
    }

    private fun land(p: Params) {
        if (chute) {
            hardHit = false
            if (chuteTalk) chuteSay = 2
            chuteTalk = false
            go(PetState.LAND, 0.8f)
            return
        }
        val dizzy = (hardHit || dizzyAfter) && p.struggle
        hardHit = false; dizzyAfter = false
        go(if (dizzy) PetState.DIZZY else PetState.IDLE, idleLen(p))
    }

    /** 用力左右甩：0.8 秒內換方向兩次以上 */
    private fun trackShake(v: Float, p: Params) {
        if (abs(v) > 700f * p.unit) {
            val sgn = if (v > 0) 1 else -1
            if (lastSignX != 0 && sgn != lastSignX) {
                for (i in reversals.size - 1 downTo 1) reversals[i] = reversals[i - 1]
                reversals[0] = stateTime
            }
            lastSignX = sgn
        }
        shaking = reversals[1] > stateTime - 0.8f
    }

    /** 抓著繞圈：移動方向累積轉了 3/4 圈以上就算 */
    private fun trackCircle(vx2: Float, vy2: Float, dt: Float, p: Params) {
        val speed = hypot(vx2, vy2)
        if (speed > 250f * p.unit) {
            slowTime = 0f
            val a = Math.toDegrees(kotlin.math.atan2(vy2.toDouble(), vx2.toDouble())).toFloat()
            if (!lastAngle.isNaN()) {
                var d = a - lastAngle
                while (d > 180f) d -= 360f
                while (d < -180f) d += 360f
                if (abs(d) < 60f) {
                    // 轉向反了就重新算
                    if (spinAcc != 0f && kotlin.math.sign(d) != kotlin.math.sign(spinAcc) && abs(d) > 2f) spinAcc = 0f
                    spinAcc += d
                    if (!swirl.isNaN()) tilt += d
                }
            }
            lastAngle = a
            if (abs(spinAcc) > 270f) swirl = a
        } else {
            slowTime += dt
            if (slowTime > 0.3f) { spinAcc = 0f; lastAngle = Float.NaN; if (!swirl.isNaN()) { swirl = Float.NaN; tilt %= 360f } }
        }
    }

    private fun openChute() { chute = true; chuteTime = 0f; hardHit = false; vy = vy.coerceAtMost(300f) }

    /** 撐著傘左右飄（px/s） */
    private fun sway(p: Params) = sin(chuteTime * SWAY_W) * 45f * p.unit

    /** 沒有重力：撐著傘飄回打字前的位置 */
    private fun glideHome(dt: Float, p: Params) {
        chuteTime += dt
        val dx = homeX - x; val dy = homeY - y
        val d = hypot(dx, dy)
        val step = CHUTE_VY * p.unit * dt
        if (d <= step) { x = homeX; y = homeY; vx = 0f; vy = 0f; land(p); return }
        x += dx / d * step + sway(p) * dt
        y += dy / d * step
        tilt += (sin(chuteTime * SWAY_W) * 12f - tilt) * (dt * 6f).coerceAtMost(1f)
    }

    fun startDrag() { idleTotal = 0f; vx = 0f; vy = 0f; hardHit = false; go(PetState.DRAGGED) }
    fun dragTo(nx: Float, ny: Float) { x = nx; y = ny }
    fun release(fvx: Float, fvy: Float, unit: Float = 1f) {
        val keep = tilt % 360f
        vx = fvx.coerceIn(-4000f, 4000f); vy = fvy.coerceIn(-4000f, 4000f)
        if (abs(vx) > 30f) facing = if (vx > 0) 1 else -1
        go(PetState.FALLING)
        tilt = keep
        spinning = hypot(vx, vy) > 1600f * unit     // 用力甩：邊飛邊轉圈
        // 拿著手電筒時拖到哪就停在哪照（甩出去的話落地後再站好）
        if (torchHold && !spinning) { vx = 0f; vy = 0f; dizzyAfter = false; go(PetState.HOLD) }
    }

    /** 打開手電筒：停在現在的位置舉著 */
    fun hold() {
        torchHold = true
        if (state == PetState.DRAGGED || state == PetState.TYPING || state == PetState.STANDBY || state == PetState.LEAP || state == PetState.ALERT) return
        if (onWall()) { y = lastMaxY; facing = -wallSide }
        vx = 0f; vy = 0f; hop = 0f; go(PetState.HOLD)
    }

    /** 關掉手電筒：恢復自由（有重力就掉下去，會開降落傘） */
    fun unhold() {
        torchHold = false
        if (state == PetState.HOLD) { vx = 0f; vy = 0f; go(PetState.FALLING) }
    }

    /** 從牆上下來：有重力就鬆手掉下來，沒有就慢慢爬下來 */
    fun leaveWall(gravity: Boolean = true) {
        if (!onWall()) return
        if (gravity) {
            vx = -wallSide * 120f; vy = 0f; facing = -wallSide
            go(PetState.FALLING)
        } else { climbDir = 1f; go(PetState.CLIMB) }
    }

    /** 鍵盤出現：記住原本位置，跳到指定的角落 */
    fun startTyping(tx: Float, ty: Float) {
        if (state != PetState.TYPING) { homeX = x; homeY = y; thinkTime = 0f }
        x = tx; y = ty; vx = 0f; vy = 0f
        go(PetState.TYPING)
    }
    fun moveTypingSpot(tx: Float, ty: Float) { x = tx; y = ty }
    /** 鍵盤收起來：開降落傘從原地飄下來（沒重力就飄回原位）；不開傘就直接回原位 */
    fun stopTyping(gravity: Boolean = true, withChute: Boolean = false) {
        if (state != PetState.TYPING) return
        typingInterval = 0f; vx = 0f; vy = 0f
        if (!withChute) { x = homeX; y = homeY; go(PetState.FALLING); return }
        go(PetState.FALLING)
        openChute(); chuteTalk = true; chuteSay = 1
        glide = !gravity
    }

    /** 待機：停在原地不動 */
    fun standby() {
        if (onWall()) { y = lastMaxY; facing = -wallSide }   // 先從牆上下來
        vx = 0f; vy = 0f; hop = 0f; go(PetState.STANDBY)
    }
    fun wake() { if (state == PetState.STANDBY) { idleTotal = 0f; go(PetState.HAPPY) } }

    /** 放到鞦韆上：坐著休息（待機），由外面帶著它擺 */
    fun perch(px: Float, py: Float) {
        x = px; y = py; vx = 0f; vy = 0f; hop = 0f
        go(PetState.STANDBY)
        onSwing = true
    }
    /** 鞦韆擺動時更新位置 */
    fun swingTo(px: Float, py: Float) { if (onSwing) { x = px; y = py } }

    /**
     * 跳到某個點（寵物中心），到了以後：LEAP_ALERT 站著提醒、LEAP_PERCH 坐上鞦韆、LEAP_STANDBY 原地待機。
     * 跳的途中寵物變大變小也沒關係，位置都用中心算。
     */
    fun leapTo(cx: Float, cy: Float, then: Int, len: Float = 0.7f) {
        if (onWall()) { y = lastMaxY; facing = -wallSide }
        leapX0 = x + w / 2; leapY0 = y + h / 2
        leapX1 = cx; leapY1 = cy; leapThen = then; leapLen = len
        vx = 0f; vy = 0f; hop = 0f
        go(PetState.LEAP)
    }
    /** 目標在動（鞦韆在擺）：更新落點 */
    fun retarget(cx: Float, cy: Float) { if (state == PetState.LEAP) { leapX1 = cx; leapY1 = cy } }
    /** 提醒結束：從放大的位置掉下來（有降落傘） */
    fun dismissAlert() { if (state == PetState.ALERT || state == PetState.LEAP) { vx = 0f; vy = 0f; go(PetState.FALLING) } }

    /** 從螢幕邊緣外面走回來（全螢幕結束時） */
    fun enterFrom(side: Int, screenW: Float, p: Params) {
        x = if (side < 0) -w else screenW
        vx = -side * p.speed; facing = -side
        go(PetState.WALK, 2.5f)
    }

    /** 被點一下：醒來、開心跳一下 */
    fun poke() {
        if (state == PetState.TYPING || state == PetState.STANDBY || state == PetState.DIZZY || state == PetState.HOLD ||
            state == PetState.LEAP || state == PetState.ALERT) return
        if (onWall()) { hangMode = 1; go(PetState.HANG, 2f); return }   // 在牆上：揮揮鉗子
        idleTotal = 0f; vx = 0f; go(PetState.HAPPY)
    }

    /** 思考泡泡顯示幾顆（0–3，一顆一顆冒出來） */
    fun thoughtDots(): Int = if (state == PetState.TYPING && typingInterval <= 0f) 1 + (thinkTime / 0.5f).toInt() % 3 else 0

    /** 抓起來會掙扎（由外面依設定指定） */
    var struggling = true

    fun pose(): Pose = when (state) {
        PetState.IDLE -> if ((stateTime / 0.6f).toInt() % 2 == 0) Pose.IDLE_B else Pose.IDLE_A
        PetState.WALK -> if ((stateTime / 0.15f).toInt() % 2 == 0) Pose.WALK_A else Pose.WALK_B
        PetState.SLEEP, PetState.STANDBY -> Pose.SLEEP
        PetState.HAPPY -> Pose.HAPPY
        PetState.DRAGGED -> when {
            struggling -> if ((stateTime / (if (shaking) 0.06f else 0.12f)).toInt() % 2 == 0) Pose.DANGLE_A else Pose.DANGLE_B
            (stateTime / 0.12f).toInt() % 2 == 0 -> Pose.HAPPY
            else -> Pose.IDLE_A
        }
        PetState.LAND -> Pose.PARA_LAND
        // 剛打開時開心地舉高，之後慢慢眨眼站著照
        PetState.LEAP -> Pose.HAPPY
        // 提醒：揉揉眼睛、打哈欠（閉眼和睜眼交替）
        PetState.ALERT -> when { stateTime % 2.4f < 0.9f -> Pose.SLEEP; stateTime % 2.4f < 1.05f -> Pose.IDLE_B; else -> Pose.IDLE_A }
        PetState.HOLD -> if (stateTime < 1.4f) Pose.HAPPY else if (stateTime % 3f < 0.15f) Pose.IDLE_B else Pose.IDLE_A
        PetState.FALLING -> if (chute) Pose.PARA else if (struggling) { if ((stateTime / 0.1f).toInt() % 2 == 0) Pose.DANGLE_A else Pose.DANGLE_B } else Pose.IDLE_A
        PetState.DIZZY -> Pose.DIZZY
        PetState.CLIMB -> if ((stateTime / 0.18f).toInt() % 2 == 0) Pose.CLIMB_A else Pose.CLIMB_B
        PetState.HANG -> when (hangMode) {
            1 -> if ((stateTime / 0.3f).toInt() % 2 == 0) Pose.CLIMB_WAVE else Pose.CLIMB_LOOK
            2 -> Pose.CLIMB_SLEEP
            else -> if (stateTime % 2.5f < 0.15f) Pose.CLIMB_A else Pose.CLIMB_LOOK   // 偶爾眨眼
        }
        PetState.TYPING -> when {
            typingInterval > 0f -> if ((stateTime / typingInterval).toInt() % 2 == 1) Pose.TYPE_B else Pose.TYPE_A
            else -> Pose.THINK
        }
    }
}
