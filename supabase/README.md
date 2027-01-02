# Supabase 排行榜部署與維運

App 版本 1.2.0，遊戲 `ceramic_hex`，模式 `classic`／`sprint`，規則版本 1。
這裡包含可部署的後端與 Android 接入程式；提供的 publishable key 只能供 App 呼叫，不能部署資料庫或後端。

## 本次專案設定

- Project URL：`https://qcbbvflgvqkwzdkdxjka.supabase.co`
- Project reference：`qcbbvflgvqkwzdkdxjka`
- App 公開金鑰設定位於 `data/LeaderboardRepository.kt`，未包含管理金鑰。
- 已透過 Supabase 外掛完成正式資料庫 migration 與 `leaderboard` Edge Function 部署（version 1 / ACTIVE）。
- 已讀取 Auth settings 確認匿名登入為啟用狀態。
- 已建立每日 UTC 03:17 的 `leaderboard-cleanup` 排程。
- 已使用兩個真實訪客與隔離測試榜完成 HTTP 驗收，所有臨時使用者與測試榜資料均已清除，正式榜沒有測試分數。
- 以下初始化步驟供新環境重建使用；本專案已完成的 migration 不要重複執行。

## 管理者需要完成的步驟

1. 登入 Supabase Dashboard，進入上述專案，確認 Billing 為 Free。
2. 在 Authentication 的 Sign In / Providers 設定中開啟 Anonymous Sign-ins。確認使用者註冊未關閉。
3. 先在測試專案驗證 migration。若此專案沒有既存排行榜，使用 SQL Editor 執行 `migrations/20270102152058_leaderboard_initial.sql`。
   SQL 在交易中建立全新 `leaderboard_private` 資料表及 `public.leaderboard_api` 函式，沒有刪除既有表。
   只執行一次；重複執行會因物件已存在而回滾，不要為重跑而刪除正式資料。
4. 部署 `functions/leaderboard/index.ts` 和同目錄的 `validation.ts`。
   若 Dashboard 編輯器不支援多檔案部署，使用 Supabase CLI。管理登入只在本人終端完成，不將 token 貼入聊天或 repo。

```powershell
# 在 ceramic-hex 專案根目錄，先安裝官方 Supabase CLI（若尚未安裝）
supabase login
supabase link --project-ref qcbbvflgvqkwzdkdxjka
supabase functions deploy leaderboard --project-ref qcbbvflgvqkwzdkdxjka
```

`config.toml` 的 `verify_jwt=false` 是為了避免平台舊式 JWT gate 阻擋新式簽章。
handler 每次都呼叫 `/auth/v1/user` 驗證玩家 JWT，然後才進入資料庫。
不可刪掉 handler 的驗證，也不可改為單純 decode JWT。

5. Edge 環境需有 `SUPABASE_URL`、服務端管理金鑰與 Auth 用的公開金鑰。
   Supabase 託管環境一般會提供 `SUPABASE_SERVICE_ROLE_KEY` 和 `SUPABASE_ANON_KEY`。
   若專案採新式金鑰或停用舊式金鑰，於 Dashboard 的 Functions Secrets 設定
   `LEADERBOARD_SECRET_KEY` 與 `LEADERBOARD_PUBLISHABLE_KEY`，handler 會優先使用它們。
   secret key 只放服務端；Android、GitHub 和靜態驗證頁都不能放。
6. 完成下節 CAPTCHA 設定，再公開發行。受控測試期可先只測匿名 Auth，正式版不應省略防濫用。
7. 在兩個測試安裝上完成同意、連線、遊玩新局、同步、查榜及改名。不要將任意測試分數送進正式榜。

## 免費 Turnstile 驗證頁

1. 申請 Cloudflare 帳號，建立 Turnstile widget，限制允許的頁面 hostname。
2. 複製 `captcha/index.html`，將 `REPLACE_WITH_PUBLIC_TURNSTILE_SITE_KEY` 換成 widget 的公開 site key。
3. 將這個靜態檔部署到自己控制的 HTTPS 靜態託管服務，例如 Cloudflare Pages 的免費網域；不需要購買自訂網域。
4. 在 Supabase Auth 的 Bot and Abuse Protection 選擇 Turnstile，設定 widget 的 secret。
5. 建置 App 時指定實際頁面 URL：

```powershell
.\gradlew.bat assembleDebug -PleaderboardCaptchaUrl=https://你的頁面.pages.dev/
```

Android 會在 Auth 要求 CAPTCHA 時顯示「完成防濫用驗證」，以 WebView 開啟指定 HTTPS 頁面。
頁面回傳 `ceramichex://captcha?token=...`，由該 WebView 攔截後送給 Supabase Auth。
主框架導覽限制於設定的 hostname，沒有 JavaScript bridge，沒有放寬 TLS 或檔案存取。
token 只留記憶體，單次 signup 使用後即清除。

沒有指定 URL 的建置會明確顯示驗證尚未設定，不會繞過 CAPTCHA。
Turnstile 在 m8 舊版 Android System WebView 的相容性、實際 widget hostname、挑戰完成及 token 回傳，必須實機測試後才可公開。

## API 與資料安全

