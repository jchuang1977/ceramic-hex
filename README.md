# 陶磚工作室

原生 Android 六角旋轉消除遊戲，使用 Kotlin 與 Jetpack Compose，支援 Android 8.0（API 26）以上。現行版本為 1.0.2。

## 玩法

按左右鍵，每次旋轉六角盤 60°，接住滑入的陶磚。三片以上相連的同色陶磚會一起消除。同側相鄰層，以及相鄰兩邊的同一層，都可以相連。

消除後向內補位並檢查連鎖，最後判定溢出。每邊最多容納五片，連鎖可獲得額外分數。

## 功能

- 陶磚工作室美術、色彩與紋樣辨識。
- 落點與消除預覽、逐步加速的經典模式。
- 本機最高分、背景暫停與離線續局。
- 放棄本局確認。
- 可逐步查看的同側、跨邊、隔色與連鎖玩法圖解。

## 建置

使用 JDK 17、Android SDK 35 與專案內的 Gradle Wrapper。

Debug 建置使用本機的 `signing/debug.keystore`，別名為 `androiddebugkey`，密碼為 Android 標準 Debug 密碼 `android`。開發金鑰與存檔均由 Git 忽略。

既有安裝的更新需使用相同開發金鑰。新開發環境請將自己的 Debug keystore 放到上述路徑，再執行以下命令。

```powershell
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest
```

APK 輸出於 `app/build/outputs/apk/debug/app-debug.apk`。

## 程式結構

- `game/CeramicGame.kt` 管理盤面、出塊、消除、連鎖與計分。
- `CeramicViewModel.kt` 管理遊戲畫面狀態。
- `data/GameStore.kt` 保存本機進度與紀錄。
- `ui/` 提供棋盤、主畫面及互動玩法圖解。

## 已執行驗證

七項規則單元測試通過，涵蓋同側與跨邊消除、旋轉、同時落塊、連鎖、溢出及確定性。

經典遊戲流程曾於 HTC m8 與 OPPO PCCT00 實機驗證。1.0.2 的圖解捲動、同側消除結果、兩波連鎖結果及關閉返回已於 m8 驗證。
