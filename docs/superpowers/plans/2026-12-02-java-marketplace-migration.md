# Java 後端完整移植 Implementation Plan（待確認）

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking. Do not start implementation until the user reviews this plan.

**Goal:** 在 `SystemDesign/` 建立可執行的校園二手交易作業版，保留現有 React 整站功能，以 Java 後端取代 Node.js 後端，並完整展示「完成交易」。

**Architecture:** `frontend/` 是現有 React/Vite 專案的獨立副本；`backend/` 是依功能分包的 Spring Boot REST API，使用 PostgreSQL、版本化資料庫腳本及本機上傳目錄。優先維持既有 HTTP/JSON 契約，讓原畫面不需重寫；交易、商品及通知的更新在 Java 服務層維持一致性。

**Tech Stack:** React 19、Vite 7、Java 17 以上（本機 JDK 21）、Spring Boot 3.5 系列、Maven Wrapper、PostgreSQL 15、SQLite 係數資料。實作前鎖定經驗證的 Spring Boot 修補版本；目前規劃版為 3.5.16。

**Spec:** `../specs/2026-12-02-java-marketplace-scope.md`；課堂要求另見 `/Users/ray/Downloads/期末專題說明 2026.pptx`。核心用例 UML 由組員提供。

## Global Constraints

- 所有新程式與文件都在 `SystemDesign/`；`secondhand/` 只供參照，不修改、不搬走原檔。
- 保留現有全部頁面可操作，不以空白成功回應或假按鈕代替功能。
- 開發時可分開啟動前後端；交付時將 React 建置內容由 Java 服務提供，降低現場啟動步驟。
- 新版使用獨立資料庫與上傳目錄；不複製 `.env`、既有帳號資料、資料庫備份或真實密鑰。
- 保持目前 React 使用的 API 契約，必要差異須記錄在 `docs/api-contract.md` 並與前端同步修改。
- 驗收時分開標示自動測試、瀏覽器流程與外部服務實測；未取得外部憑證時不能宣稱 Portal、SMTP 或 Gemini 已完成真實驗收。
- 不撰寫課堂報告的 UML 或系統分析內容；Java 程式與組員提供的 UML 對照後才能定稿。
- 不執行 `git add`、commit、merge 或 push，除非使用者另行要求。

## Target File Structure

```text
SystemDesign/
├── frontend/                # 從 secondhand 複製的 React 原始碼、資產與設定
├── backend/
│   ├── pom.xml, mvnw, mvnw.cmd, .mvn/wrapper/
│   ├── docker-compose.yml, .env.example
│   ├── src/main/java/edu/ncu/systemdesign/
│   │   ├── auth/ product/ chat/ notification/ favorite/
│   │   ├── report/ transaction/ rating/ carbon/
│   │   └── common/          # JWT、安全性、上傳、錯誤回應、排程
│   ├── src/main/resources/db/migration/
│   ├── src/main/resources/application.yml
│   ├── src/test/java/edu/ncu/systemdesign/
│   └── data/emission_factors.db
├── docs/api-contract.md
├── docs/superpowers/specs/...
├── docs/superpowers/plans/...
└── README.md                # 安裝、設定、執行、展示與打包指令
```

## Review Focus

1. 同一商品有多筆購買請求時，確認一筆後不能讓第二筆再次售出；以交易整合測試驗證。
2. 買家不得購買自己的商品；非賣家不得確認；非當事人不得評價；以權限測試驗證。
3. 同一方重複評價或分數超出 1–5 時不得把交易誤標為 `completed`；以評價測試驗證。
4. multipart 圖片更新、既有圖片排序及 HEIC/HEIF 輸入不得破壞商品編輯；以 API 與瀏覽器測試驗證。
5. 缺少 SMTP、Portal 或 Gemini 設定時，應顯示可理解的結果且不影響無關功能；以替身測試與設定檢查驗證。

---

### Task 1：建立獨立作業版與 API 對照

**Files:** 複製 `secondhand/src/`、`public/`、`index.html`、前端各設定檔、`package.json`、`package-lock.json` 至 `SystemDesign/frontend/`；新增 `SystemDesign/docs/api-contract.md`、`SystemDesign/frontend/.env.example`。

**Interfaces:** `docs/api-contract.md` 記錄現有 43 個 HTTP 路由的 method、path、認證、輸入欄位、回應欄位、頁面呼叫點與錯誤格式。後續 Java 模組按此契約實作。

- [x] 複製前端必要檔案，排除 `node_modules`、`.env`、舊後端、備份及本機資料。
- [x] 逐一對照 `secondhand/backend/src/routes/` 與 React `fetch` 呼叫，完成契約表；特別記錄 JSON 中的 `images`、`notification.data` 等字串化欄位。
- [x] 在 `frontend/` 執行 `npm ci`、`npm run build`，確認複製版基線可建置；失敗先記錄原有問題。
- [x] 設定新版 API 位址並保留原網站頁面、路由狀態及導覽。

