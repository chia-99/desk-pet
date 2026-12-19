package tw.deskpet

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
}
