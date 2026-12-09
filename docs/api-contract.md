# HTTP API 對照（Task 1）

來源：`secondhand/backend/src/index.js`、`src/routes/*.js`、`src/controllers/*.js`、`prisma/schema.prisma`，以及 `secondhand/src` 的實際 `fetch` 呼叫。此表記錄原站的 43 個 `/api` HTTP 路由，供 Java Controller/DTO 與 React 對照；Task 3–7 已完成對應的 Java 路由，Task 8 以解壓後的單一 JAR 執行整站回歸。`secondhand` 原檔未更動。

交付 JAR 另提供 `GET /`、`GET /login`（Portal 回呼的 SPA 入口）、打包後的 `/assets/**`，以及使用 `APP_UPLOAD_DIR` 儲存的 `/uploads/**`。這些不是原站的 `/api` 路由。

## 共通約定與資料形狀

- `認證=B` 表示 `Authorization: Bearer <JWT>`；`認證=公開` 不需 token。原 middleware 以 Express `sendStatus` 回應：沒有 token 是 **401 `Unauthorized` 純文字**，無效或過期 token 是 **403 `Forbidden` 純文字**。其餘 controller 錯誤通常為 `{ "message": "..." }`，依下表列出的 400/403/404/500 狀態；不要假設一律有 JSON 本文。
- `POST/PUT` JSON 使用 `Content-Type: application/json`；上傳欄位使用 `multipart/form-data`，由瀏覽器設定 boundary。ID 為十進位整數路徑或欄位值。成功未特別註明時為 200 JSON；建立通常為 201 JSON。
- `User`（登入、`me`、更新個資）：`id, name, email, department, avatar, studentId, phone, gender`。`avatar` 通常為 `/uploads/<filename>` 或 `null`。公開用戶資料只有 `id, name, department, avatar` 加上原站固定回傳的 `rating: 4.8, reviewCount: 12`；這兩個固定值不是資料庫統計。
- `Product`：`id, title, price, description, images, category, status, reserved, deleted, sellerId, location, condition, deliveryMethod, negotiable, carbonSaved, createdAt, updatedAt`；Java 另附 `carbonEstimationStatus`。**`images` 是字串化 JSON 陣列**，例如 `"[\"/uploads/a.jpg\"]"`；前端用 `JSON.parse(product.images)`。`seller` 僅在下表註明的查詢附帶。商品列表另有頂層 `favoritesCount`。
- `Transaction`：`id, productId, buyerId, sellerId, status, createdAt, updatedAt`，部分端點另附 `product`、`buyer`、`seller`、`ratings`。狀態為 `pending`、`confirmed`、`completed`、`cancelled`；確認交易時商品改為 `sold`，雙方評價後才改為 `completed`。
- `Rating`：`id, transactionId, raterId, ratedUserId, score, comment, createdAt`。`Favorite`：`id, userId, productId, createdAt`。`Report`：`id, userId, productId, reason, createdAt`。
- `Message`：`id, content, image, productId, senderId, chatId, read, createdAt`；查詢／建立時附 `sender: {id,name,avatar}`，有商品分享時附 `product: {id,title,price,images,status}`（其中 `images` 仍為字串）。
- `Notification`：`id, userId, type, title, content, read, data, createdAt`；列表另附中文相對時間字串 `time`。**`data` 是字串化 JSON 或 `null`**，前端用 `JSON.parse(notification.data)`。現有類型／內容：`purchase_request` 含 `{transactionId,productId}`；`rate_prompt` 含 `{transactionId,carbonSaved}`；`purchase_cancelled` 含 `{productId}`；`message` 含 `{chatId}`；`report` 含 `{productId,reason}`。
- 上傳圖片網址與頭像沿用 `/uploads/**`。原上傳器接受 JPEG、PNG、WebP、GIF、HEIC、HEIF，各檔最多 10 MiB；商品路由一次最多 5 檔。上傳器拒絕時由 Express 預設錯誤流程處理，未保證 `{message}` JSON。
- 原站有全域及認證路由的頻率限制，超限回 429 `{message}`。下表「主要錯誤」只列路由本身的分支；未列者仍可能 500 `{message}`。下表不包含原站 `GET /` 健康字串、`/uploads/**` 靜態檔及 Socket.IO；React 目前沒有使用 Socket.IO 客戶端。

