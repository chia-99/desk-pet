# 桌寵 DeskPet

Android 懸浮桌寵：一隻像素螃蟹會在桌面和其他 App 上走來走去。

![動作一覽](docs/sprites.png)

## 玩法
- **點一下**：開心跳起來，隨機說一句台詞
- **按住拖曳**：拖到任何地方；甩出去會飛，撞牆會彈
- **放著不管**：會閒晃、自言自語，太久會睡著（冒 Zzz）
- 通知列可以「收起來」

## 可以自訂的東西
- 外觀：內建像素螃蟹（10 種顏色 + 色相微調），或匯入自己的圖片（建議去背 PNG、面朝左，會自動加彈跳／擠壓／翻面動畫）
- 大小、不透明度、同時出現的數量（1–5 隻）
- 走路速度、活潑度、重力開關、會不會睡覺、會不會自言自語
- 名字、台詞（一行一句）

設定改了會即時套用到正在跑的寵物上。

## 建置
```
gradle assembleRelease          # APK 在 app/build/outputs/apk/release/
gradle testDebugUnitTest        # 單元測試
gradle testDebugUnitTest -Dshots=1   # 另外輸出截圖到 screenshots/
```
需要 Android SDK（compileSdk 35），minSdk 26（Android 8.0）。
第一次開啟要允許「顯示在其他應用程式上層」權限。

## 程式結構
- `PetBrain.kt`：行為狀態機與物理（純 Kotlin，有單元測試）
- `CrabSprite.kt`：像素螃蟹的字元圖與繪製
- `PetPainter.kt`：畫螃蟹或自訂圖片
- `PetService.kt`：前景服務，管理懸浮視窗、拖曳、對話泡泡
- `MainActivity.kt`：設定頁與即時預覽
- `PetConfig.kt`：所有設定