### Task 2：Java 專案、資料庫與共同基礎

**Files:** 新增 `backend/pom.xml`、Maven Wrapper、`backend/docker-compose.yml`、`backend/.env.example`、`backend/src/main/resources/application.yml`、`db/migration/V1__initial_schema.sql`、`common/` 與九個資料模型對應的 entity/repository、基礎整合測試。

**Interfaces:** `User`、`Product`、`Chat`、`Message`、`Notification`、`Favorite`、`Report`、`Transaction`、`Rating` 的欄位與關聯以 `secondhand/backend/prisma/schema.prisma` 為來源；Java DTO 對外維持 Task 1 契約。

- [x] 建立可由 `./mvnw test`、`./mvnw spring-boot:run` 啟動的 Spring Boot 骨架；鎖定 Java 與 Spring Boot 版本。
- [x] 確認 Maven Wrapper 在本機能下載依賴並執行；若網路受限，先取得可重現的建置環境，再開始宣稱 Java 測試通過。
- [x] 建立隔離的 PostgreSQL 容器、資料庫 migration、設定範本及不含私人資料的種子資料。
- [x] 實作 JWT 身分取得、跨來源設定、統一錯誤回應、上傳目錄與 `/uploads/**` 靜態讀取。
- [x] 用資料庫整合測試核對九個模型、關聯、唯一鍵、刪除規則與新庫重建。

Task 2 本機驗證：`./mvnw test` 共 12 個測試通過；`./mvnw package` 產生可執行 JAR；獨立 Docker Compose PostgreSQL 容器達健康狀態，`./mvnw spring-boot:run` 套用 V1 migration 後在 8080 啟動，受保護的 API 回應 401。測試容器已停止，資料庫 volume 保留。

### Task 3：帳號、個人資料、郵件與 Portal

**Files:** 新增 `backend/.../auth/` 的 Controller、Service、Repository/DTO、JWT 驗證、SMTP 介面及 Portal OAuth 適配器；相應單元及 API 測試。

**Interfaces:** 實作 `/api/auth` 的 10 個現有路由及現有 token/user JSON；頭像仍用 `/uploads/...`。

- [x] 先寫註冊、登入、信箱驗證、重設密碼、`me`、個資更新及公開用戶資料的 API 契約測試。
- [x] 實作密碼雜湊、一次性驗證/重設 token、JWT、上傳頭像及相同錯誤語意；通過測試。
- [x] 以替身伺服器測試寄信及 NCU Portal 授權碼回呼；保留可設定的 URL/憑證，避免測試使用真實帳號。
- [x] 前端實際驗收註冊/登入/登出、驗證、忘記密碼、個資頁；外部 SMTP/Portal 僅在可用時另做真實驗收。

Task 3 本機驗證：後端 25 項測試通過（含 SMTP 與 Portal 替身、Portal 預先註冊帳號防接管、五個匿名 Auth POST 的共用速率限制）；前端建置及本次改動檔案的 ESLint 通過。本機瀏覽器以替身 SMTP 實走註冊、信箱驗證、登入、個資儲存、登出與重設密碼；Portal 未設定時登入頁顯示提示。未取得外部 SMTP／Portal 憑證，故尚無真實服務驗收。全站 ESLint 仍有原有 11 個錯誤與 3 個警告，留待整站整理。

### Task 4：商品、圖片、收藏與檢舉

**Files:** 新增 `backend/.../product/`、`favorite/`、`report/` 的 Controller、Service、Repository/DTO 與測試；必要時只修改 `frontend/src/pages/` 的相容性問題。

**Interfaces:** 實作商品 8 個、收藏 4 個、檢舉 1 個現有路由；商品列表/詳情的巢狀 seller 與 `favoritesCount` 維持原格式。

- [x] 先寫商品列表、上架、編輯、保留、已售清理、軟刪除、收藏與檢舉的 API 測試。
- [x] 實作 multipart 圖片、最多 5 張、單檔 10 MB、原有欄位、圖片排序及 URL；上傳與資料寫入失敗須妥善清理。
- [x] 驗證非賣家不可修改商品、自己的商品不可檢舉、重複收藏不會產生重複資料。
- [x] 瀏覽器操作首頁、商品詳情、上架、個人頁、賣家頁、收藏與檢舉。

### Task 5：核心用例：購買請求至雙方評價完成

**Files:** 新增 `backend/.../transaction/`、`rating/`、`notification/` 的 Controller、Service、Repository/DTO 與測試；必要時修正 `frontend/src/App.jsx`、`ProductDetailPage.jsx`、`NotificationPage.jsx`、`RatingPage.jsx` 的契約差異。

