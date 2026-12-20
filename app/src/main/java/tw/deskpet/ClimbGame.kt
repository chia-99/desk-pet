package tw.deskpet

import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * 小遊戲「往上爬！」的規則（不依賴 Android，方便測試）。
 * 世界座標：寬 100 單位，y 往上是正的。寵物落到台階上會自動彈起來，玩家只控制左右；
 * 畫面會自己慢慢往上捲，越爬越快，掉出畫面底下或沒血就結束。
 */
class ClimbGame(val viewH: Float = 180f, seed: Long = System.nanoTime()) {
    enum class Kind { NORMAL, SPRING, CRUMBLE, SPIKE, MOVING }
    enum class Event { BOUNCE, SPRING, HURT, CRUMBLE, OVER, FLOOR10 }

    class Step(val floor: Int, var x: Float, val y: Float, val w: Float, val kind: Kind, val phase: Float = 0f) {
        var broken = false
        var breakT = 0f
        val baseX = x
    }

    companion object {
        const val WIDTH = 100f
        const val GAP = 15f            // 台階之間的高度
        const val G = 150f
        const val BOUNCE = 82f         // 一般彈跳可以跳到大約 22 單位高
        const val SPRING_MUL = 1.45f
        const val RUN = 62f            // 左右移動速度
        const val PET_W = 10f
        const val PET_H = 8f
        const val MAX_HP = 3
        const val HURT_SAFE = 1.0f
    }

    private val rnd = Random(seed)
    val steps = ArrayList<Step>()
    var x = WIDTH / 2; private set
    var y = 0f; private set
    var vy = BOUNCE; private set
    var facing = 1; private set
    var camY = -10f; private set
    var hp = MAX_HP; private set
    var floor = 0; private set
    var time = 0f; private set
    var over = false; private set
    var hurtT = 99f; private set
    /** 上一次落地後過了幾秒（畫「彈」的樣子用） */
    var sinceLand = 0f; private set
    private var nextFloor = 1
    val events = ArrayList<Event>()

    init {
        steps += Step(0, 0f, 0f, WIDTH, Kind.NORMAL)
        while (nextFloor * GAP < camY + viewH + GAP * 2) addStep()
    }

    /** 往上捲的速度：一開始很慢，之後越來越快 */
    fun scrollSpeed(): Float = (5f + time * 0.22f + floor * 0.12f).coerceAtMost(26f)

    private fun addStep() {
        val n = nextFloor++
        val diff = (n / 60f).coerceAtMost(1f)
        val w = (30f - diff * 10f) * (0.85f + rnd.nextFloat() * 0.3f)
        val r = rnd.nextFloat()
        val kind = when {
            n < 4 -> Kind.NORMAL
            r < 0.10f + diff * 0.06f -> Kind.SPIKE
            r < 0.20f + diff * 0.14f -> Kind.CRUMBLE
            r < 0.28f + diff * 0.22f -> Kind.MOVING
            r < 0.36f + diff * 0.24f -> Kind.SPRING
            else -> Kind.NORMAL
        }
        // 尖刺台階旁邊一定還有一個安全的，不會被逼著踩
        val prev = steps.last()
        val maxShift = 42f
        val cx = (prev.baseX + prev.w / 2 + (rnd.nextFloat() * 2 - 1) * maxShift).coerceIn(w / 2, WIDTH - w / 2)
        steps += Step(n, cx - w / 2, n * GAP, w, kind, rnd.nextFloat() * 6.28f)
        if (kind == Kind.SPIKE) {
            val sx = if (cx < WIDTH / 2) (cx + w / 2 + 8f).coerceAtMost(WIDTH - 22f) else (cx - w / 2 - 30f).coerceAtLeast(0f)
            steps += Step(n, sx, n * GAP + 2f, 22f, Kind.NORMAL)
        }
    }

    /**
     * 前進一步
     * @param dir -1 往左、0 不動、1 往右
     */
    fun tick(dt: Float, dir: Int) {
        if (over) return
        val d = dt.coerceIn(0f, 0.05f)
        time += d; hurtT += d; sinceLand += d
        if (dir != 0) facing = dir
        x = (x + dir * RUN * d).coerceIn(PET_W / 2, WIDTH - PET_W / 2)

        steps.forEach { s ->
            if (s.kind == Kind.MOVING) s.x = (s.baseX + sin(time * 1.6f + s.phase) * 18f).coerceIn(0f, WIDTH - s.w)
            if (s.broken) s.breakT += d
        }

        val oldY = y
        vy -= G * d
        y += vy * d
        if (vy < 0) {
            val hit = steps.firstOrNull { s ->
                !s.broken && oldY >= s.y && y <= s.y && x + PET_W * 0.4f > s.x && x - PET_W * 0.4f < s.x + s.w
            }
            if (hit != null) land(hit)
        }

        // 畫面往上捲；寵物爬太高時鏡頭跟上去
        camY += scrollSpeed() * d
        if (y > camY + viewH * 0.6f) camY = y - viewH * 0.6f
        while (nextFloor * GAP < camY + viewH + GAP * 2) addStep()
        steps.removeAll { it.y < camY - GAP * 2 }

        if (y < camY - PET_H) { over = true; hp = 0; events += Event.OVER }
    }

    private fun land(s: Step) {
        y = s.y
        sinceLand = 0f
        when (s.kind) {
            Kind.SPRING -> { vy = BOUNCE * SPRING_MUL; events += Event.SPRING }
            Kind.CRUMBLE -> { vy = BOUNCE; s.broken = true; events += Event.CRUMBLE }
            Kind.SPIKE -> {
                vy = BOUNCE
                if (hurtT >= HURT_SAFE) {
                    hurtT = 0f; hp--; events += Event.HURT
                    if (hp <= 0) { over = true; events += Event.OVER; return }
                } else events += Event.BOUNCE
            }
            else -> { vy = BOUNCE; events += Event.BOUNCE }
        }
        if (s.floor > floor) {
            if (s.floor / 10 > floor / 10) events += Event.FLOOR10
            floor = s.floor
        }
    }

    /** 受傷後閃爍中 */
    fun blinking() = hurtT < HURT_SAFE && ((hurtT * 10).toInt() % 2 == 0)

    /** 有沒有站在台階附近（測試用） */
    fun nearest(): Step? = steps.minByOrNull { abs(it.y - y) }
}

/** 分數換親密度：每 10 層 +1，最多 +5；一天最多 +15 */
object GameReward {
    const val DAILY_CAP = 15
    fun points(floor: Int) = (floor / 10).coerceIn(0, 5)
    fun grant(floor: Int, givenToday: Int) = points(floor).coerceAtMost((DAILY_CAP - givenToday).coerceAtLeast(0))

    /** 新分數放進前 5 名，回傳 (新排行, 名次 0–4 或 -1) */
    fun insert(top: List<Int>, score: Int): Pair<List<Int>, Int> {
        if (score <= 0) return top to -1
        val list = (top + score).sortedDescending().take(5)
        return list to list.indexOf(score)
    }
}
