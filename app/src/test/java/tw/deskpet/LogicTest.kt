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

    @Test fun climbGameBouncesAndScores() {
        // 簡單的自動玩家可以爬好幾層，分數就是爬到的層數
        val g = demoClimb(180f, 25f)
        assertTrue("floor=${g.floor}", g.floor >= 10)
        // 什麼都不做：一直在地板上彈，畫面往上捲過去就結束
        val idle = ClimbGame(180f, 1)
        var t = 0f
        while (!idle.over && t < 120f) { idle.tick(1 / 60f, 0); t += 1 / 60f }
        assertTrue(idle.over)
        assertTrue(ClimbGame.Event.OVER in idle.events)
        // 一般彈跳要跳得到下一階
        val h = ClimbGame.BOUNCE * ClimbGame.BOUNCE / (2 * ClimbGame.G)
        assertTrue(h > ClimbGame.GAP * 1.3f)
        // 越玩越快
        assertTrue(g.scrollSpeed() > ClimbGame(180f, 2).scrollSpeed())
    }

    @Test fun climbGameSpikeHurts() {
        val g = ClimbGame(180f, 5)
        // 把地板換成尖刺：踩到扣一顆心，之後 1 秒內不會再扣
        val floor = g.steps.first()
        g.steps[0] = ClimbGame.Step(0, floor.x, floor.y, floor.w, ClimbGame.Kind.SPIKE)
        var t = 0f
        while (g.hp == ClimbGame.MAX_HP && t < 5f) { g.tick(1 / 60f, 0); t += 1 / 60f }
        assertEquals(ClimbGame.MAX_HP - 1, g.hp)
        assertTrue(ClimbGame.Event.HURT in g.events)
    }

    @Test fun gameRewardAndHiScores() {
        assertEquals(0, GameReward.points(9))
        assertEquals(3, GameReward.points(35))
        assertEquals(5, GameReward.points(200))
        assertEquals(2, GameReward.grant(50, 13))            // 一天最多 15
        assertEquals(0, GameReward.grant(50, 15))
        val (l1, r1) = GameReward.insert(listOf(30, 20, 10), 25)
        assertEquals(listOf(30, 25, 20, 10), l1); assertEquals(1, r1)
        val (l2, r2) = GameReward.insert(listOf(50, 40, 30, 20, 10), 5)
        assertEquals(listOf(50, 40, 30, 20, 10), l2); assertEquals(-1, r2)
        assertEquals(0, GameReward.insert(listOf(50, 40, 30, 20, 10), 60).second)
        assertEquals(-1, GameReward.insert(emptyList(), 0).second)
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
}
