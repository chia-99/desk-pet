package tw.deskpet

import kotlin.math.abs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import kotlin.random.Random

class LogicTest {
    @Test fun calc() {
        assertEquals(4290.0, Calc.eval("1280×3+450")!!, 1e-9)
        assertEquals(7.0, Calc.eval("1+2×3")!!, 1e-9)
        assertEquals(2.5, Calc.eval("10÷4")!!, 1e-9)
        assertEquals(15.0, Calc.eval("150×10%")!!, 1e-9)
        assertEquals(-3.0, Calc.eval("−5+2")!!, 1e-9)
        assertNull(Calc.eval("1+"))
        assertNull(Calc.eval("1÷0"))
        assertEquals("4,290", Calc.format(4290.0))
        assertEquals("0.3333", Calc.format(1 / 3.0).take(6))
    }

    @Test fun countdown() {
        val today = LocalDate.of(2026, 12, 19)
        assertEquals(13L, DateMath.daysLeft(Countdown(1, "跨年", LocalDate.of(2027, 1, 1), false), today))
        // 每年重複：生日已經過了就算明年
        assertEquals(347L, DateMath.daysLeft(Countdown(2, "生日", LocalDate.of(2020, 12, 1), true), today))
        assertEquals(0L, DateMath.daysLeft(Countdown(3, "今天", LocalDate.of(2000, 12, 19), true), today))
    }

    @Test fun reminderRepeat() {
        val r = Reminder(1, "喝水", at = 1_000L, repeat = Reminder.EVERY, everyMin = 30)
        assertEquals(1_000L + 2 * 1_800_000L, DateMath.nextFire(r, 1_000L + 1_800_000L))
        assertNull(DateMath.nextFire(r.copy(repeat = Reminder.ONCE), 5_000L))
        assertEquals(1_000L + 86_400_000L, DateMath.nextFire(r.copy(repeat = Reminder.DAILY), 1_000L))
    }

    @Test fun water() {
        assertEquals(0, DateMath.expectedCups(8, 7))
        assertEquals(4, DateMath.expectedCups(8, 15))
        assertEquals(8, DateMath.expectedCups(8, 23))
    }

