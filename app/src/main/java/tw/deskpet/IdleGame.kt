package tw.deskpet

import kotlin.math.ceil
import kotlin.math.pow
import kotlin.random.Random

/**
 * 小遊戲「掛機打怪」的規則（不依賴 Android，方便測試）。
 * 寵物在螢幕最下面一直往前走，碰到怪物自動打；打倒拿經驗和金幣、升級。
 * 每關 5 隻，每 10 關最後一關是 Boss；被打倒就退回上一關繼續練。
 */
class IdleGame(seed: Long = System.nanoTime()) {
    enum class Mob(val label: String) { SLIME("史萊姆"), BAT("蝙蝠"), MUSHROOM("香菇怪"), GHOST("小幽靈") }
    enum class Stat(val label: String, val icon: String) { ATK("攻擊", "⚔️"), HP("血量", "❤️"), SPD("攻速", "⚡"), GOLD("金幣加成", "💰") }
    sealed class Event {
        data class Hit(val dmg: Long, val crit: Boolean, val onMob: Boolean) : Event()
        data class Kill(val gold: Long, val exp: Long) : Event()
        object LevelUp : Event()
        object Stage : Event()
        object Die : Event()
    }
    data class Report(val seconds: Long, val kills: Long, val gold: Long, val exp: Long, val levels: Int)

    companion object {
        const val PER_STAGE = 5
        const val PET_X = 0.22f
        const val FIGHT_X = 0.36f
        const val WALK = 0.55f              // 怪物走過來的速度（畫面寬／秒）
        const val MOB_ATK_SEC = 1.3f
        const val OFFLINE_CAP = 8 * 3600L
        const val CRIT = 0.12f

        fun needExp(level: Int): Long = (12 * level.toDouble().pow(1.6)).toLong()
        fun isBoss(stage: Int) = stage % 10 == 9
        fun stageName(stage: Int) = "${stage / 10 + 1}-${stage % 10 + 1}"
    }

    private val rnd = Random(seed)
    // ---- 存起來的進度 ----
    var level = 1; private set
    var exp = 0L; private set
    var gold = 0L; private set
    var stage = 0; private set
    var kills = 0L; private set
    val ups = IntArray(Stat.entries.size)
    // ---- 戰鬥中 ----
    var petHp = 0L; private set
    var mob = Mob.SLIME; private set
    var mobHp = 0L; private set
    var mobMax = 1L; private set
    var mobX = 1f; private set
    var inStage = 0; private set
    var petCd = 0f; private set
    var mobCd = 0f; private set
    /** 被打倒後的休息時間 */
    var downT = 0f; private set
    /** 剛出手過多久（畫攻擊動作用） */
    var swingT = 9f; private set
    var hurtT = 9f; private set
    val events = ArrayList<Event>()

    init { petHp = maxHp(); spawn() }

    fun lv(s: Stat) = ups[s.ordinal]
    /** 升級是乘上去的（每級 +20%），才追得上越來越強的怪物 */
    fun atk(): Long = ((6 + level * 2.5) * (1 + 0.2 * lv(Stat.ATK))).toLong()
    fun maxHp(): Long = ((60 + level * 14) * (1 + 0.2 * lv(Stat.HP))).toLong()
    fun interval(): Float = 1f / (1f + lv(Stat.SPD) * 0.1f)
    fun goldMul(): Float = 1f + lv(Stat.GOLD) * 0.2f
    fun cost(s: Stat): Long = (15 * 1.32.pow(lv(s))).toLong() * (if (s == Stat.GOLD) 2 else 1)

    private fun mobScale(st: Int) = 1.15.pow(st)
    fun mobMaxHp(st: Int) = (22 * mobScale(st) * (if (isBoss(st)) 3.5 else 1.0)).toLong()
    fun mobAtk(st: Int) = (4 * 1.12.pow(st) * (if (isBoss(st)) 1.35 else 1.0)).toLong().coerceAtLeast(1)
    fun mobGold(st: Int) = (3 * 1.13.pow(st) * (if (isBoss(st)) 8 else 1) * goldMul()).toLong().coerceAtLeast(1)
    fun mobExp(st: Int) = (4 * 1.12.pow(st) * (if (isBoss(st)) 6 else 1)).toLong().coerceAtLeast(1)
    val boss get() = isBoss(stage)

    private fun spawn() {
        mob = Mob.entries[(stage / 3 + inStage) % Mob.entries.size].let { if (boss) Mob.entries[(stage / 10) % Mob.entries.size] else it }
        mobMax = mobMaxHp(stage); mobHp = mobMax; mobX = 1.05f
        mobCd = MOB_ATK_SEC * 0.6f
    }

