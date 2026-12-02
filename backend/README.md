# Java 後端

ngrok 公開啟動、Portal 網址設定、從原始碼重建及交付 ZIP 指令見 [專案 README](../Readme.md)。此服務使用 Spring Boot 3.5.16、PostgreSQL 15、Flyway、SQLite 係數檔與 Java 17 以上。所有資料與上傳檔都與原 `secondhand/` 分開。

`./mvnw test` 使用內嵌 PostgreSQL 與本機 SMTP、Portal、Gemini 替身，不需真實外部憑證。`./mvnw package` 會將已建置的 `../frontend/dist/` 放進 JAR；先在 `frontend/` 執行 `npm ci && npm run build`，或直接用根目錄的 `./scripts/build-release.sh`。

`backend/.env.example` 列出資料庫、JWT、上傳、SMTP、Portal 與 Gemini 設定。Docker Compose 會讀取 `backend/.env`，Java 本身不會自動讀取，請在啟動前以 `set -a; . ./.env; set +a` 匯入。`src/main/resources/db/demo/seed.sql` 只含公開的合成帳號及商品，不會自動灌入。
