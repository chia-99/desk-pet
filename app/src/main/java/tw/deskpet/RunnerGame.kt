package tw.deskpet

import kotlin.random.Random

/**
 * 小遊戲「快跑！三線道」的規則（不依賴 Android，方便測試）。
 * 三條直的跑道，寵物在最下面；障礙、金幣從上面往下來，越來越快。
 * 只能用 ◀ ▶ 換道，撞到障礙就結束（有護盾可以擋一次）。
 * 座標：y = 0 是寵物的位置，往上是正的，單位是「一格跑道寬」。
 */
class RunnerGame(seed: Long = System.nanoTime()) {
    enum class Kind(val len: Float, val blocks: Boolean) {
        BARRIER(0.7f, true), BOX(1f, true), TRAIN(3.2f, true),
        COIN(0.6f, false), MAGNET(0.8f, false), SHIELD(0.8f, false),
    }
    enum class Event { COIN, POWER, HIT, SHIELD_BREAK, OVER, LANE }

    class Thing(val lane: Int, var y: Float, val kind: Kind) {
        var taken = false
    }

    companion object {
        const val LANES = 3
        const val VIEW = 11f          // 畫面看得到多遠
        const val PLAYER_LEN = 0.8f
        const val MAGNET_SEC = 8f
        const val LANE_SEC = 0.12f    // 換道動畫秒數
    }

    private val rnd = Random(seed)
    val things = ArrayList<Thing>()
    var lane = 1; private set
    /** 換道時從哪一道出發（畫面滑過去用） */
    var fromLane = 1; private set
    var laneT = 1f; private set
    var time = 0f; private set
    var dist = 0f; private set
    var coins = 0; private set
    var shield = false; private set
    var magnetT = 0f; private set
    var over = false; private set
    var hitT = 99f; private set
    private var nextRow = 4f
    val events = ArrayList<Event>()

    /** 往下來的速度（格／秒） */
    fun speed(): Float = (5.5f + time * 0.09f).coerceAtMost(15f)

    /** 現在畫面上的 x（以跑道為單位，0–2，換道時在中間） */
    fun laneX(): Float = fromLane + (lane - fromLane) * (laneT / LANE_SEC).coerceIn(0f, 1f)

    /** 公尺：畫面上的分數 */
    fun meters(): Int = (dist * 2).toInt()

    fun move(d: Int) {
        if (over) return
        val n = (lane + d).coerceIn(0, LANES - 1)
        if (n == lane) return
        fromLane = Math.round(laneX()).coerceIn(0, LANES - 1)
        lane = n; laneT = 0f
        events += Event.LANE
    }

    fun tick(dt: Float) {
        if (over) return
        val d = dt.coerceIn(0f, 0.05f)
        time += d; laneT += d; hitT += d
        if (magnetT > 0) magnetT -= d
        val v = speed()
        dist += v * d
        // 火車畫成迎面開來的樣子，但跟其他東西一樣快，才不會追上前一排變成躲不掉
        for (t in things) t.y -= v * d
        nextRow -= v * d
        while (nextRow <= VIEW) spawnRow()

        // 碰撞：換道動畫過了一半才算到新的那一道
        val cur = if (laneT < LANE_SEC / 2) fromLane else lane
        for (t in things) {
            if (t.taken || t.y > PLAYER_LEN || t.y + t.kind.len < 0f) continue
            val sameLane = t.lane == cur
            val pulled = magnetT > 0 && t.kind == Kind.COIN && kotlin.math.abs(t.lane - cur) <= 1
            if (!sameLane && !pulled) continue
            when (t.kind) {
                Kind.COIN -> { t.taken = true; coins++; events += Event.COIN }
                Kind.MAGNET -> { t.taken = true; magnetT = MAGNET_SEC; events += Event.POWER }
                Kind.SHIELD -> { t.taken = true; shield = true; events += Event.POWER }
                else -> if (sameLane) {
                    t.taken = true; hitT = 0f
                    if (shield) { shield = false; events += Event.SHIELD_BREAK }
                    else { over = true; events += Event.HIT; events += Event.OVER }
                }
            }
        }
        things.removeAll { it.y + it.kind.len < -2f }
    }

    /** 產生一排：最多擋兩道，一定留一道可以走；空的道放金幣或道具 */
    private fun spawnRow() {
        val y = nextRow
        val diff = (time / 90f).coerceAtMost(1f)
        val blocked = if (time < 3f) 0 else if (rnd.nextFloat() < 0.35f + diff * 0.35f) 2 else 1
        val lanes = (0 until LANES).shuffled(rnd)
        val block = lanes.take(blocked)
        for (l in block) {
            val r = rnd.nextFloat()
            val k = when { r < 0.25f + diff * 0.15f -> Kind.TRAIN; r < 0.6f -> Kind.BOX; else -> Kind.BARRIER }
            things += Thing(l, y, k)
        }
        val free = lanes.drop(blocked)
        if (free.isNotEmpty() && rnd.nextFloat() < 0.75f) {
            val l = free.random(rnd)
            val p = rnd.nextFloat()
            when {
                p < 0.04f && magnetT <= 0 -> things += Thing(l, y, Kind.MAGNET)
                p < 0.08f && !shield -> things += Thing(l, y, Kind.SHIELD)
                else -> for (i in 0 until 4) things += Thing(l, y + i * 0.9f, Kind.COIN)
            }
        }
        // 速度越快，排跟排之間留越多空間，反應時間差不多
        nextRow += (4.2f + speed() * 0.12f - diff * 0.6f) * (if (blocked == 2) 1.25f else 1f)
    }
}

/** 小遊戲獎勵與排行 */
object GameReward {
    const val DAILY_CAP = 15
    /** 快跑：每 300 公尺 +1、每 30 金幣 +1，一場最多 5 */
    fun runnerPoints(meters: Int, coins: Int) = (meters / 300 + coins / 30).coerceIn(0, 5)
    fun grant(points: Int, givenToday: Int) = points.coerceAtMost((DAILY_CAP - givenToday).coerceAtLeast(0))

    /** 新分數放進前 5 名，回傳 (新排行, 名次 0–4 或 -1) */
    fun insert(top: List<Int>, score: Int): Pair<List<Int>, Int> {
        if (score <= 0) return top to -1
        val list = (top + score).sortedDescending().take(5)
        return list to list.indexOf(score)
    }
}
