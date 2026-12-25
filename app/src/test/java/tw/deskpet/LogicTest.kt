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
        assertEquals(listOf(MenuItem.CALC, MenuItem.WATER, MenuItem.TORCH, MenuItem.MARQUEE, MenuItem.TIMETABLE, MenuItem.GAME), old.menuItems())
        val saved = old.withMenu(listOf(MenuItem.CALC))
        assertEquals(listOf(MenuItem.CALC), saved.menuItems())   // 自己拿掉的不會又跑回來
    }

    @Test fun sleepRemindSchedule() {
        val start = 23 * 60 + 30; val end = 60
        val t = { d: Int, h: Int, m: Int -> java.time.LocalDateTime.of(2026, 12, d, h, m) }
        // 12/20 是星期日
        assertTrue(!SleepRemind.due(t(20, 23, 0), start, end, SleepRemind.ALL_DAYS, "", 0))
        assertTrue(SleepRemind.due(t(20, 23, 30), start, end, SleepRemind.ALL_DAYS, "", 0))
        assertTrue(SleepRemind.due(t(21, 0, 40), start, end, SleepRemind.ALL_DAYS, "", 0))     // 跨午夜
        assertTrue(!SleepRemind.due(t(21, 1, 0), start, end, SleepRemind.ALL_DAYS, "", 0))
        // 凌晨算前一天：星期日晚上的時段
        assertEquals(LocalDate.of(2026, 12, 20), SleepRemind.sleepDay(t(21, 0, 40), start, end))
        val sundayOnly = 1 shl 6
        assertTrue(SleepRemind.due(t(21, 0, 40), start, end, sundayOnly, "", 0))
        assertTrue(!SleepRemind.due(t(21, 23, 40), start, end, sundayOnly, "", 0))
        // 跳出來以後每 15 分鐘一次
        val (done, next) = SleepRemind.afterShow(t(20, 23, 30), start, end, 15, "")
        assertEquals("", done)
        assertTrue(!SleepRemind.due(t(20, 23, 40), start, end, SleepRemind.ALL_DAYS, done, next))
        assertTrue(SleepRemind.due(t(20, 23, 45), start, end, SleepRemind.ALL_DAYS, done, next))
        // 只提醒一次
        val once = SleepRemind.afterShow(t(20, 23, 30), start, end, 0, "")
        assertTrue(!SleepRemind.due(t(21, 0, 30), start, end, SleepRemind.ALL_DAYS, once.first, once.second))
        // 再 15 分鐘（就算設成只提醒一次）
        val sn = SleepRemind.snooze(t(20, 23, 31), 0)
        assertTrue(SleepRemind.due(t(20, 23, 46), start, end, SleepRemind.ALL_DAYS, sn.first, sn.second))
        // 今天不再提醒：凌晨也不會，明天晚上照常
        val sk = SleepRemind.skipToday(t(20, 23, 31), start, end)
        assertTrue(!SleepRemind.due(t(21, 0, 50), start, end, SleepRemind.ALL_DAYS, sk.first, sk.second))
        assertTrue(SleepRemind.due(t(21, 23, 30), start, end, SleepRemind.ALL_DAYS, sk.first, sk.second))
    }

    @Test fun leapToCenterThenFall() {
        val b = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 100f; y = 1945f }
        b.tick(1 / 60f, 1080f, 2000f, dragP)
        b.leapTo(540f, 800f, PetBrain.LEAP_ALERT, 0.8f)
        var top = 2000f
        repeat(60) { b.tick(1 / 60f, 1080f, 2000f, dragP); top = minOf(top, b.y) }
        assertEquals(PetState.ALERT, b.state)
        assertEquals(540f, b.x + b.w / 2, 0.5f); assertEquals(800f, b.y + b.h / 2, 0.5f)
        assertTrue(top < 800f - b.h / 2)                       // 拋物線：中途比終點高
        b.w = 160f; b.h = 110f                                  // 放大兩倍也停在原地
        repeat(120) { b.tick(1 / 60f, 1080f, 2000f, dragP) }
        assertEquals(PetState.ALERT, b.state)
        b.poke(); assertEquals(PetState.ALERT, b.state)
        b.dismissAlert()
        repeat(60 * 15) { b.tick(1 / 60f, 1080f, 2000f, dragP) }
        assertTrue(b.y > 1800f)
    }

    @Test fun leapOntoSwing() {
        val b = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 100f; y = 1945f }
        b.leapTo(950f, 60f, PetBrain.LEAP_PERCH, 0.9f)
        assertTrue(b.leapingToSwing)
        repeat(30) { b.tick(1 / 60f, 1080f, 2000f, dragP) }
        b.retarget(960f, 62f)                                   // 鞦韆在擺
        repeat(40) { b.tick(1 / 60f, 1080f, 2000f, dragP) }
        assertEquals(PetState.STANDBY, b.state); assertTrue(b.onSwing)
        assertEquals(960f, b.x + b.w / 2, 0.5f)
        val c = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 500f; y = 700f }
        c.leapTo(540f, 1972.5f, PetBrain.LEAP_STANDBY, 0.6f)
        repeat(60) { c.tick(1 / 60f, 1080f, 2000f, dragP) }
        assertEquals(PetState.STANDBY, c.state); assertTrue(!c.onSwing)
    }

    @Test fun pacingSavesPowerWhenResting() {
        val S = PetState.entries
        // 站著、睡覺、待機：每秒約 10 次
        assertEquals(Pacing.REST_MS, Pacing.delayMs(listOf(PetState.IDLE, PetState.SLEEP), false, false, false))
        assertEquals(Pacing.REST_MS, Pacing.delayMs(listOf(PetState.STANDBY), false, false, false))
        // 坐鞦韆要擺：每秒約 30 次
        assertEquals(Pacing.SWING_MS, Pacing.delayMs(listOf(PetState.STANDBY), true, false, false))
        // 有一隻在動、或輪盤開著：全速
        assertEquals(0L, Pacing.delayMs(listOf(PetState.STANDBY, PetState.WALK), true, false, false))
        assertEquals(0L, Pacing.delayMs(listOf(PetState.STANDBY), false, true, false))
        for (st in listOf(PetState.WALK, PetState.FALLING, PetState.DRAGGED, PetState.HAPPY, PetState.LEAP, PetState.TYPING, PetState.CLIMB))
            assertEquals(st.name, 0L, Pacing.delayMs(listOf(st), false, false, false))
        // 全螢幕藏起來：半秒看一次就好
        assertEquals(Pacing.HIDDEN_MS, Pacing.delayMs(S, false, true, true))
    }

    @Test fun staticPosesDoNotNeedRedraw() {
        val cfg = PetConfig()
        assertTrue(!PetPainter.animated(cfg, null, Pose.IDLE_A, Deco()))
        assertTrue(!PetPainter.animated(cfg, null, Pose.SLEEP, Deco(swing = 5f)))
        assertTrue(!PetPainter.animated(cfg, null, Pose.IDLE_A, Deco(torch = true, torchT = 99f)))   // 開燈動畫播完
        assertTrue(PetPainter.animated(cfg, null, Pose.HAPPY, Deco(torch = true, torchT = 0.5f)))
        assertTrue(PetPainter.animated(cfg, null, Pose.DIZZY, Deco()))
        assertTrue(PetPainter.animated(cfg, null, Pose.DANGLE_A, Deco(shake = true)))
        assertEquals(Deco(swirl = Float.NaN), Deco())   // NaN 欄位也算一樣，才不會每幀重畫
    }

    @Test fun dragOffSwing() {
        val b = PetBrain(Random(1)).apply { w = 80f; h = 55f; x = 900f; y = 60f }
        b.perch(900f, 60f)
        assertTrue(b.onSwing)
        b.startDrag()                                   // 坐在鞦韆上直接拖
        assertEquals(PetState.DRAGGED, b.state); assertTrue(!b.onSwing)
        b.dragTo(500f, 600f); b.release(0f, 0f)
        repeat(60 * 15) { b.tick(1 / 60f, 1080f, 2000f, dragP) }
        assertTrue(b.y > 1900f)                         // 放開後飄下來恢復活動
        assertTrue(b.state != PetState.STANDBY)
    }

    @Test fun manualAndChangelog() {
        val versions = Manual.CHANGELOG.map { it.version }
        assertEquals(versions.size, versions.toSet().size)
        assertEquals("1.0", versions.last())
        assertTrue(Manual.CHANGELOG.all { it.items.isNotEmpty() })
        // 版本號跟 App 的 versionName 一樣
        val gradle = java.io.File("build.gradle.kts").takeIf { it.exists() } ?: java.io.File("app/build.gradle.kts")
        assertTrue(gradle.readText().contains("versionName = \"${Manual.CURRENT}\""))
        assertEquals(listOf("待機與鞦韆"), Manual.search("鞦韆").map { it.title }.filter { it == "待機與鞦韆" })
        assertEquals(Manual.SECTIONS, Manual.search("  "))
        assertTrue(Manual.search("找不到的字xyz").isEmpty())
    }

    // ---- v1.7 ----

    @Test fun timetableTimesAndNext() {
        assertEquals(listOf(490, 550, 610, 670, 790, 850, 910, 970), Timetable.times("", 8))
        assertEquals(listOf(480, 540, 600), Timetable.times("480,540,600,660", 3))
        assertEquals(1030, Timetable.times("", 9)[8])          // 多出來的節往後加 60 分
        val c = mapOf(Timetable.key(3, 2) to Course("數學", "302"), Timetable.key(3, 5) to Course("英文"))
        val t = Timetable.times("", 8)
        assertEquals(2, Timetable.next(c, t, 3, 8 * 60, 5)!!.period)
        assertEquals(5, Timetable.next(c, t, 3, 10 * 60, 5)!!.period)
        assertNull(Timetable.next(c, t, 3, 14 * 60, 5))                  // 今天沒課了
        assertNull(Timetable.next(c, t, 3, 8 * 60, 5, off = true))       // 今天不上課
        assertNull(Timetable.next(c, t, 6, 8 * 60, 5))                   // 週六不上課
        // 上課前 5 分鐘提醒：9:05 → 第 2 節（9:10）
        val due = Timetable.due(c, t, 3, 9 * 60 + 5, 5, 5)!!
        assertEquals(2, due.period)
        assertEquals("📘 5 分鐘後上課 數學 302 教室", Timetable.line(due, 9 * 60 + 5))
        assertNull(Timetable.due(c, t, 3, 9 * 60 + 4, 5, 5))             // 還太早
        assertNull(Timetable.due(c, t, 3, 9 * 60 + 10, 5, 5))            // 已經開始
        assertNull(Timetable.due(c, t, 3, 9 * 60 + 5, 5, 0))             // 提醒關掉
        assertEquals("📘 3 分鐘後上課 英文", Timetable.line(Timetable.due(c, t, 3, 13 * 60 + 7, 5, 10)!!, 13 * 60 + 7))
    }

    @Test fun swingCardsTodayOnly() {
        val now = 1_000_000_000L
        val mid = now + 3 * 3600_000L
        val rs = listOf(now + 3600_000L to "交報告", now + 600_000L to "喝水", now - 1 to "過去的", mid + 10 to "明天的", now + 7200_000L to "健身")
        val cards = SwingCards.build(null, rs, now, mid, 600)
        assertEquals(listOf("喝水", "交報告", "健身"), cards.map { it.text.substringAfter(" ") })
        assertEquals(610, cards[0].at)
        assertTrue(SwingCards.soon(SwingCard("x", 604, 0), 600))
        assertTrue(!SwingCards.soon(SwingCard("x", 606, 0), 600))
        val withClass = SwingCards.build(Timetable.Slot(3, 610, Course("數學", "302")), rs, now, mid, 600)
        assertEquals(3, withClass.size)
        assertEquals(SwingCard.CLASS, withClass[0].kind)
        assertEquals("第3節 數學 302", withClass[0].text)
        assertEquals("一二三四五六七八九十…", SwingCards.clip("一二三四五六七八九十十一"))
    }

    @Test fun runnerAlwaysLeavesAWay() {
        // 一直有一道可以走：簡單的自動玩家（看前面 3 格內有障礙就換到空的道）可以跑很遠
        val g = RunnerGame(7)
        var t = 0f
        while (!g.over && t < 120f) {
            val danger = { l: Int -> g.things.any { !it.taken && it.kind.blocks && it.lane == l && it.y < 3.2f && it.y + it.kind.len > -0.2f } }
            if (danger(g.lane)) {
                val target = (0 until RunnerGame.LANES).filter { !danger(it) }.minByOrNull { kotlin.math.abs(it - g.lane) }
                if (target != null && kotlin.math.abs(target - g.lane) == 1) g.move(target - g.lane)
                else if (target != null) g.move(if (target > g.lane) 1 else -1)
            }
            g.tick(1 / 60f); g.events.clear(); t += 1 / 60f
        }
        assertTrue("meters=${g.meters()}", g.meters() > 600)
        assertTrue(g.coins > 0)
        // 不動：遲早撞到
        val idle = RunnerGame(3)
        t = 0f
        while (!idle.over && t < 120f) { idle.tick(1 / 60f); t += 1 / 60f }
        assertTrue(idle.over)
        assertTrue(RunnerGame.Event.OVER in idle.events)
        // 越跑越快
        assertTrue(g.speed() > RunnerGame(1).speed())
    }

    @Test fun runnerLanesAndShield() {
        val g = RunnerGame(1)
        g.move(-1); g.move(-1)
        assertEquals(0, g.lane)                 // 最左邊不能再往左
        g.move(1); assertEquals(1, g.lane)
        // 護盾擋一次
        val s = RunnerGame(2)
        s.things.clear()
        s.things += RunnerGame.Thing(1, 0.5f, RunnerGame.Kind.SHIELD)
        s.things += RunnerGame.Thing(1, 6f, RunnerGame.Kind.BOX)
        repeat(30) { s.tick(1 / 60f) }
        assertTrue(s.shield)
        var t = 0f
        while (s.shield && t < 2f) { s.tick(1 / 60f); t += 1 / 60f }
        assertTrue(!s.over)
        assertTrue(RunnerGame.Event.SHIELD_BREAK in s.events)
    }

    @Test fun idleGameLevelsAndBoss() {
        val g = IdleGame(5)
        repeat(10 * 60 * 3) { g.tick(0.1f) }      // 打 3 分鐘
        assertTrue("kills=${g.kills}", g.kills > 30)
        assertTrue(g.level > 1)
        assertTrue(g.gold > 0)
        assertTrue(g.stage >= 3)
        // 升級花金幣、變強
        val before = g.atk()
        val gold = g.gold
        while (g.gold < g.cost(IdleGame.Stat.ATK)) g.tick(1f)
        assertTrue(g.upgrade(IdleGame.Stat.ATK))
        assertTrue(g.atk() > before)
        assertTrue(!IdleGame(1).upgrade(IdleGame.Stat.ATK))   // 沒錢不能升
        assertTrue(gold >= 0)
        assertTrue(IdleGame.isBoss(9) && !IdleGame.isBoss(8))
        assertEquals("2-1", IdleGame.stageName(10))
        // 存檔再讀回來
        val copy = IdleGame(9).apply { load(g.toJson()) }
        assertEquals(g.level, copy.level); assertEquals(g.gold, copy.gold); assertEquals(g.stage, copy.stage)
        assertEquals(g.lv(IdleGame.Stat.ATK), copy.lv(IdleGame.Stat.ATK))
    }

    @Test fun idleBossTooStrongSendsYouBack() {
        val g = IdleGame(2)
        g.load("level=1;exp=0;gold=0;stage=29;kills=0;ups=0,0,0,0")
        assertTrue(g.boss)
        repeat(600) { g.tick(0.1f) }
        assertTrue("stage=${g.stage}", g.stage < 29)       // 打不過，退回上一關
    }

    @Test fun idleOfflineEarnings() {
        val g = IdleGame(3)
        assertNull(g.offline(30))                              // 不到一分鐘不算
        val r = g.offline(3600)!!
        assertTrue(r.kills > 50 && r.gold > 0)
        val capped = IdleGame(3).offline(100 * 3600)!!
        assertEquals(IdleGame.OFFLINE_CAP, capped.seconds)     // 最多 8 小時
        assertEquals(0, g.stage)                               // 不會往前推關卡
    }

    @Test fun gameRewardAndHiScores() {
        assertEquals(0, GameReward.runnerPoints(299, 29))
        assertEquals(2, GameReward.runnerPoints(300, 30))
        assertEquals(5, GameReward.runnerPoints(9000, 0))
        assertEquals(2, GameReward.grant(5, 13))
        assertEquals(0, GameReward.grant(5, 15))
        val (l1, r1) = GameReward.insert(listOf(30, 20, 10), 25)
        assertEquals(listOf(30, 25, 20, 10), l1); assertEquals(1, r1)
        assertEquals(-1, GameReward.insert(listOf(50, 40, 30, 20, 10), 5).second)
        assertEquals(-1, GameReward.insert(emptyList(), 0).second)
    }

    @Test fun swingPlacement() {
        val d = 3f; val sw = 1080f; val sh = 2200f; val w = 300f; val h = 225f
        val right = SwingPlace.of(PetConfig(), sw, sh, w, h, d)
        assertEquals(0f, right.top); assertEquals(0, right.pole)
        assertEquals(sw - w * 0.95f / 2 - 22 * d, right.cx, 0.5f)          // 預設跟以前一樣在右上角
        val left = SwingPlace.of(PetConfig(swingX = 0), sw, sh, w, h, d)
        assertEquals(w * 0.95f / 2 + 22 * d, left.cx, 0.5f)
        val mid = SwingPlace.of(PetConfig(swingX = 50), sw, sh, w, h, d)
        assertEquals(sw / 2, mid.cx, 0.5f)
        val pole = SwingPlace.of(PetConfig(swingPole = true, swingY = 40), sw, sh, w, h, d)
        assertEquals(1, pole.pole); assertEquals(sh * 0.4f, pole.top, 0.5f)
        assertTrue(pole.cx > sw / 2 && pole.cx + pole.seatW / 2 < sw)
        val poleL = SwingPlace.of(PetConfig(swingPole = true, swingRight = false, swingY = 90), sw, sh, w, h, d)
        assertEquals(-1, poleL.pole); assertTrue(poleL.cx < sw / 2 && poleL.cx - poleL.seatW / 2 > 0)
        assertTrue(poleL.top + poleL.ropeLen < sh)                       // 太低會被拉回畫面裡
    }

    @Test fun musicNotesPaceSlowly() {
        val rest = listOf(PetState.IDLE)
        assertEquals(Pacing.REST_MS, Pacing.delayMs(rest, false, false, false))
        assertEquals(Pacing.FX_MS, Pacing.delayMs(rest, false, false, false, fx = true))
        assertEquals(Pacing.SWING_MS, Pacing.delayMs(rest, true, false, false, fx = true))
        assertEquals(Pacing.HIDDEN_MS, Pacing.delayMs(rest, false, false, true, fx = true))
        // 音符不算「一直重畫」的動畫（不會跑滿幀）
        assertTrue(!PetPainter.animated(PetConfig(), null, Pose.IDLE_A, Deco(music = 2)))
    }

    @Test fun v17MenuItemsAppear() {
        val old = PetConfig(menu = "remind,calc", menuKnown = "remind,calc,note,decide,water,feed,countdown,torch,marquee")
        val items = old.menuItems()
        assertTrue(MenuItem.TIMETABLE in items)
        assertTrue(MenuItem.GAME in items)
        assertEquals(8, PetConfig().periodTimes().size)
    }

    @Test fun memoReplacesRemindNoteCountdown() {
        // 舊的輪盤：記事放在三個裡第一個的位置，其他順序不變
        val old = PetConfig(menu = "calc,note,decide,remind,countdown,water", menuKnown = "remind,calc,note,decide,water,feed,countdown,torch,marquee,timetable,game")
        assertEquals(listOf(MenuItem.CALC, MenuItem.MEMO, MenuItem.DECIDE, MenuItem.WATER), old.menuItems())
        // 三個都拿掉的人：記事也不會自己跑回來
        val none = PetConfig(menu = "calc", menuKnown = "remind,calc,note,decide,water,feed,countdown,torch,marquee,timetable,game")
        assertEquals(listOf(MenuItem.CALC), none.menuItems())
        // 新安裝：記事在第一個
        assertEquals(MenuItem.MEMO, PetConfig().menuItems().first())
        assertTrue(MenuItem.FEED.needsPet && !MenuItem.MEMO.needsPet)
    }

    @Test fun homeworkDueDatesAndOrder() {
        val wed = LocalDate.of(2026, 12, 23)   // 星期三
        val courses = mapOf("1-1" to Course("數學"), "3-2" to Course("數學"), "5-3" to Course("英文"), "6-1" to Course("數學"))
        assertEquals(LocalDate.of(2026, 12, 28), HomeworkLogic.nextClassDate(courses, "數學", wed, 5))   // 下週一（週六不上）
        assertEquals(LocalDate.of(2026, 12, 26), HomeworkLogic.nextClassDate(courses, "數學", wed, 6))   // 有上週六
        assertEquals(LocalDate.of(2026, 12, 25), HomeworkLogic.nextClassDate(courses, "英文", wed, 5))
        assertEquals(wed.plusDays(7), HomeworkLogic.nextClassDate(courses, "體育", wed, 5))            // 課表上沒有

        val late = Homework(1, "國文", "作文", wed.minusDays(1))
        val tmr = Homework(2, "數學", "習作 p.32", wed.plusDays(1))
        val later = Homework(3, "英文", "單字", wed.plusDays(2))
        val done = Homework(4, "物理", "報告", wed.minusDays(3), done = wed)
        val sorted = HomeworkLogic.sorted(listOf(later, done, tmr, late), wed)
        assertEquals(listOf(1L, 2L, 3L, 4L), sorted.map { it.id })
        assertTrue(HomeworkLogic.overdue(late, wed) && !HomeworkLogic.overdue(done, wed))
        assertEquals("12/22（二）· 過期 1 天", HomeworkLogic.dueText(late, wed))
        assertEquals("12/24（四）· 還有 1 天", HomeworkLogic.dueText(tmr, wed))
        assertEquals("12/25（五）· 還有 2 天", HomeworkLogic.dueText(later, wed))
        assertEquals("12/23（三）· 今天", DateText.of(wed, wed))
        // 完成的隔天清掉
        assertEquals(4, HomeworkLogic.prune(sorted, wed).size)
        assertEquals(3, HomeworkLogic.prune(sorted, wed.plusDays(1)).size)
        assertEquals(setOf("國文", "數學", "英文"), HomeworkLogic.pendingCourses(sorted))
        // 紅點：繳交那天的那堂；那天沒這堂課就點這週第一格；完成的不點
        val dots = HomeworkLogic.dotKeys(courses + ("4-3" to Course("國文")) + ("2-1" to Course("物理")), sorted)
        assertEquals(setOf("4-3", "1-1", "5-3"), dots)
        assertEquals(3, HomeworkLogic.pending(sorted))
    }

    @Test fun homeworkReminderLines() {
        val wed = LocalDate.of(2026, 12, 23)
        val list = listOf(Homework(1, "數學", "習作 p.32", wed.plusDays(1)), Homework(2, "英文", "單字 L5", wed.plusDays(1)),
            Homework(3, "國文", "作文", wed.minusDays(1)), Homework(4, "數學", "考卷訂正", wed))
        assertEquals("📚 明天 12/24（四） 要交：\n數學 習作 p.32\n英文 單字 L5", HomeworkLogic.eveningLine(list, wed))
        assertNull(HomeworkLogic.eveningLine(list, wed.plusDays(3)))
        assertEquals("📚 今天 12/23（三） 要交：\n國文 作文　12/22（二）· 過期 1 天\n數學 考卷訂正", HomeworkLogic.morningLine(list, wed))
        assertEquals("📚 要交：考卷訂正", HomeworkLogic.classExtra(list, "數學", wed))
        assertNull(HomeworkLogic.classExtra(list, "英文", wed))
        // 完成的不提醒
        assertNull(HomeworkLogic.classExtra(list.map { it.copy(done = wed) }, "數學", wed))
        // 存檔：tab、換行不會壞掉
        val tricky = list + Homework(5, "", "有\t tab\n和換行", wed, done = wed)
        val back = HomeworkLogic.decode(HomeworkLogic.encode(tricky))
        assertEquals(5, back.size)
        assertEquals(list, back.take(4))
        assertEquals("有  tab 和換行", back[4].text); assertEquals(wed, back[4].done)
        assertEquals(emptyList<Homework>(), HomeworkLogic.decode(""))
    }

    @Test fun swingCardsShowHomework() {
        val now = 1_000_000L; val mid = now + 10 * 3600_000L
        val cards = SwingCards.build(Timetable.Slot(3, 610, Course("數學", "302")), listOf(now + 3600_000L to "健身"), now, mid, 600, listOf("數學 習作"))
        assertEquals(listOf(SwingCard.CLASS, SwingCard.HOMEWORK, SwingCard.REMIND), cards.map { it.kind })
        assertTrue(!SwingCards.soon(cards[1], 0))   // 作業卡不會晃
    }

    @Test fun handleSizes() {
        assertTrue(PetConfig(handleSize = 0).handleRadius() < PetConfig().handleRadius())
        assertTrue(PetConfig(handleSize = 2).handleRadius() > PetConfig().handleRadius())
        assertTrue(PetConfig(handleAlpha = 0).handleOpacity() < PetConfig(handleAlpha = 2).handleOpacity())
        assertTrue(PetConfig().handleOn && !PetConfig().stashed)
    }

    @Test fun wheelGlanceContent() {
        val wed = LocalDate.of(2026, 12, 23)
        val now = 1_000_000L; val mid = now + 8 * 3600_000L
        val notes = listOf(Note(1, "最新"), Note(2, "買牛奶"), Note(3, "舊的"))
        val hw = listOf(Homework(1, "國文", "作文", wed.minusDays(1)), Homework(2, "數學", "習作", wed.plusDays(1)),
            Homework(3, "英文", "單字", wed.plusDays(2)), Homework(4, "物理", "報告", wed.plusDays(5)), Homework(5, "化學", "完成的", wed, done = wed))
        val rs = listOf(now - 1 to "過了", now + 3600_000L to "喝水", now + 60_000L to "伸展", now + 7200_000L to "健身", mid + 1 to "明天")
        val g = WheelSideLogic.glance(notes, 2, rs, hw, wed, now, mid)
        assertEquals(listOf("📌 買牛奶", "最新"), g.notes.map { it.text })
        assertEquals(2, g.reminders.size)
        assertTrue(g.reminders[0].text == "伸展" && g.reminders[1].text == "喝水")
        assertEquals(listOf("國文 作文", "數學 習作", "英文 單字"), g.homework.map { it.text })
        assertEquals(listOf("12/22（二）· 過期 1 天", "12/24（四）· 還有 1 天", "12/25（五）· 還有 2 天"), g.homework.map { it.sub })
        assertTrue(g.reminders[0].sub!!.startsWith("12/23（三）") && g.reminders[0].sub!!.endsWith("· 今天"))
        assertEquals(listOf(true, false, false), g.homework.map { it.late })
        assertTrue(WheelSideLogic.glance(emptyList(), -1, emptyList(), emptyList(), wed, now, mid).isEmpty)
    }

    @Test fun timetablePeekAndEditSpot() {
        val courses = mapOf("3-1" to Course("英文"), "3-2" to Course("數學"), "3-4" to Course("物理"), "2-1" to Course("國文"))
        val times = Timetable.DEFAULT_TIMES.take(8)
        val slots = Timetable.todaySlots(courses, times, 3)
        assertEquals(listOf(1, 2, 4), slots.map { it.period })
        assertEquals(2, Timetable.current(slots, times[1] + 10)?.period)    // 上課中
        assertEquals(4, Timetable.current(slots, times[2] + 10)?.period)    // 第 3 節沒課：下一節
        assertNull(Timetable.current(slots, 23 * 60))
        // ✏️ 在課表按鈕往圓心一半的地方；在那裡算 ✏️，在按鈕上不算
        val n = 7; val ti = 5
        val (ex, ey) = WheelSideLogic.editSpot(ti, n, true)
        assertTrue(WheelSideLogic.onEdit(ex + 5, ey - 5, ti, n, true))
        val (bx, by) = wheelSlot(ti, n, true)
        assertTrue(!WheelSideLogic.onEdit(bx, by, ti, n, true))
        assertEquals(ti, wheelHit(bx, by, n, true, 1))
        assertEquals(-1, wheelHit(ex, ey, n, true, 1))                    // ✏️ 的位置不會選到按鈕
        assertTrue(!WheelSideLogic.onEdit(ex, ey, -1, n, true))
    }

    @Test fun homeworkSubjectsAndDue() {
        val courses = mapOf("2-1" to Course("國文"), "1-3" to Course("英文"), "1-1" to Course("數學"), "1-2" to Course("數學"), "3-1" to Course(""))
        assertEquals(listOf("數學", "英文", "國文"), HomeworkLogic.subjects(courses))
        val today = LocalDate.of(2026, 12, 23); val next = LocalDate.of(2026, 12, 28)
        assertEquals(next, HomeworkLogic.pickDue(0, today, next, 1, 1))
        assertEquals(today.plusDays(1), HomeworkLogic.pickDue(1, today, next, 1, 1))
        assertEquals(LocalDate.of(2027, 1, 5), HomeworkLogic.pickDue(2, today, next, 1, 5))       // 已經過了：明年
        assertEquals(LocalDate.of(2027, 2, 28), HomeworkLogic.pickDue(2, today, next, 2, 31))     // 2 月沒有 31 號
        assertEquals(LocalDate.of(2026, 12, 30), HomeworkLogic.pickDue(2, today, next, 12, 30))
    }

    @Test fun wheelCardNeverCoversButtons() {
        // 一般手機、輪盤在畫面右邊：重點卡一定放在側邊
        val lay = WheelSideLogic.sideLayout(354f, 400f, 8, true, 393f, 852f)
        assertTrue("側邊 $lay", lay.glance != null && lay.glance!!.w <= 170f && lay.glance!!.x < 100f)
        assertTrue("整週要寬 ${lay.week}", lay.week != null && lay.week!!.w >= 260f)
    }

    @Test fun reportDoneAndReminders() {
        val today = LocalDate.of(2026, 12, 21)   // 週一
        var r = Report(1, "自然", "植物觀察報告", today.plusDays(3))
        assertEquals("12/24（四）· 還有 3 天", ReportLogic.dueText(r, today))
        assertEquals(listOf("📑 自然 植物觀察報告 12/24（四）· 還有 3 天"), ReportLogic.morningLines(listOf(r), today))
        // 只有剩 3 天、1 天、當天會提醒
        assertTrue(ReportLogic.morningLines(listOf(r), today.plusDays(1)).isEmpty())
        assertTrue(ReportLogic.morningLines(listOf(r), today.plusDays(2)).first().contains("還有 1 天"))
        assertTrue(ReportLogic.morningLines(listOf(r), today.plusDays(3)).first().endsWith("· 今天"))
        assertTrue(ReportLogic.overdue(r, today.plusDays(4)))
        assertEquals("12/24（四）· 過期 1 天", ReportLogic.dueText(r, today.plusDays(4)))
        assertEquals("12/24（四）", ReportLogic.dayText(r.due))
        // 勾起來：完成、不提醒、隔天清掉；再勾一次取消
        r = ReportLogic.toggle(r, today)
        assertTrue(r.complete); assertEquals(today, r.done)
        assertEquals("完成", ReportLogic.dueText(r, today))
        assertTrue(ReportLogic.morningLines(listOf(r), today.plusDays(3)).isEmpty())
        assertEquals(1, ReportLogic.prune(listOf(r), today).size)
        assertEquals(0, ReportLogic.prune(listOf(r), today.plusDays(1)).size)
        assertEquals(null, ReportLogic.toggle(r, today).done)
    }

    @Test fun reportNthClass() {
        val today = LocalDate.of(2026, 12, 21)   // 週一
        val c = mapOf("2-1" to Course("自然"), "4-3" to Course("自然"), "1-1" to Course("國文"))
        assertEquals(LocalDate.of(2026, 12, 22), ReportLogic.nthClassDate(c, "自然", today, 5, 1))   // 週二
        assertEquals(LocalDate.of(2026, 12, 24), ReportLogic.nthClassDate(c, "自然", today, 5, 2))   // 週四
        assertEquals(LocalDate.of(2026, 12, 29), ReportLogic.nthClassDate(c, "自然", today, 5, 3))   // 下週二
        // 今天（週一）有國文：從明天算，第 1 次是下週一
        assertEquals(LocalDate.of(2026, 12, 28), ReportLogic.nthClassDate(c, "國文", today, 5, 1))
        // 課表上沒有：當作 n 週後
        assertEquals(today.plusWeeks(2), ReportLogic.nthClassDate(c, "美術", today, 5, 2))
    }

    @Test fun reportSortEncodeAndHomework() {
        val today = LocalDate.of(2026, 12, 21)
        val a = Report(1, "國文", "讀書心得", today.plusDays(5))
        val late = Report(2, "", "社會專題", today.minusDays(1))
        val done = Report(3, "英文", "Poster", today.plusDays(1), today)
        assertEquals(listOf(2L, 1L, 3L), ReportLogic.sorted(listOf(done, a, late), today).map { it.id })
        assertEquals(2, ReportLogic.pending(listOf(a, late, done)))
        val weird = Report(4, "自然\t", "題目\n第二行", today)
        val back = ReportLogic.decode(ReportLogic.encode(listOf(a, late, done, weird)))
        assertEquals(listOf(a, late, done), back.take(3))
        assertEquals("題目 第二行", back[3].title)
        // 舊格式（有步驟欄）也讀得懂：第 7 欄是完成日
        val old = ReportLogic.decode("9\t自然\tX\t2026-12-30\t找資料|寫初稿\t0,1\t2026-12-21\n10\t\tY\t2026-12-30\t找資料\t\t")
        assertEquals(LocalDate.of(2026, 12, 21), old[0].done); assertEquals(null, old[1].done)
        // 課表紅點、鞦韆卡片：沒完成的當作同一天要交的作業
        val hw = ReportLogic.asHomework(listOf(a, done))
        assertEquals(1, hw.size); assertEquals("國文", hw[0].course); assertEquals(a.due, hw[0].due)
        assertEquals(today.plusDays(7), ReportLogic.nextWeek(today))
    }

    @Test fun glanceShowsReports() {
        val today = LocalDate.of(2026, 12, 21)
        val g = WheelSideLogic.glance(emptyList(), -1, emptyList(), emptyList(), today, 0L, 1L,
            listOf(Report(1, "自然", "植物觀察報告", today.plusDays(3)), Report(2, "", "專題", today.minusDays(2))))
        assertEquals(2, g.reports.size)
        assertTrue(g.reports[0].late)
        assertEquals("自然 植物觀察報告", g.reports[1].text)
        assertEquals("12/24（四）· 還有 3 天", g.reports[1].sub)
        assertTrue(!g.isEmpty)
    }

    @Test fun peekKeepsGlanceApart() {
        // 看課表時：整週課表全寬放上下大的那邊，重點卡跟它不能疊到，也不能蓋到按鈕
        for (sc in listOf(0.8f, 1f, 1.5f)) for (sw in listOf(360f, 393f, 412f, 600f)) for (sh in listOf(640f, 760f, 852f)) for (n in 3..10) for (fanLeft in listOf(true, false)) {
            val r = wheelRadius(n).value
            for (cx in listOf(if (fanLeft) sw - 40f else 40f, sw / 2)) for (cy in listOf(r + 40f, sh / 2, sh - r - 30f)) {
                val lay = WheelSideLogic.sideLayout(cx, cy, n, fanLeft, sw, sh, sc)
                val spots = listOfNotNull(lay.week, lay.glance)
                for (c in spots) {
                    assertTrue("夠大 $c", c.w >= 72f && c.maxH >= 70f)
                    assertTrue("在畫面內 $c", c.x >= 0f && c.x + c.w <= sw + 0.5f && c.y >= 0f && c.y + c.maxH <= sh + 0.5f)
                    for (k in 0 until n) {
                        val (bx, by) = wheelSlot(k, n, fanLeft)
                        val l = cx + bx - 31f; val t = cy + by - 26f
                        assertTrue("蓋到第 $k 顆 $sw $sh $n $fanLeft $cx $cy $c", !(l < c.x + c.w && l + 62f > c.x && t < c.y + c.maxH && t + 52f > c.y))
                    }
                }
                val w = lay.week; val g = lay.glance
                if (w != null && g != null) assertTrue("兩張疊到 $w $g", !(g.x < w.x + w.w && g.x + g.w > w.x && g.y < w.y + w.maxH && g.y + g.maxH > w.y))
            }
        }
    }

    @Test fun glanceShowsCountdowns() {
        val today = LocalDate.of(2026, 12, 21)
        val cs = listOf(
            Countdown(1, "畢業", today.plusDays(120), false),
            Countdown(2, "生日", today.plusDays(23), false),
            Countdown(3, "段考", today.plusDays(5), false),
            Countdown(4, "聖誕", LocalDate.of(2025, 12, 21), true),   // 每年重複，今天
            Countdown(5, "過了", today.minusDays(1), false),
        )
        val g = WheelSideLogic.glance(emptyList(), -1, emptyList(), emptyList(), today, 0L, 1L, emptyList(), cs)
        assertEquals(listOf("聖誕 🎉", "段考"), g.countdowns.map { it.text })
        assertEquals(listOf("12/21（一）· 今天", "12/26（六）· 還有 5 天"), g.countdowns.map { it.sub })
        assertTrue(!g.isEmpty)
        val g30 = WheelSideLogic.glance(emptyList(), -1, emptyList(), emptyList(), today, 0L, 1L, emptyList(), listOf(Countdown(1, "x", today.plusDays(30), false), Countdown(2, "y", today.plusDays(31), false)))
        assertEquals(listOf("1/20（三）· 還有 30 天"), g30.countdowns.map { it.sub })
    }

    @Test fun glanceStaysAtSideWhenRoomy() {
        // 寵物（把手）在右邊的一般手機：重點卡在左邊側欄，整週課表在上或下，兩張不重疊
        for (sh in listOf(760f, 852f)) for (cy in listOf(300f, 400f, 500f)) {
            val lay = WheelSideLogic.sideLayout(340f, cy, 8, true, 393f, sh)
            val g = lay.glance!!; val w = lay.week!!
            assertTrue("側邊 $g", g.x == 10f && g.w < 200f)
            assertTrue(!(g.y < w.y + w.maxH && g.y + g.maxH > w.y))
        }
    }

    @Test fun glanceScaleWidensSideCard() {
        val small = WheelSideLogic.sideLayout(560f, 400f, 8, true, 600f, 852f, 0.8f)
        val big = WheelSideLogic.sideLayout(560f, 400f, 8, true, 600f, 852f, 1.5f)
        assertTrue("${small.glance} ${big.glance}", big.glance!!.w > small.glance!!.w)
        // 再大也不會超過側邊的空間（不蓋到按鈕）：寬度上限 = maxScale 時的寬度
        val max = WheelSideLogic.sideLayout(560f, 400f, 8, true, 600f, 852f, big.maxScale)
        assertEquals(max.glance!!.w, big.glance!!.w, 0.01f)
        assertEquals(100, PetConfig().glanceScale)
        assertEquals(130, PetConfig(glanceScale = 130).toMap()["glanceScale"])
    }

    @Test fun hideOnShotSetting() {
        assertTrue(PetConfig().hideOnShot)
        assertEquals(false, PetConfig(hideOnShot = false).toMap()["hideOnShot"])
    }

    @Test fun newSettingsRoundTrip() {
        val c = PetConfig(ttPeek = false, ttEditBtn = false, reportRemind = false)
        val m = c.toMap()
        assertEquals(false, m["ttPeek"]); assertEquals(false, m["ttEditBtn"]); assertEquals(false, m["reportRemind"])
        val d = PetConfig()
        assertTrue(d.ttPeek && d.ttEditBtn && d.reportRemind)
        assertEquals(5, listOf(MemoTabs.HOMEWORK, MemoTabs.REPORT, MemoTabs.REMIND, MemoTabs.NOTE, MemoTabs.COUNTDOWN).distinct().size)
        assertEquals(1, MemoTabs.REPORT)
    }

    @Test fun weekPeekRows() {
        val c = mapOf("1-1" to Course("國文"), "3-6" to Course("美術"), "6-8" to Course("社團"))
        assertEquals(6, WheelSideLogic.weekRows(c, 5, 8))
        assertEquals(8, WheelSideLogic.weekRows(c, 6, 8))
        assertEquals(4, WheelSideLogic.weekRows(mapOf("1-1" to Course("國文")), 5, 8))
        assertEquals(4, WheelSideLogic.weekRows(emptyMap(), 5, 8))
    }
}
