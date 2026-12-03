# 松手傳遞

## 用 ngrok 開放網站（這台 Mac）

需要 Docker Desktop、Java 17 以上、已設定帳號的 ngrok，以及 `backend/target/systemdesign-marketplace-0.1.0-SNAPSHOT.jar`。第一次從交付 ZIP 解壓時，在 `backend/` 執行 `cp .env.example .env`；**已有 `.env` 時不要再複製，以免覆蓋資料庫和 Portal 設定**。新安裝時須將 `DB_PASSWORD` 改成自己的密碼，並將 `JWT_SECRET` 改成至少 32 個位元組的隨機字串。

目前這台 Mac 的公開網址是 <https://linseed-darkish-semifinal.ngrok-free.dev>。`backend/.env` 已設定：

```dotenv
APP_FRONTEND_URL=https://linseed-darkish-semifinal.ngrok-free.dev
PORTAL_REDIRECT_URI=https://linseed-darkish-semifinal.ngrok-free.dev/api/auth/portal/callback
APP_CORS_ORIGINS=http://localhost:5173,http://127.0.0.1:5173,https://linseed-darkish-semifinal.ngrok-free.dev
```

在中央大學 Portal 的 OAuth 應用設定中，填入以下兩個**不同**的網址，儲存後再測登入：

```text
Single Sign On URL: https://linseed-darkish-semifinal.ngrok-free.dev/api/auth/portal
Return To Address: https://linseed-darkish-semifinal.ngrok-free.dev/api/auth/portal/callback
```

`Return To Address` 必須和 `.env` 的 `PORTAL_REDIRECT_URI` 完全一致。這一步需在你的 Portal 管理頁完成；只改本機 `.env` 無法更新 Portal 網站上的設定。

每次開站先啟動 Docker Desktop。終端機 1 執行：

```sh
cd "/Users/ray/Desktop/系統分析設計/SystemDesign/backend"
docker compose up -d --wait
set -a
. ./.env
set +a
java -jar target/systemdesign-marketplace-0.1.0-SNAPSHOT.jar
```

看到 `Started MarketplaceApplication` 後，保持終端機 1 開著。終端機 2 執行：

```sh
cd "/Users/ray/Desktop/系統分析設計/SystemDesign/backend"
ngrok http 8080
```

保持終端機 2 開著，將 ngrok 顯示的 HTTPS `Forwarding` 網址分享給別人；若終端機沒顯示轉送網址，可開啟 <http://127.0.0.1:4040> 查看。本站只需轉送 Java 的 8080 埠；React 頁面、API 與圖片都由同一個 JAR 提供，不需啟動 `npm run dev`。若 ngrok 顯示的網址變了，先更新 `.env` 的 `APP_FRONTEND_URL`、`PORTAL_REDIRECT_URI`，並把新網址加入 `APP_CORS_ORIGINS`，再同步更新 Portal 後台兩個網址，重啟 Java 後才測試登入。請從公開網址進入登入頁，避免登入後被導向另一個網域。若 Java 和 ngrok 已在執行，不要再開第二份。

要關站時，分別在 Java 和 ngrok 的終端機按 `Ctrl+C`。如需停止資料庫，另在 `backend/` 執行 `docker compose down`。**不要執行 `docker compose down -v`**：PostgreSQL 的帳號、商品、交易等資料保存在 Docker 命名磁碟區，重新開站後仍在；圖片保存在 `backend/uploads/`。更換電腦或刪除磁碟區時，須另外備份與搬移資料。

這次已將帳號、商品、交易、聊天、收藏、檢舉等舊資料全部重置，舊圖片也已清空。新商品必須在重新登入後自行上架；使用中央大學 Portal 登入前，先完成上述管理頁設定。外部帳號註冊與重設密碼還需要在 `.env` 設定可用的 `SMTP_*`。公開網站不要匯入 `src/main/resources/db/demo/seed.sql`，因為它含已知密碼的示範帳號。

Java 啟動時由 Flyway 建立表格；`backend/data/emission_factors.db` 是碳係數檔，須與 JAR 一起保留，並從 `backend/` 目錄啟動，或用 `CARBON_FACTORS_DB` 指定絕對路徑。若 5435 或 8080 已被占用，需調整 `DB_PORT`、`DB_URL` 或 `PORT`；改動 8080 時也要修改 `ngrok http` 後的埠號。修改 `.env` 後要重啟 Java 才會套用。

## 從原始碼重建

需要 Node.js（符合 `frontend/package.json` 中 Vite 的 engine 要求）、npm、Java 17 以上、Python 3 與首次下載 npm/Maven 依賴所需的網路。完整重建與內嵌 PostgreSQL 測試已在 macOS Apple Silicon 驗證；目前 Maven 測試依賴只宣告 Darwin ARM64 binary，其他平台請使用隨包 JAR，或先補齊該平台的測試 binary 再從原始碼重建。在 `SystemDesign/` 執行：

```sh
./scripts/build-release.sh
```

腳本依序執行 `npm ci`、`npm run lint`、`npm run build`、`./mvnw clean package`，然後產生 `release/SystemDesign-java-marketplace.zip`。Maven 從 `frontend/dist/` 複製已建置檔案進 JAR 的 `static/`；因此單獨執行 `./mvnw package` 前，也要先執行前端 `npm run build`。ZIP 包含來源、測試、設定範本、資料庫建表檔、SQLite 係數與可執行 JAR；不包含 `.env`、既有帳號資料、上傳檔案、`node_modules` 或原 `secondhand/` 專案。

若只開發前端，可在 `frontend/` 執行 `npm ci && npm run dev`，Vite 會代理 `/api` 和 `/uploads` 到 Java 8080；此時將後端 `APP_FRONTEND_URL` 設為 `http://localhost:5173`。後端細節與獨立測試見 [backend/README.md](backend/README.md)，API 回應形狀見 [docs/api-contract.md](docs/api-contract.md)，整站回歸紀錄見 [docs/acceptance-2026-12-02.md](docs/acceptance-2026-12-02.md)。

## 外部服務與驗收範圍

資料重置後，資料庫起始狀態沒有帳號或商品。公開網站要讓使用者登入，須先將 Portal 後台網址改為上方的 ngrok 網址，或設定可用的 `SMTP_*` 供外部帳號註冊與驗證。註冊驗證／重設密碼、校園 Portal 登入與商品碳量估算需要對應服務；這三項已有本機替身測試，但真實服務仍須使用有效憑證實測。上架時 `carbonSaved` 先回傳 0；設定 Gemini 後，背景估算完成才更新商品資料。`seed.sql` 的示範帳號僅適用於與公開網站分開的本機課堂資料庫。

