package tw.deskpet

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 只在設了 -Dshots=1 時跑：設定首頁與每個分類，淺色＋深色 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h1700dp-xhdpi")
class SettingsShotsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val dir get() = File(System.getProperty("shotsDir") ?: "build/shots").apply { mkdirs() }

    @Test fun pages() {
        if (System.getProperty("shots") == null) return
        PetData.load(rule.activity)
        PetData.affection = 72
        var page by mutableStateOf<Page?>(null)
        var helpTab by mutableStateOf<Int?>(null)
        var dark by mutableStateOf(false)
        rule.setContent {
            var cfg by androidx.compose.runtime.remember { mutableStateOf(PetConfig(quiet = true)) }
            PetTheme(dark) {
                androidx.compose.runtime.key(page, dark, helpTab) {
                    SettingsApp(cfg, { cfg = it }, canDraw = true, a11yOn = false, startPage = page, startHelp = helpTab)
                }
            }
        }
        for (d in listOf(false, true)) for (p in listOf<Page?>(null) + Page.entries) {
            dark = d; page = p
            rule.mainClock.advanceTimeBy(800)
            rule.waitForIdle()
            val view = rule.activity.window.decorView
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            rule.runOnUiThread { view.draw(Canvas(bmp)) }
            val name = "settings_" + (p?.name?.lowercase() ?: "home") + if (d) "_dark" else ""
            File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        // 第一次打開的權限引導（螢幕截圖用另一個測試）
        // 使用說明書：功能教學、更新日誌
        page = null; dark = false
        for (t in 0..1) {
            helpTab = t
            rule.mainClock.advanceTimeBy(800)
            rule.waitForIdle()
            val view = rule.activity.window.decorView
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            rule.runOnUiThread { view.draw(Canvas(bmp)) }
            File(dir, "help_$t.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun onboarding() {
        // 舊使用者（已經有設定）不會跳出引導，新安裝會
        val prefs = PetConfig.prefs(rule.activity)
        prefs.edit().clear().commit()
        assertFalse(PetConfig.load(prefs).onboarded)
        prefs.edit().putInt("size", 6).commit()
        assertTrue(PetConfig.load(prefs).onboarded)
        PetConfig(onboarded = false).save(prefs)
        assertFalse(PetConfig.load(prefs).onboarded)
        prefs.edit().clear().commit()

        if (System.getProperty("shots") == null) return
        var step by mutableStateOf(0)
        var perms by mutableStateOf(Perms(notify = false, overlay = false, battery = false, a11y = false, exact = false))
        rule.setContent {
            PetTheme(false) {
                androidx.compose.material3.Surface {
                    androidx.compose.runtime.key(step, perms) { Onboarding(PetConfig(), perms, {}, {}, {}, {}, {}, startStep = step) {} }
                }
            }
        }
        for (k in 0..6) {
            step = k
            perms = if (k == 3) perms.copy(overlay = false) else perms.copy(notify = k > 1, overlay = k > 3 || k == 6)
            rule.mainClock.advanceTimeBy(800)
            rule.waitForIdle()
            val view = rule.activity.window.decorView
            val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            rule.runOnUiThread { view.draw(Canvas(bmp)) }
            File(dir, "onboard_$k.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