## Auth（10）

| Method | Path | 認證 | 輸入 | 成功回應 | 頁面呼叫點 | 主要錯誤 |
| --- | --- | --- | --- | --- | --- | --- |
| POST | `/api/auth/register` | 公開 | JSON `email,password,name,studentId` 必填；`department,phone,gender,avatar` 可選 | 201 `{message}`，要求收驗證信，**沒有 token** | `LoginPage` 註冊 | 400 缺欄位／email 或 studentId 重複 |
| POST | `/api/auth/login` | 公開 | JSON `email,password` | `{token,user: User}` | `LoginPage` 登入 | 400 帳號或密碼錯；403 未驗證 |
| POST | `/api/auth/forgot-password` | 公開 | JSON `email` | `{message}`；帳號不存在也回相同訊息 | `LoginPage` 忘記密碼 | 400 無 email |
| POST | `/api/auth/reset-password` | 公開 | JSON `token,newPassword` | `{message}` | `ResetPasswordPage` | 400 缺欄位或 token 無效／過期 |
| POST | `/api/auth/verify-email` | 公開 | JSON `token` | `{message}` | `VerifyEmailPage` | 400 無 token、無效或已驗證 |
| GET | `/api/auth/me` | B | 無 | `User`（找不到時原程式可能回 `null`） | `App` 啟動驗證；`ChatPage` | 401/403 JWT |
| PUT | `/api/auth/update` | B | multipart `name,department,phone,gender`，可附 `avatar` 圖片 | 更新後 `User` | `ProfilePage` 個資／頭像 | 401/403 JWT 或上傳錯誤 |
| GET | `/api/auth/portal` | 公開 | 無 | 302 至 NCU Portal 授權頁 | `LoginPage` Portal 按鈕 | 外部設定／服務相關 |
| GET | `/api/auth/portal/callback` | 公開 | query `code` | 302 至前端 `/?token=<JWT>` | Portal 回呼，`App` 讀取 query token | 無 code：302 `/login?error=no_code`；失敗：302 `/login?error=auth_failed` |
| GET | `/api/auth/users/:id` | 公開 | path `id` | `{id,name,department,avatar,rating,reviewCount}`；後二者原站固定 `4.8/12` | `SellerPage` | 404 用戶不存在 |

Task 3 Java 實作已修正原 `reset-password` 未寫入資料庫的問題，並以重設後登入測試驗證。Portal 回呼維持 `/login?error=...`；React 現會顯示錯誤訊息。Portal 尚未設定時，`GET /api/auth/portal` 會轉址到 `/login?error=portal_unavailable`，避免瀏覽器停在設定錯誤的 JSON 頁面。
原登入表單標示「學號 / Email」，但 Node 後端只查 email。Java 的 `POST /api/auth/login` 保留 `email` 輸入欄位，並接受其中填入學號或 email，以符合現有畫面。
五個匿名 Auth POST 共用每 IP 每 15 分鐘 300 次的速率限制。Portal 綁定相同學號與信箱的未驗證本機帳號時，會廢除既有密碼，避免預先註冊的帳號在 Portal 驗證後被他人登入。

## Products（8）

