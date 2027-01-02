# 排行榜實作驗證紀錄

## 已完成

- Android 1.2.0 / versionCode 11 Debug APK 建置成功。
- `:app:testDebugUnitTest` 通過 13 項測試，其中 11 項既有遊戲規則、2 項 UUIDv7 時間與唯一性。
- `supabase/npm test` 通過 9 項測試。PGlite 執行實際 PostgreSQL migration 與函式，涵蓋權限、改名、去重、更新最高分、模式及遊戲分隔、1/2/2/4 同分排名、榜外自己的第 54 名、限流及清理。
- Edge handler 以 mock Auth／RPC 驗證身分驗證、拒絕冒用 body UID、secret header 使用方式、名稱及串流大小限制。
- 使用提供的 publishable key 讀取正式專案 `/auth/v1/settings`；初次檢查匿名登入為 false，管理者開啟後再次確認為 true，註冊未關閉。
- `git diff --check` 通過。

Android 建置使用已快取的 Gradle 8.11.1、JDK 17 與 SDK 35，符合既有 AGP 8.9.1 的要求。
原先 Gradle 8.13 全域快取 metadata 錯誤，沒有為此刪除共用快取或變更專案依賴版本。

## 尚未完成

- Turnstile 帳號／widget／受控 HTTPS 頁面設定與配置後的 App 建置（目前決定暫緩，先小規模測試）。
- 備份還原及代表性資料量的容量測量。
- Android 訪客登入、網路中斷／重試、Keystore 保存、CAPTCHA 與兩機排名驗證。

排行榜後端已部署並通過 HTTP 驗收，現有 APK 可連線已啟用的匿名 Auth。1.2.0 已以保留資料的方式更新安裝到 PCCT00 與 m8，確認版本為 versionCode 11、啟動成功，首頁均有世界排行榜入口；PCCT00 原有本機最高分 760 仍保留。檢查的近期 AndroidRuntime 紀錄未出現崩潰。

上述安裝與啟動檢查不代表手機上的登入、提交或排名流程已通過。Turnstile 暫緩接入，Supabase CAPTCHA 維持關閉以支援現有版本；目前適合小規模測試，擴大發行前再評估匿名註冊濫用與免費額度風險。

## 正式部署與 HTTP 驗收

- 已確認組織使用 Free；沿用 `qcbbvflgvqkwzdkdxjka`，沒有建立新專案或付費 branch。
- migration `20270102152058_leaderboard_initial`、`20270102152355_leaderboard_daily_cleanup` 已套用，local 檔名與正式 migration history 對齊。
- Edge Function `leaderboard` version 1，狀態 ACTIVE；平台 verify_jwt=false，但 handler 以 Auth `/user` 驗證每個玩家 JWT。
- 7 個私有資料表均啟用 RLS；anon／authenticated 無權執行管理 RPC，service_role 可執行。
- Supabase security issues 僅回報 7 項資訊等級的「RLS enabled without policy」，這是私有表拒絕所有 client 直接存取的預期設計。未新增 allow policy 來消除這些訊息。
- 兩個真實匿名 Auth sessions 的隔離測試通過：未登入拒絕、首次提交、冪等重送、內容衝突、低分不覆寫、同分排名、模式／週榜分開、公開欄位、改名跨玩家可見、24 小時冷卻、訪客 JWT 直接呼叫管理 RPC 被拒絕。
- 測試使用獨立 `ceramic_hex_acceptance_20270102` game。已確認測試 profiles、submissions、best_scores、Auth sessions 全為 0，隨後刪除僅本次建立的兩個 Auth 使用者與測試 game；正式 `ceramic_hex` 榜單維持 0 筆測試成績。
- `leaderboard-cleanup` 每日 UTC 03:17 排程已啟用，手動執行清理函式成功。實際未來的排程觸發仍需由維運觀察。
- HTTP 驗收報告位於被 Git 忽略的 `.android-local/leaderboard-live/report.json`；不含 access token 或 refresh token。

驗收腳本初版未處理 logout 的空白 204 回應，曾將清理標成需確認；已修正 helper，並以資料庫查詢確認登出、資料刪除與最終使用者清理均完成。