    @Test fun typingKeepsSpotAndReturnsHome() {
        val b = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 300f; y = 1945f }
        val p = PetBrain.Params(200f, 0.5f, gravity = true, sleepy = true, chatty = false)
        b.startTyping(990f, 1200f)
        repeat(120) { b.tick(1 / 60f, 1080f, 2000f, p) }
        assertEquals(PetState.TYPING, b.state)
        assertEquals(1200f, b.y, 0.01f)          // 打字時不會被重力拉下去
        b.typingInterval = 0.1f
        val poses = (0 until 30).map { b.tick(1 / 60f, 1080f, 2000f, p); b.pose() }.toSet()
        assertEquals(setOf(Pose.TYPE_A, Pose.TYPE_B), poses)
        b.stopTyping()
        assertEquals(300f, b.x, 0.01f)
        repeat(120) { b.tick(1 / 60f, 1080f, 2000f, p) }
        assertTrue(b.y > 1900f)
    }

    @Test fun drawNoRepeat() {
        val opts = listOf("a", "b", "c")
        var drawn = emptySet<String>()
        val picks = (0 until 3).map { val (p, d) = DateMath.draw(opts, drawn, true, Random(it)); drawn = d; p }
        assertEquals(opts.toSet(), picks.toSet())   // 三次抽到三個不同的
        val (p4, d4) = DateMath.draw(opts, drawn, true, Random(9))
        assertEquals(setOf(p4), d4)                  // 全抽過就重來
        assertEquals(null, DateMath.draw(emptyList(), emptySet(), true).first)
    }

    @Test fun timeRangeAcrossMidnight() {
        assertTrue(PetConfig.inRange(23 * 60, 22 * 60, 7 * 60))
        assertTrue(PetConfig.inRange(3 * 60, 22 * 60, 7 * 60))
        assertTrue(!PetConfig.inRange(12 * 60, 22 * 60, 7 * 60))
        assertTrue(PetConfig.inRange(12 * 60, 9 * 60, 18 * 60))
    }

    @Test fun thinkingWhenNotTyping() {
        val b = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 300f; y = 1945f }
        val p = PetBrain.Params(200f, 0.5f, gravity = true, sleepy = true, chatty = false)
        b.startTyping(990f, 1200f)
        b.typingInterval = 0f
        val dots = (0 until 120).map { b.tick(1 / 60f, 1080f, 2000f, p); assertEquals(Pose.THINK, b.pose()); b.thoughtDots() }.toSet()
        assertEquals(setOf(1, 2, 3), dots)
    }

    @Test fun standby() {
        val b = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 300f; y = 1945f }
        val p = PetBrain.Params(200f, 0.5f, gravity = true, sleepy = true, chatty = false)
        b.standby()
        repeat(600) { b.tick(1 / 60f, 1080f, 2000f, p) }
        assertEquals(PetState.STANDBY, b.state); assertEquals(300f, b.x, 0.01f)
        b.poke(); assertEquals(PetState.STANDBY, b.state)   // 點一下不會醒
        b.wake(); assertEquals(PetState.HAPPY, b.state)
    }

    private val climbP = PetBrain.Params(200f, 1f, gravity = true, sleepy = false, chatty = false, climb = true, climbChance = 1f, topY = 200f)

    @Test fun climbsWallHangsAndComesDown() {
        val b = PetBrain(Random(3)).apply { w = 80f; h = 55f; x = 500f; y = 1945f }
        var t = 0
        while (b.state != PetState.CLIMB && t < 60 * 60) { b.tick(1 / 60f, 1080f, 2000f, climbP); t++ }
        assertEquals(PetState.CLIMB, b.state)
        val side = b.wallSide
        assertEquals(if (side > 0) 1000f else 0f, b.x, 0.01f)
        assertTrue(b.pose().onWall)
        while (b.state == PetState.CLIMB) b.tick(1 / 60f, 1080f, 2000f, climbP)
        assertEquals(PetState.HANG, b.state)
        assertTrue(b.y in 200f..1945f - 55f * 1.5f)
        repeat(120) { b.tick(1 / 60f, 1080f, 2000f, climbP) }
        assertTrue(b.pose().onWall)
        b.poke()                                  // 點牠：揮鉗子
        assertEquals(1, b.hangMode)
        repeat(60 * 20) { b.tick(1 / 60f, 1080f, 2000f, climbP) }
        assertTrue(b.y > 1900f)                   // 有重力：鬆手掉回地上
        assertTrue(!b.pose().onWall)
    }

    @Test fun climbsDownWithoutGravity() {
        val p = climbP.copy(gravity = false)
        val b = PetBrain(Random(5)).apply { w = 80f; h = 55f; x = 500f; y = 1945f }
        var t = 0
        while (b.state != PetState.HANG && t < 60 * 120) { b.tick(1 / 60f, 1080f, 2000f, p); t++ }
        assertEquals(PetState.HANG, b.state)
        b.leaveWall(gravity = false)
        assertEquals(PetState.CLIMB, b.state)
        repeat(60 * 30) { if (b.state == PetState.CLIMB) b.tick(1 / 60f, 1080f, 2000f, p) }
        assertEquals(1945f, b.y, 0.5f)
    }

    @Test fun noClimbWhenOff() {
        val b = PetBrain(Random(3)).apply { w = 80f; h = 55f; x = 500f; y = 1945f }
        repeat(60 * 120) { b.tick(1 / 60f, 1080f, 2000f, climbP.copy(climb = false)); assertTrue(b.state != PetState.CLIMB) }
    }

    @Test fun dangleSwingsAgainstDrag() {
        val b = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 500f; y = 500f }
        val p = climbP
        b.startDrag()
        assertTrue(b.pose() == Pose.DANGLE_A || b.pose() == Pose.DANGLE_B)
        repeat(20) { b.dragTo(b.x - 15f, 500f); b.tick(1 / 60f, 1080f, 2000f, p) }
        assertTrue("往左拖身體往右擺（逆時針）", b.tilt < -10f)
        repeat(20) { b.dragTo(b.x + 15f, 500f); b.tick(1 / 60f, 1080f, 2000f, p) }
        assertTrue(b.tilt > 10f)
    }

    @Test fun hardThrowMakesDizzy() {
        val b = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 500f; y = 500f }
        b.startDrag(); b.release(3500f, -200f)
        var sawSpin = false
        repeat(60 * 5) { b.tick(1 / 60f, 1080f, 2000f, climbP); if (abs(b.tilt) > 90f) sawSpin = true; if (b.state == PetState.DIZZY) return@repeat }
        assertTrue(sawSpin)
        var dizzy = false
        val b2 = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 500f; y = 500f }
        b2.startDrag(); b2.release(3500f, -200f)
        repeat(60 * 5) { b2.tick(1 / 60f, 1080f, 2000f, climbP); if (b2.state == PetState.DIZZY) { dizzy = true; assertEquals(Pose.DIZZY, b2.pose()) } }
        assertTrue(dizzy)
        // 輕輕放下不會暈
        val b3 = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 500f; y = 1800f }
        b3.startDrag(); b3.release(0f, 0f)
        repeat(60 * 3) { b3.tick(1 / 60f, 1080f, 2000f, climbP); assertTrue(b3.state != PetState.DIZZY) }
    }

    @Test fun wheelHitFindsSlot() {
        for (n in listOf(3, 7, 9)) for (left in listOf(true, false)) for (i in 0 until n) {
            val (x, y) = wheelSlot(i, n, left)
            assertEquals(i, wheelHit(x + 10f, y - 8f, n, left))
        }
        assertEquals(-1, wheelHit(0f, 0f, 9, true))     // 寵物本身（中間）不是按鈕
    }

    @Test fun wheelHitModes() {
        val n = 9
        val R = wheelRadius(n).value
        for (left in listOf(true, false)) for (i in 0 until n) {
            val (x, y) = wheelSlot(i, n, left)
            val k1 = (R + 47f) / R; val k2 = (R + 120f) / R
            assertEquals(-1, wheelHit(x * k1, y * k1, n, left, 0))        // 小：按鈕外面不算
            assertEquals(i, wheelHit(x * k1, y * k1, n, left, 1))         // 中：按鈕那一圈都算
            assertEquals(-1, wheelHit(x * k2, y * k2, n, left, 1))        // 中：滑過頭取消
            assertEquals(i, wheelHit(x * k2, y * k2, n, left, 2))         // 大：再遠都算
            assertEquals(-1, wheelHit(x * 0.3f, y * 0.3f, n, left, 2))    // 寵物旁邊放開：取消
        }
        // 兩顆中間偏左一點：算給比較近的那顆
        val (ax, ay) = wheelSlot(3, n, true); val (bx, by) = wheelSlot(4, n, true)
        assertEquals(3, wheelHit(ax * 0.55f + bx * 0.45f, ay * 0.55f + by * 0.45f, n, true, 1))
        // 扇形外面（寵物背後）不算
        assertEquals(-1, wheelHit(R, 0f, n, true, 2))
    }

    private val chuteP = PetBrain.Params(200f, 0.5f, gravity = true, sleepy = false, chatty = false, chute = true, g = 3000f)

    @Test fun chuteOnPlainDrop() {
        val b = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 500f; y = 400f }
        b.startDrag(); b.release(0f, 0f)
        var opened = false; var maxVy = 0f; var t = 0f
        while (b.state == PetState.FALLING && t < 20f) {
            b.tick(1 / 60f, 1080f, 2000f, chuteP); t += 1 / 60f
            if (b.chute) { opened = true; assertEquals(Pose.PARA, b.pose()) }
            if (t > 1f) maxVy = maxOf(maxVy, b.vy)
        }
        assertTrue(opened)
        assertTrue(maxVy < 300f)                  // 撐著傘慢慢掉
        assertTrue(t > 4f)
        assertEquals(PetState.LAND, b.state); assertEquals(Pose.PARA_LAND, b.pose())
        repeat(60) { b.tick(1 / 60f, 1080f, 2000f, chuteP) }
        assertEquals(PetState.IDLE, b.state)
        assertEquals(0, b.chuteSay)               // 一般的掉落不說話
    }

    @Test fun noChuteWhenSpinningOrLow() {
        val b = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 500f; y = 400f }
        b.startDrag(); b.release(2500f, 0f)       // 用力甩：轉圈，不開傘
        repeat(60 * 4) { b.tick(1 / 60f, 1080f, 2000f, chuteP); assertTrue(!b.chute) }
        val b2 = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 500f; y = 1920f }
        b2.startDrag(); b2.release(0f, 0f)        // 離地面太近：直接掉
        repeat(60) { b2.tick(1 / 60f, 1080f, 2000f, chuteP); assertTrue(!b2.chute) }
        val b3 = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 500f; y = 400f }
        b3.startDrag(); b3.release(0f, 0f)        // 關掉降落傘
        repeat(60 * 2) { b3.tick(1 / 60f, 1080f, 2000f, chuteP.copy(chute = false)); assertTrue(!b3.chute) }
    }

    @Test fun keyboardChute() {
        val b = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 300f; y = 1945f }
        b.startTyping(990f, 1200f)
        repeat(10) { b.tick(1 / 60f, 1080f, 2000f, chuteP) }
        b.stopTyping(gravity = true, withChute = true)
        assertEquals(1, b.chuteSay); b.chuteSay = 0
        assertTrue(b.chute)
        b.tick(1 / 60f, 1080f, 2000f, chuteP)
        assertEquals(1200f, b.y, 10f)             // 從打字的位置開傘，不瞬移
        var t = 0f
        while (b.state == PetState.FALLING && t < 10f) { b.tick(1 / 60f, 1080f, 2000f, chuteP); t += 1 / 60f }
        assertTrue(t in 1.5f..5f)
        assertEquals(PetState.LAND, b.state)
        assertEquals(2, b.chuteSay)
        // 中途抓住：傘收起來
        b.startTyping(990f, 1200f); b.stopTyping(true, true)
        b.startDrag(); assertTrue(!b.chute)
    }

    @Test fun keyboardChuteGlidesHomeWithoutGravity() {
        val p = chuteP.copy(gravity = false)
        val b = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 300f; y = 900f }
        b.startTyping(990f, 1200f)
        b.stopTyping(gravity = false, withChute = true)
        var t = 0f
        while (b.state == PetState.FALLING && t < 10f) { b.tick(1 / 60f, 1080f, 2000f, p); t += 1 / 60f; if (b.state == PetState.FALLING) assertEquals(Pose.PARA, b.pose()) }
        assertEquals(PetState.LAND, b.state)
        assertEquals(300f, b.x, 1f); assertEquals(900f, b.y, 1f)
    }

    @Test fun torchHoldsAtWheelSpot() {
        val b = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 900f; y = 800f }
        // 輪盤關掉時會放手，接著開燈
        b.startDrag(); b.release(0f, 0f); b.hold()
        repeat(60 * 10) { b.tick(1 / 60f, 1080f, 2000f, chuteP.copy(activity = 1f)) }
        assertEquals(PetState.HOLD, b.state)
        assertEquals(900f, b.x, 0.01f); assertEquals(800f, b.y, 0.01f)   // 不走也不掉
        b.poke(); assertEquals(PetState.HOLD, b.state)
        // 拖到別的地方：停在那裡繼續照
        b.startDrag(); b.dragTo(300f, 500f); b.release(0f, 0f)
        b.tick(1 / 60f, 1080f, 2000f, chuteP)
        assertEquals(PetState.HOLD, b.state); assertEquals(500f, b.y, 0.01f)
        // 用力甩出去：落地後再站好
        b.startDrag(); b.release(3000f, 0f)
        repeat(60 * 6) { b.tick(1 / 60f, 1080f, 2000f, chuteP) }
        assertEquals(PetState.HOLD, b.state)
        // 關燈：恢復自由，掉下去（開傘）
        b.startDrag(); b.dragTo(300f, 500f); b.release(0f, 0f)
        b.unhold()
        assertEquals(PetState.FALLING, b.state)
        repeat(30) { b.tick(1 / 60f, 1080f, 2000f, chuteP) }
        assertTrue(b.chute)
    }

    private val dragP = PetBrain.Params(200f, 0.5f, gravity = true, sleepy = false, chatty = false, chute = true)

    @Test fun shakingMakesDizzy() {
        val b = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 500f; y = 1000f }
        b.startDrag()
        var shook = false
        for (f in 0 until 60) {                  // 1 秒內左右甩：每 0.1 秒換方向
            b.dragTo(500f + (if ((f / 6) % 2 == 0) 1 else -1) * (f % 6) * 30f, 1000f)
            b.tick(1 / 60f, 1080f, 2000f, dragP)
            if (b.shaking) shook = true
        }
        assertTrue(shook)
        b.release(0f, 0f)
        var t = 0f
        while (b.state == PetState.FALLING && t < 10f) { b.tick(1 / 60f, 1080f, 2000f, dragP); t += 1 / 60f; assertTrue(!b.chute) }   // 甩暈了不開傘
        assertEquals(PetState.DIZZY, b.state)
    }

    @Test fun circlingSpinsAndMakesDizzy() {
        val b = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 500f; y = 1000f }
        b.startDrag()
        var spun = false
        for (f in 0 until 120) {                 // 每秒繞一圈
            val a = f / 60f * 2 * Math.PI
            b.dragTo(500f + 150f * kotlin.math.cos(a).toFloat(), 1000f + 150f * kotlin.math.sin(a).toFloat())
            b.tick(1 / 60f, 1080f, 2000f, dragP)
            if (!b.swirl.isNaN()) spun = true
        }
        assertTrue(spun)
        assertTrue(kotlin.math.abs(b.tilt) > 180f)          // 身體跟著轉
        b.release(0f, 0f)
        repeat(60 * 10) { b.tick(1 / 60f, 1080f, 2000f, dragP) }
        assertTrue(b.state == PetState.DIZZY || b.state == PetState.IDLE)
        // 慢慢拖不會暈
        val c = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 500f; y = 1900f }
        c.startDrag()
        for (f in 0 until 60) { c.dragTo(500f + f * 2f, 1900f); c.tick(1 / 60f, 1080f, 2000f, dragP); assertTrue(!c.shaking && c.swirl.isNaN()) }
    }

    @Test fun swingPerchAndWake() {
        val b = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 900f; y = 60f }
        b.startDrag(); b.perch(900f, 60f)
        assertEquals(PetState.STANDBY, b.state); assertTrue(b.onSwing)
        repeat(60 * 5) { b.swingTo(905f, 61f); b.tick(1 / 60f, 1080f, 2000f, dragP) }
        assertEquals(905f, b.x, 0.01f); assertEquals(61f, b.y, 0.01f)   // 不會掉下去
        b.poke(); assertEquals(PetState.STANDBY, b.state)
        b.wake()
        assertTrue(!b.onSwing)
        repeat(60 * 15) { b.tick(1 / 60f, 1080f, 2000f, dragP) }
        assertTrue(b.y > 1900f)                                         // 叫醒後跳下來
    }

    @Test fun newMenuItemsAppearForOldUsers() {
        val old = PetConfig(menu = "calc,water", menuKnown = PetConfig.LEGACY_MENU)
        assertEquals(listOf(MenuItem.CALC, MenuItem.WATER, MenuItem.TORCH, MenuItem.MARQUEE), old.menuItems())
        val saved = old.withMenu(listOf(MenuItem.CALC))
        assertEquals(listOf(MenuItem.CALC), saved.menuItems())   // 自己拿掉的不會又跑回來
    }
}
