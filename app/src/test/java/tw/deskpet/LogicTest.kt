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

    @Test fun newMenuItemsAppearForOldUsers() {
        val old = PetConfig(menu = "calc,water", menuKnown = PetConfig.LEGACY_MENU)
        assertEquals(listOf(MenuItem.CALC, MenuItem.WATER, MenuItem.TORCH, MenuItem.MARQUEE), old.menuItems())
        val saved = old.withMenu(listOf(MenuItem.CALC))
        assertEquals(listOf(MenuItem.CALC), saved.menuItems())   // 自己拿掉的不會又跑回來
    }
}