    fun upgrade(s: Stat): Boolean {
        val c = cost(s)
        if (gold < c) return false
        gold -= c; ups[s.ordinal]++
        if (s == Stat.HP) petHp = (petHp * 1.2).toLong().coerceAtMost(maxHp())
        return true
    }

    fun tick(dt: Float) {
        var left = dt.coerceAtMost(5f)
        while (left > 0f) { val d = left.coerceAtMost(0.05f); step(d); left -= d }
    }

    private fun step(d: Float) {
        swingT += d; hurtT += d
        if (downT > 0f) {
            downT -= d
            if (downT <= 0f) { petHp = maxHp(); spawn() }
            return
        }
        if (mobX > FIGHT_X) { mobX = (mobX - WALK * d).coerceAtLeast(FIGHT_X); return }
        petCd -= d; mobCd -= d
        if (petCd <= 0f) {
            petCd += interval(); swingT = 0f
            val crit = rnd.nextFloat() < CRIT
            val dmg = (atk() * (if (crit) 2.0 else 1.0) * (0.9 + rnd.nextDouble() * 0.2)).toLong().coerceAtLeast(1)
            mobHp -= dmg; events += Event.Hit(dmg, crit, true)
            if (mobHp <= 0) { killed(); return }
        }
        if (mobCd <= 0f) {
            mobCd += MOB_ATK_SEC
            val dmg = mobAtk(stage)
            petHp -= dmg; hurtT = 0f; events += Event.Hit(dmg, false, false)
            if (petHp <= 0) {
                petHp = 0; events += Event.Die
                stage = (stage - 1).coerceAtLeast(0); inStage = 0; downT = 1.6f
            }
        }
    }

    private fun killed() {
        val g = mobGold(stage); val e = mobExp(stage)
        kills++; gold += g; events += Event.Kill(g, e)
        petHp = (petHp + maxHp() / 5).coerceAtMost(maxHp())   // 打完一隻喘口氣，回 20% 血
        gainExp(e)
        inStage++
        if (inStage >= (if (boss) 1 else PER_STAGE)) { inStage = 0; stage++; events += Event.Stage; petHp = maxHp() }
        petCd = 0.25f
        spawn()
    }

    private fun gainExp(e: Long): Int {
        exp += e
        var n = 0
        while (exp >= needExp(level)) {
            exp -= needExp(level); level++; n++
            petHp = maxHp(); events += Event.LevelUp
        }
        return n
    }

    /** 離開期間的收益：用目前這關一般怪物算，最多 8 小時，不會往前推關卡 */
    fun offline(seconds: Long): Report? {
        val s = seconds.coerceAtMost(OFFLINE_CAP)
        if (s < 60) return null
        val st = if (boss) (stage - 1).coerceAtLeast(0) else stage
        val hits = ceil(mobMaxHp(st).toDouble() / atk()).coerceAtLeast(1.0)
        val killSec = hits * interval() + (1.05 - FIGHT_X) / WALK + 0.25
        val k = (s / killSec).toLong()
        if (k <= 0) return null
        val g = (mobGold(st) * k * 0.7).toLong()    // 不在的時候效率打 7 折
        val e = (mobExp(st) * k * 0.7).toLong()
        gold += g; kills += k
        val lv = gainExp(e)
        events.clear()
        return Report(s, k, g, e, lv)
    }

    /** 存檔：簡單的 "key=value;…"（不用 JSON，方便在一般單元測試跑） */
    fun toJson(): String = "level=$level;exp=$exp;gold=$gold;stage=$stage;kills=$kills;ups=${ups.joinToString(",")}"

    fun load(save: String) {
        val m = save.split(";").mapNotNull { kv -> kv.split("=", limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() } }.toMap()
        level = (m["level"]?.toIntOrNull() ?: 1).coerceAtLeast(1)
        exp = m["exp"]?.toLongOrNull() ?: 0; gold = m["gold"]?.toLongOrNull() ?: 0
        stage = (m["stage"]?.toIntOrNull() ?: 0).coerceAtLeast(0); kills = m["kills"]?.toLongOrNull() ?: 0
        m["ups"]?.split(",")?.mapNotNull { it.toIntOrNull() }?.forEachIndexed { i, v -> if (i < ups.size) ups[i] = v }
        inStage = 0; petHp = maxHp(); spawn()
    }
}
