# Java 後端（Task 2 基礎）

此目錄是 `SystemDesign` 的獨立 Spring Boot 後端。使用 Java 17、Spring Boot 3.5.16、PostgreSQL 15、Flyway 與 Maven Wrapper。資料庫及上傳目錄獨立於原 `secondhand/` 專案。

目前完成資料模型、migration、JWT 驗證、跨來源設定、統一錯誤回應及上傳檔案基礎；各業務 API 會在 Task 3–7 實作。因此此階段啟動後，`/api/auth`、`/api/products` 等路由仍可能回傳 404。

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

服務預設在 `http://localhost:8080`，上傳檔案位於 `./uploads/`，公開讀取路徑為 `/uploads/**`。Flyway 會在第一次啟動時建立空白資料庫的表格，Hibernate 接著驗證模型與表格一致。前端開發站預設允許來源為 `http://localhost:5173`，可用 `APP_CORS_ORIGINS` 設定逗號分隔的來源。

## 示範資料與重設

`src/main/resources/db/demo/seed.sql` 僅含合成資料，**不會自動執行**；示範帳號的密碼刻意停用，Task 3 完成帳號 API 後再建立可登入的帳號。若需灌入示範資料，請在已建立表格的全新示範資料庫執行：

```sh
docker compose exec -T postgres psql -U "$DB_USERNAME" -d "$DB_NAME" < src/main/resources/db/demo/seed.sql
```

停止本機資料庫：`docker compose down`。若要刪除**此專案**的資料庫 volume，先確認資料不再需要，再執行 `docker compose down -v`。上傳檔案另存於 `APP_UPLOAD_DIR`，不受資料庫 volume 影響。

## 開發測試

`./mvnw test` 使用測試專用的內嵌 PostgreSQL，不需要 Docker；測試會核對空白資料庫 migration、九個模型及關聯、唯一鍵、刪除規則、JWT、CORS、錯誤格式與上傳檔案。可用 `./mvnw package` 建置 Java JAR。此 Task 2 JAR 尚未打包前端；整站打包排在 Task 8。
