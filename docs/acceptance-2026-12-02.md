# Task 8 整站回歸與交付紀錄

## 驗收環境

- 從 `release/SystemDesign-java-marketplace.zip` 解壓到獨立暫存目錄；其中沒有原 `secondhand/` 路徑。
- 使用獨立 Docker Compose 專案、全新 PostgreSQL volume 與全新 `APP_UPLOAD_DIR`；Java 17 的 JAR 單獨提供 React、API 與圖片。
- 手動匯入 `backend/src/main/resources/db/demo/seed.sql` 後，使用兩個 `example.invalid` 合成帳號。測試後移除暫存資料庫和上傳目錄。

## 自動檢查

| 檢查 | 結果 |
| --- | --- |
| `npm run lint` | 0 error、0 warning |
| `npm run build` | 通過；Vite 僅提示 bundle 大小 |
| `./mvnw clean package` | 59 個測試，0 failure、0 error、0 skipped |
| JAR 靜態資源 | 包含 `BOOT-INF/classes/static/index.html` 與 `assets/**` |
| ZIP 檢查 | 原始碼、設定範本、SQLite 係數、JAR；無 `.env`、`node_modules`、`uploads` 或原站 |

原始碼完整重建目前只在 macOS Apple Silicon 驗證；Maven 測試的 embedded PostgreSQL binary 目前只宣告 Darwin ARM64。交付 JAR 的執行不依賴這個測試 binary。

## 解壓後的實際操作

| 功能 | 驗收結果 |
| --- | --- |
| 首頁、`/login`、商品與碳統計 API | 同一 JAR 回應 200 |
| 帳號、商品列表與詳情 | 示範買賣家分別登入；合成商品可讀 |
| 收藏、檢舉 | 買家收藏後在個人頁可見；檢舉後賣家收到通知 |
| 聊天 | 買家傳送含商品卡片的訊息，賣家有未讀提示 |
| 購買至評價 | 買家提出請求，賣家通知確認；商品列在已售出，雙方各完成五星評價。資料庫有 1 筆 `completed` 交易、2 筆評價、1 件 `sold` 商品 |
| 圖片 | 賣家上傳並裁切 PNG、發布商品；商品圖片 `/uploads/**` 回應 200 `image/jpeg` |
| 中英文、手機版 | 首頁切換兩種語言；390 × 844 視窗顯示評價完成頁與底部分頁 |
| 商品分享連結 | 回歸中發現未登入直連導覽缺口並修正；最終 ZIP 複驗 `/#product-2` 可直接看到商品，從該頁登入後仍返回商品；失效 token 會清除且仍顯示商品 |
| 碳統計 | API 回應正常；未設定 Gemini 時為 0，不能當成真實減碳量證據 |

## 待外部證據

- SMTP、中央大學 Portal、Gemini 真實服務未提供憑證；目前僅有本機替身測試與缺憑證行為驗證。真實郵件、校園登入、商品碳估算仍須在有權限的環境驗收。
- 組員製作的交易 UML 尚未提供，無法完成類別、狀態與畫面步驟的最後對照。收到後應依本文件的買家請求、賣家確認、雙方評價順序核對。