Android 對 `/functions/v1/leaderboard` 發送 POST JSON，附 publishable key 與玩家 access token。
支援 action `player`、`rename`、`submit`、`board`、`delete`；欄位與回傳可參考 repository 與測試。
所有私有表都開啟 RLS，沒有 client 角色的資料權限。
`public.leaderboard_api` 只授權 `service_role`，不能直接從 App 以訪客 JWT 呼叫。

- 後端從驗證結果取得 UID，忽略 client 偽造的 user_id。
- 字元長度由 Edge 的 Intl.Segmenter 計算 grapheme clusters，2–12 字元，允許同名。
- 改名冷卻 24 小時，初始自動名稱後第一次改名立即允許。
- 分數只接受非負整數；六角消消樂必須為 10 的倍數。經典上限 100,000,000，極速上限 1,000,000，屬於基本濫用門檻，應依真實遊玩數據調整。
- match ID 使用 UUIDv7，產生於結算；首次提交容許最近 7 天及最多 5 分鐘時鐘超前。
- 同 UID／遊戲／match ID 重送回原結果，內容不同回衝突；只在更高分時更新最佳紀錄。
- 全域每分鐘 600 次業務請求、每 UID／遊戲 30 次；其中提交和查榜各每分鐘 6 次。限制存於資料庫，跨 Edge 實例有效。
- 週榜採 UTC 週一 00:00，補交依伺服器收到時間歸週。
- 公開資料只有公開 ID、名稱、分數、名次和時間，內部 UID 不回傳。
- 基本驗證不能證明是真人或真實遊玩；換 ID、重新註冊及修改 App 仍可能偽造分數。

不同規則版本分開排名。若後續加入重播驗證，新增 rules/board 版本並更換驗證層級；不要把既有 `basic` 成績直接宣稱為已重播驗證。
首版只實作高分優先，其他遊戲的低耗時排名須新增明確排序設定和測試，不可直接換遊戲 ID 後當作已支援。
目前沒有自動禁詞字典，管理者須處理不當名稱與申訴。

## 離線與本機資料

玩家先完成排行榜連線，之後開始的新局才具備上榜資格；舊存檔與歷史本機最高分不匯入。
訪客 tokens 使用 Android Keystore AES-GCM 加密，App 已禁用 backup。
連線失敗不自動建立新 UID，也不把舊 UID 的待交資料轉給新訪客。
佇列最多 50 筆，存於獨立 SharedPreferences，App 重開後可繼續。
重試在 App 前景進行，帶指數退避、jitter 與 Retry-After；不承諾背景程序被系統終止後仍會送出。
查榜快取 60 秒，手動重新整理可強制抓取，沒有逐秒輪詢。
刪除遊戲資料會清除該遊戲的雲端榜單與本機待交項目，不刪其他遊戲或共用 Auth 身分，本機最高分保留。

## 清理、備份與管理

每天由管理者或 Supabase Cron 執行：

```sql
select public.leaderboard_cleanup();
```

若專案已啟用 pg_cron，可在確認沒有同名排程後建立：

```sql
select cron.schedule('leaderboard-cleanup', '17 3 * * *', 'select public.leaderboard_cleanup()');
```

清理提交紀錄 30 天、限流計數 1 天、週榜最近 12 週。
90 天未活動且沒有任何成績的遊戲 profile 可清除；有總榜成績或封鎖狀態者保留。
此函式不直接刪除 `auth.users`，因共用 Auth 可能被其他遊戲使用。
匿名 Auth 使用者清理需先確認所有遊戲及其他服務引用，再由管理者另外操作；持續監控 Auth 表容量。

管理者可在 SQL Editor 檢查與封鎖異常玩家。以公開 ID 操作，保留稽核紀錄：

```sql
begin;
insert into leaderboard_private.audit(game_id,public_id,action,reason)
values ('ceramic_hex','換成玩家公開UUID','ban','填寫原因');
update leaderboard_private.players set banned=true
where game_id='ceramic_hex' and public_id='換成玩家公開UUID';
commit;
```

解除改為 `banned=false` 並留下稽核。封鎖不影響其他遊戲。
移除單一異常最佳紀錄須同時檢查總榜／週榜，再依尚存且經人工核准的 submission 重建；30 天前的明細已清理，不能保證恢復次高分。
名稱隱藏可由管理者直接改成中性名稱並記錄原因。

每週使用 Dashboard 支援的匯出／CLI dump 建立加密備份，migration 與 secrets 分開保存，於測試環境還原一次。
Dashboard 每週檢查 DB、MAU、Functions 與 egress，用量 70% 預警、90% 降低非必要刷新。
每日用量與備份監控目前由管理者負責，沒有額外接付費監控服務。
Free 低活動可能暫停，遇到暫停需管理者 Resume，App 保持本機可玩。

## 驗證

```powershell
# Node 22.18+，建議 Node 24；測試不會連線正式專案
cd supabase
npm ci
npm test
```

測試以 PGlite 的 PostgreSQL 引擎實際執行 migration，模擬 Auth users／角色。
另外以受控 mock 驗證 Edge Auth 邊界與 request 大小。
這些不代表已在託管 Supabase 或實機驗證，正式部署後仍需檢查 schema grants、函式 secrets、匿名登入與 CAPTCHA。
