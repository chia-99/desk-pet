package tw.deskpet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PetBrainTest {
    private val p = PetBrain.Params(speed = 200f, activity = 1f, gravity = true, sleepy = true, chatty = false)

    private fun brain() = PetBrain(Random(1)).apply { w = 80f; h = 55f }

    @Test fun framesAreAllSameSize() {
        for (set in listOf(CrabSprite.frames, PenguinSprite.frames, SnowmanSprite.frames)) {
            assertEquals(Pose.entries.toSet(), set.keys)
            for ((pose, rows) in set) {
                assertEquals("$pose 行數", CrabSprite.H, rows.size)
                rows.forEach { assertEquals("$pose: '$it'", CrabSprite.W, it.length) }
            }
        }
    }

    @Test fun fallsToFloorAndStaysOnScreen() {
        val b = brain()
        b.x = 100f; b.y = 0f
        repeat(60 * 120) {
            b.tick(1 / 60f, 1080f, 2000f, p)
            assertTrue(b.x in 0f..1000f)
            assertTrue(b.y in 0f..1945f)
        }
        // 有重力時，不是被拖或在跳就該站在地上
        assertEquals(1945f, b.y, 0.5f)
    }

    @Test fun walksAround() {
        val b = brain()
        b.y = 1945f
        val xs = mutableSetOf<Int>()
        repeat(60 * 60) { b.tick(1 / 60f, 1080f, 2000f, p); xs += (b.x / 100).toInt() }
        assertTrue("應該走過好幾個區域: $xs", xs.size >= 3)
    }

    @Test fun fallsAsleepWhenIdle() {
        val b = brain()
        b.y = 1945f
        val lazy = p.copy(activity = 0f)
        var slept = false
        repeat(60 * 120) { b.tick(1 / 60f, 1080f, 2000f, lazy); if (b.state == PetState.SLEEP) slept = true }
        assertTrue(slept)
    }

    @Test fun flingWithoutGravityStops() {
        val b = brain()
        b.x = 500f; b.y = 500f
        b.startDrag(); b.release(2000f, -1500f)
        repeat(60 * 5) { b.tick(1 / 60f, 1080f, 2000f, p.copy(gravity = false)) }
        assertTrue(b.state != PetState.FALLING)
        assertTrue(b.y < 1945f) // 沒重力就不會掉到底
    }

    @Test fun pokeMakesHappyAndHops() {
        val b = brain()
        b.y = 1945f
        b.poke()
        b.tick(0.25f, 1080f, 2000f, p)
        assertEquals(PetState.HAPPY, b.state)
        assertTrue(b.hop > 0f)
    }
}
