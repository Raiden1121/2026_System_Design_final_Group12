# Java 後端

此目錄是 `SystemDesign` 的獨立 Spring Boot 後端。使用 Java 17、Spring Boot 3.5.16、PostgreSQL 15、Flyway 與 Maven Wrapper。資料庫及上傳目錄獨立於原 `secondhand/` 專案。

已完成 Task 2 的資料模型與共同基礎、Task 3 的十個 `/api/auth` 路由，以及 Task 4 的商品 8 個、收藏 4 個、檢舉 1 個路由。這些數字是 API 路由數量，不是預設商品筆數；商品、收藏和檢舉都寫入 PostgreSQL。聊天、交易等 API 排在 Task 5–7，目前仍可能回傳 404。

## 首次啟動

需要 Java 17 以上、可執行 Docker Compose 的 Docker Desktop，以及首次下載 Maven Wrapper 和依賴所需的網路。

```sh
cd SystemDesign/backend
cp .env.example .env
```

編輯 `.env`，至少把 `DB_PASSWORD` 改成自己的本機密碼，並把 `JWT_SECRET` 改成至少 32 個 UTF-8 位元組的隨機字串。`.env` 已排除在 Git 之外。接著啟動資料庫：

```sh
docker compose up -d --wait
```

Docker Compose 會讀取 `.env`，Spring Boot 不會自動讀取此檔案。啟動 Java 前，把環境變數匯入目前 shell：

```sh
set -a
. ./.env
set +a
./mvnw test
./mvnw spring-boot:run
```

服務預設在 `http://localhost:8080`，上傳檔案位於 `./uploads/`，公開讀取路徑為 `/uploads/**`。Flyway 會在第一次啟動時建立空白資料庫的表格，Hibernate 接著驗證模型與表格一致。前端開發站預設允許 `localhost:5173` 與 `127.0.0.1:5173`，可用 `APP_CORS_ORIGINS` 設定逗號分隔的來源。

前端開發站可在另一個 shell 執行：

```sh
cd SystemDesign/frontend
npm ci
npm run dev
```

## 郵件與 Portal

註冊與忘記密碼需要 SMTP。於 `.env` 設定 `SMTP_HOST`、`SMTP_PORT`、`SMTP_FROM`；需要認證時再設定 `SMTP_USERNAME`、`SMTP_PASSWORD`，依伺服器要求調整 `SMTP_STARTTLS`。驗證信與重設信的連結以 `APP_FRONTEND_URL` 為基底。未設定 SMTP 時，這兩項請求會回 503 `{ "message": "郵件服務尚未設定" }`，不會假裝已寄出。郵件傳送失敗時，註冊或忘記密碼請求的資料庫變更會回滾。

Portal OAuth 需要 `PORTAL_CLIENT_ID`、`PORTAL_CLIENT_SECRET`、`PORTAL_REDIRECT_URI`。回呼 URI 須登錄為 Java 後端的 `/api/auth/portal/callback`；授權、token 與個資端點可用 `PORTAL_*_URL` 設定。未設定時，Portal 按鈕會返回登入頁並顯示說明。Portal 的 `state` 存在短效 HttpOnly cookie，回呼必須帶回相同值。不要把真實憑證寫進 `.env.example` 或 Git。

註冊、登入、忘記密碼、重設密碼及信箱驗證共用每 IP 每 15 分鐘 300 次的請求限制。Portal 驗證若綁定相同學號與信箱的未驗證帳號，會廢除該帳號原先設定的密碼；使用者可用忘記密碼流程建立新密碼。

## 示範資料與重設

`src/main/resources/db/demo/seed.sql` 僅含合成資料，**不會自動執行**；其密碼刻意停用。可登入帳號須經註冊、信箱驗證流程建立。若需灌入示範資料，請在已建立表格的全新示範資料庫執行：

```sh
docker compose exec -T postgres psql -U "$DB_USERNAME" -d "$DB_NAME" < src/main/resources/db/demo/seed.sql
```

停止本機資料庫：`docker compose down`。若要刪除**此專案**的資料庫 volume，先確認資料不再需要，再執行 `docker compose down -v`。上傳檔案另存於 `APP_UPLOAD_DIR`，不受資料庫 volume 影響。

## 開發測試

`./mvnw test` 使用測試專用的內嵌 PostgreSQL，以及本機 SMTP 和 Portal HTTP 替身伺服器，不需要 Docker 或外部憑證。測試涵蓋資料庫、帳號流程、郵件、OAuth 回呼、商品、收藏、檢舉及共同基礎；它不代表真實 SMTP 或 Portal 已驗收。可用 `./mvnw package` 建置 Java JAR。此階段 JAR 尚未打包前端；整站打包排在 Task 8。