| Method | Path | 認證 | 輸入 | 成功回應 | 頁面呼叫點 | 主要錯誤 |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/api/products` | 公開 | query `sellerId?`, `excludeUserId?` | `Product[]`，每筆附 `seller:{name,department,avatar}` 與 `favoritesCount`；無 sellerId 僅 `active`，有 sellerId 排除 `sold`，皆排除 deleted | `HomePage`；`SellerPage` | 500 `{message}` |
| GET | `/api/products/my` | B | 無 | 自己未刪商品的 `Product[]`，含已售 | `ProfilePage` | 401/403 JWT |
| GET | `/api/products/:id` | 公開 | path `id` | `Product` 加 `seller:{name,department,avatar}` | `ProductDetailPage`；`ChatPage` | 404 商品不存在 |
| POST | `/api/products` | B | multipart `title,price` 由 controller 驗證必填；`description,category` 也為資料庫必填欄位；其餘 `status,location,condition,deliveryMethod,negotiable,images[]` | 201 `Product`；`images` 為 JSON 字串；碳估算背景更新 | `PostPage` | 400 缺 title/price；缺 description/category 可能為 500；上傳錯誤 |
| PUT | `/api/products/:id` | B | multipart `title,price,description,category,status,location,condition,existingImages,imageOrder,images[]`；`existingImages` 是 JSON 陣列字串，`imageOrder` 是舊圖片路徑與 `new-token-N` 的 JSON 陣列字串 | 更新後 `Product` | `ProfilePage`、`SellerPage` 商品編輯；**`SellerPage` 的保留按鈕也錯誤呼叫此路由並送 `{reserved}` JSON** | 404 商品不存在；403 非賣家 |
| PATCH | `/api/products/:id/reserve` | B | 無 body；切換 `reserved` | 更新後 `Product` | `ProfilePage` 保留切換 | 404 商品不存在；403 非賣家 |
| DELETE | `/api/products/sold/all` | B | 無 | `{message,count}`；只將自己已售且未刪商品標為 deleted | `ProfilePage` 清理已售商品 | 401/403 JWT |
| DELETE | `/api/products/:id` | B | path `id` | `{message}`；軟刪除 | `ProfilePage`、`SellerPage` | 404 商品不存在；403 非賣家 |

商品編輯的原 controller 以 `imageOrder` 決定順序，解析失敗才用 `existingImages` 加新圖；即使沒有圖片欄位也會重寫 `images`。原 `SellerPage` 保留按鈕曾以 `PUT` 呼叫，無法更新 `reserved`；Task 4 已改用既有 `PATCH /reserve`。

Task 4 Java 實作驗證 `imageOrder`、既有圖片歸屬，以及 1–5 張非空且格式有效的圖片；錯誤時不留下商品列或新上傳檔。`products.images` 仍回傳原有 JSON 字串，並與 `item_images` 順序資料在同一交易中同步。建立／編輯 API 只接受 `active` 狀態，禁止直接標成 `sold`；僅賣家確認購買請求會將商品售出。發布成功後，`PostPage` 依建立回應的 ID 開啟新商品詳情。商品詳情對軟刪除商品回 404。收藏清單仍回傳已下架商品及 `deleted: true`，供使用者取消收藏；前端不再導向其詳情。`SellerPage` 的保留按鈕已改用 `PATCH /reserve`。上架與編輯時，前端將 HEIC/HEIF 轉為 JPEG 後預覽及上傳。商品、收藏與檢舉資料由 PostgreSQL 保存；八個商品路由不是八筆固定資料。

## Chat（6）

| Method | Path | 認證 | 輸入 | 成功回應 | 頁面呼叫點 | 主要錯誤 |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/api/chat` | B | 無 | 聊天摘要陣列 `{id,partnerId,name,avatar,department,lastMsg,time,unread}[]`，按 updatedAt 倒序 | `App` 聊天徽章／列表 | 401/403 JWT |
| GET | `/api/chat/:chatId/messages` | B | path `chatId` | `Message[]`，按 createdAt 升序，附 `sender,product` | `ChatPage` | 原 controller 未檢查參與者；移植時應補權限測試 |
| POST | `/api/chat/initiate` | B | JSON `targetUserId` | 已存在：200 `Chat`；新建：201 `Chat`；皆含 `id,participants:[{id,name,avatar}],createdAt,updatedAt` | `ProductDetailPage` 聯絡賣家 | 400 缺 ID／自己；404 用戶不存在 |
| POST | `/api/chat/:chatId/messages` | B | multipart `content?`, `image?`, `productId?`，至少一項 | 201 `Message`，附 `sender`，商品分享時附 `product` | `ChatPage` | 400 無內容；403 非參與者 |
| PUT | `/api/chat/:chatId/read` | B | 無 | `{success:true}` | `App` 聊天已讀 | 403 非參與者 |
| DELETE | `/api/chat/:chatId` | B | 無 | `{success:true,message}` | `ChatPage` 刪除聊天 | 403 非參與者 |

