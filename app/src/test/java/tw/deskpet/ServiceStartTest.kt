package tw.deskpet

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
/** 按「放出寵物」：服務啟動、建立寵物視窗不能炸（v2.2 曾經因為 WindowManager 包裝層閃退） */
class ServiceStartTest {
    @Test fun startsWithoutCrash() {
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        val c = Robolectric.buildService(PetService::class.java).create()
        c.startCommand(0, 1)
        org.robolectric.shadows.ShadowLooper.idleMainLooper(3, java.util.concurrent.TimeUnit.SECONDS)
        // 截圖隱身：藏起來再出現，不能炸
        ShotGuard.listener!!.invoke(true)
        org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        ShotGuard.listener!!.invoke(false)
        c.destroy()
    }
}
