package tw.deskpet

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 只在設了 -Dshots=1 時跑，用來產生截圖檢查畫面 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h2300dp-xhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val dir get() = File(System.getProperty("shotsDir") ?: "build/shots").apply { mkdirs() }
    private fun save(bmp: Bitmap, name: String) =
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

    @Test fun screens() {
        if (System.getProperty("shots") == null) return
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        rule.runOnUiThread { view.draw(Canvas(bmp)) }
        save(bmp, "1_settings")

        // 所有動作 × 幾種顏色的一覽表
        val px = 12f
        val poses = Pose.entries
        val colors = listOf(PetConfig.COLORS[0], PetConfig.COLORS[4], PetConfig.COLORS[6])
        val cw = (CrabSprite.W + 2) * px; val ch = (CrabSprite.H + 2) * px
        val sheet = Bitmap.createBitmap((cw * poses.size).toInt(), (ch * (colors.size + 2)).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet); c.drawColor(Color.rgb(241, 236, 228))
        colors.forEachIndexed { r, col ->
            poses.forEachIndexed { i, pose -> CrabSprite.draw(c, pose, i * cw + px, r * ch + px, px, col) }
        }
        poses.forEachIndexed { i, pose -> CrabSprite.draw(c, pose, i * cw + px, colors.size * ch + px, px, 0, 1, "penguin") }
        poses.forEachIndexed { i, pose -> CrabSprite.draw(c, pose, i * cw + px, (colors.size + 1) * ch + px, px, PetConfig.COLORS[1], 1, "snowman") }
        save(sheet, "2_sprites")
    }
}
