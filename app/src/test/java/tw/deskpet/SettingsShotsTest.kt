package tw.deskpet

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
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
}