Task 6 Java 實作沿用 PostgreSQL 儲存聊天室、訊息與通知。讀取訊息也驗證參與者；不存在的聊天室回 404，非參與者回 403。傳送訊息支援單獨文字、圖片或商品分享，聊天圖片由 `/uploads/**` 提供。刪除對話依原站語意刪除雙方共用聊天室及其訊息，並在資料庫提交後移除聊天圖片。React 使用上述 HTTP 路由；送出訊息及進入對話頁時重新讀取列表，接收方停留在同一畫面時需再次進入對話或重新載入，沒有 Socket.IO 即時推送。清理排程在 `Asia/Taipei` 每日 03:00 執行：刪除嚴格早於 7 天的訊息及其圖片、已讀通知；刪除嚴格早於 30 天的取消交易；對嚴格早於 30 天的軟刪商品清除圖片檔與 `images` 欄位，保留商品資料列。

## Notifications（5）

| Method | Path | 認證 | 輸入 | 成功回應 | 頁面呼叫點 | 主要錯誤 |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/api/notifications` | B | 無 | `Notification[]`，每筆另有 `time` 中文相對時間字串 | `App` 載入通知／徽章；`NotificationPage` 使用資料 | 401/403 JWT |
| PUT | `/api/notifications/:id/read` | B | path `id` | `{success:true}` | `App` 單筆已讀 | 404 非本人或不存在 |
| PUT | `/api/notifications/read-all` | B | 無 | `{success:true}` | `App` 全部已讀 | 401/403 JWT |
| DELETE | `/api/notifications/:id` | B | path `id` | `{success:true}` | `App` 單筆刪除 | 404 非本人或不存在 |
| DELETE | `/api/notifications/read/all` | B | 無 | `{success:true}` | `App` 刪除全部已讀 | 401/403 JWT |

## Favorites（4）與 Reports（1）

| Method | Path | 認證 | 輸入 | 成功回應 | 頁面呼叫點 | 主要錯誤 |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/api/favorites` | B | 無 | 收藏商品 `Product[]`，每筆附 `seller:{name,department,avatar}` | `ProfilePage` 收藏清單 | 401/403 JWT |
| GET | `/api/favorites/check/:productId` | B | path `productId` | `{isFavorited:boolean}` | `ProductDetailPage` | 401/403 JWT |
| POST | `/api/favorites/:productId` | B | path `productId` | 201 `{message,favorite:Favorite}` | `ProductDetailPage` | 400 自己商品／已收藏；404 商品不存在 |
| DELETE | `/api/favorites/:productId` | B | path `productId` | `{message}` | `ProductDetailPage`、`ProfilePage` | 404 未收藏 |
| POST | `/api/reports` | B | JSON `productId,reason` | 201 `{message,report:Report}`；另建立賣家通知 | `ProductDetailPage` 檢舉 | 400 缺欄位／自己商品；404 商品不存在 |

## Transactions（6）與 Ratings（3）