**Interfaces:** 實作交易 6 個、評價 3 個、通知 5 個現有路由。狀態沿用 `pending` → `confirmed` → `completed`，取消為 `cancelled`；賣家確認時商品為 `sold`，雙方各一筆評價後才成為 `completed`。

- [x] 先寫完整路徑測試：買家請求、賣家通知與確認、商品已售、雙方評價、交易完成。
- [x] 寫取消、重複請求、重複評價、錯誤分數、越權操作、已售商品再次確認等替代路徑測試。
- [x] 在服務層以資料庫交易/鎖或條件更新保證商品與交易狀態一致，防止同一商品被重複成交。
- [x] 實作通知建立、讀取、已讀、刪除及評價提示；API 回傳維持 React 所需欄位。
- [ ] 用兩個帳號在瀏覽器走完使用者確認的完整流程；再依組員提供的 UML 檢查程式與畫面步驟是否一致。瀏覽器流程已通過，組員 UML 待提供後核對。

### Task 6：聊天室、訊息與排程清理

**Files:** 新增 `backend/.../chat/`、`common/CleanupScheduler.java` 及測試；必要時修正 `frontend/src/pages/ChatPage.jsx` 的相容性問題。

**Interfaces:** 實作聊天 6 個現有 HTTP 路由，保留聊天室列表、訊息/圖片/商品分享、未讀數、已讀與刪除語意；依目前 React 的 HTTP 使用方式驗收。

- [x] 先寫聊天建立、傳送三種訊息、讀取、未讀、刪除與參與者權限測試。
- [x] 實作聊天 API 與圖片上傳；瀏覽器以兩帳號核對收發與列表更新。
- [x] 實作每日 03:00 清理：7 天前訊息與已讀通知、30 天前取消交易、軟刪商品舊圖片；以固定時鐘測試邊界日期。

### Task 7：碳減量與其他整合

**Files:** 複製 `secondhand/SDGs/emission_factors.db` 至 `backend/data/`；新增 `backend/.../carbon/` 的 SQLite 讀取、Gemini 呼叫、估算服務及測試；更新設定範本。

**Interfaces:** 商品建立後的 `carbonSaved`、`GET /api/transactions/carbon-stats` 及前端顯示維持現有語意。

- [x] 先寫無金鑰、無對應係數、單一分類及複合分類的可重現測試；Gemini 呼叫使用替身回應。
- [x] 將現有匹配/加權規則移植至 Java；背景估算失敗不得令商品建立失敗。
- [x] 核對 SQLite 路徑、係數讀取、統計只計入已確認或完成交易。
- [ ] 有有效金鑰時才做真實 Gemini 驗收，並清楚記錄結果。目前環境未提供 `GEMINI_API_KEY`，僅完成本機 HTTP 替身驗收。

Task 7 本機驗證：後端 `./mvnw package` 58/58 測試通過，前端 `npm run build` 通過；SQLite 係數檔與原站 SHA-256 一致。背景估算使用提交後工作佇列；商品建立仍回傳 `carbonSaved: 0`，估算完成後由商品查詢取得更新值。Gemini 真實服務尚未驗收。

### Task 8：整站回歸、交付與作業展示

**Files:** 更新 `SystemDesign/Readme.md`、`frontend/.env.example`、`backend/.env.example`、`docs/api-contract.md`；產出可重建的交付 ZIP，含原始碼與可直接啟動的 JAR。

- [x] 執行 `./mvnw test`、`npm run lint`、`npm run build`，處理本次移植造成的失敗；原有問題獨立標示。
- [x] 將 `frontend/dist/` 收入 Spring Boot 靜態資源後建置 JAR，驗證同一個 Java 服務可提供網頁、API 與上傳圖片。
- [x] 用全新資料庫與上傳目錄，依 README 從零安裝啟動，不依賴原 `secondhand/` 路徑。
- [x] 逐頁實測登入、商品、收藏、檢舉、聊天、通知、交易、評價、碳統計，以及中英文切換、手機版與商品分享連結；保存失敗項與外部服務驗收邊界。
- [x] 再走一次核心「完成交易」畫面展示，準備可在課堂執行的啟動指令及無私人資料的示範帳號。
- [ ] 核對組員製作的交易 UML；組員尚未提供檔案。
- [x] ZIP 只收錄交付所需來源、設定範本、資料庫建表檔與必要執行資產；排除 `.env`、真實資料庫、上傳私人檔案、`node_modules`。

## 執行順序與停止條件

1. Task 1–2 建立獨立專案與 API/資料基礎。
2. Task 3–5 先讓核心「完成交易」可從現有網頁走通。
3. Task 6–7 補齊整站與外部整合。
4. Task 8 只在全部必要功能可驗收後宣告完成；如 12/11 前仍有外部服務或頁面未通，逐項報告，不以核心用例成功代替整站完成。

**本計畫待使用者確認後才執行。**
