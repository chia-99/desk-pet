package tw.deskpet

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 從分類頁返回首頁時，首頁要停在原本捲到的位置 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w393dp-h600dp-xhdpi")
class ScrollKeepTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun backKeepsHomeScroll() {
        PetData.load(rule.activity)
        rule.setContent {
            var cfg by remember { mutableStateOf(PetConfig()) }
            PetTheme { SettingsApp(cfg, { cfg = it }, canDraw = true) }
        }
        rule.onNodeWithText("資料").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("App").performClick()
        rule.onNodeWithText("外觀主題").assertIsDisplayed()       // 分類頁從頂端開始
        rule.onNodeWithText("‹ 返回").performClick()
        rule.onNodeWithText("資料").assertIsDisplayed()           // 回來還在下面
        rule.onNodeWithText("放出寵物！").assertIsNotDisplayed()
    }
}