| Method | Path | 認證 | 輸入 | 成功回應 | 頁面呼叫點 | 主要錯誤 |
| --- | --- | --- | --- | --- | --- | --- |
| GET | `/api/transactions/carbon-stats` | 公開 | 無 | `{totalCarbonSaved:number}`；僅計入已有 confirmed/completed 交易的商品碳量 | `LandingPage` | 500 `{message}` |
| GET | `/api/transactions/product/:productId/status` | B | path `productId` | `{hasPendingRequest:boolean,transaction:Transaction\|null}`；查本買家 pending 或 confirmed | `ProductDetailPage` | 401/403 JWT |
| POST | `/api/transactions` | B | JSON `productId` | 201 `Transaction`，附 `product` 與 `buyer:{id,name,avatar}`；建立賣家購買通知 | `ProductDetailPage` 購買請求 | 400 買自己的商品／重複 pending；404 商品不存在 |
| PATCH | `/api/transactions/:transactionId/confirm` | B | path `transactionId`，無 body | `Transaction`，附 `product`, `buyer:{id,name}`, `seller:{id,name}`；狀態 confirmed，商品 sold，雙方收到評價通知 | `App` → `NotificationPage` 賣家確認 | 400 非 pending；403 非賣家；404 不存在 |
| PATCH | `/api/transactions/:transactionId/cancel` | B | path `transactionId`，無 body | 更新後 `Transaction`；賣家取消另通知買家 | `App` → `NotificationPage` 取消 | 400 非 pending；403 非當事人；404 不存在 |
| GET | `/api/transactions/:transactionId` | B | path `transactionId` | `Transaction`，附 `product`（含 `seller`）、`buyer`、`seller`、`ratings` | `RatingPage` | 403 非當事人；404 不存在 |
| POST | `/api/ratings` | B | JSON `transactionId,score,comment?`；`score` 1–5 | 201 `Rating`；雙方各一筆後交易變 completed | `RatingPage` | 400 分數錯／未 confirmed／重複；403 非當事人；404 交易不存在 |
| GET | `/api/ratings/user/:userId` | 公開 | path `userId` | `{averageScore,totalRatings,ratings:Rating[]}`；每筆附 `rater:{id,name,avatar}` 與 `transaction.product:{id,title}` | `SellerPage`、`ProductDetailPage`、`ProfilePage` | 500 `{message}` |
| GET | `/api/ratings/transaction/:transactionId/status` | B | path `transactionId` | `{hasRated:boolean,rating:Rating\|null}` | `RatingPage` | 401/403 JWT |

## 前端位址與已知差異

- `SystemDesign/frontend/vite.config.js` 預設把既有頁面所用的 `VITE_API_URL` 設成空字串，使 fetch、圖片及 Portal 入口走同源 `/api`、`/uploads`。開發伺服器將 `/api`、`/uploads` 代理到 `VITE_API_PROXY_TARGET`（預設 `http://localhost:8080`）；`frontend/.env.example` 提供設定範本。部署到非同源 API 時可明確設定 `VITE_API_URL`，建置後會固定在 bundle 中。
- React 使用 `App.jsx` 的頁面狀態導覽，分享連結以 `#product-<id>`、重設密碼以 `#reset-password=<token>`、驗證信以 `#verify-email=<token>` 導向；此 Task 保留其導覽實作。
- Task 5 Java 端已實作交易、評價、通知路由。賣家確認時以商品資料列鎖避免重複成交，並取消該商品其他待處理請求、通知買家；有成交記錄的商品不可重新上架或再次成交。評價狀態僅開放交易當事人查詢。Task 7 於發布提交後背景呼叫 Gemini，要求回傳 JSON 數值 `carbonSaved`（kg）；商品欄位 `carbonEstimationStatus` 使用 `waiting`、`succeeded`、`failed`。建立回應初值為 `waiting` 和 `0`，有效結果會更新數值與狀態；缺少金鑰、服務錯誤或無效結果會標記 `failed`，商品仍維持上架，不重試。估算晚於售出完成時只更新碳欄位，不會覆寫 `sold`。碳減量統計只計入已有 confirmed/completed 交易的商品，且每商品計一次。
- 上表其餘路由記錄原始 HTTP 行為，**不表示 Java 端全部已完成**。原站商品詳情可查到軟刪商品，聊天訊息列表缺少參與者檢查；後續 Java 實作與測試需按計畫的安全與一致性要求處理，同時核對對外欄位。
