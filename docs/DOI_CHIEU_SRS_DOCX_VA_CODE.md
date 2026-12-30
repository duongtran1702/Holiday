# Đối chiếu SRS (`Holiday_Fashion.docx`) và Codebase hiện tại

- **Tài liệu tham chiếu:** [`Holiday_Fashion.docx`](<file:///D:/Holiday/Trần%20Trí%20Dương/Holiday_Fashion.docx>) (Service-based SRS) & [`Holiday_Fashion.xlsx`](<file:///D:/Holiday/Trần%20Trí%20Dương/Holiday_Fashion.xlsx>) (lịch trình mục tiêu `2026-12-07` → `2027-01-15`)
- **Phạm vi đối chiếu:** Backend [`microservices/`](file:///D:/Holiday/microservices), Frontend [`client/`](file:///D:/Holiday/client), tài liệu [`docs/`](file:///D:/Holiday/docs)

---

## 1. Đánh giá tổng quan mức độ ảnh hưởng

Nếu triển khai **100% đặc tả trong `Holiday_Fashion.docx`**, mức độ ảnh hưởng lên codebase hiện tại là **Rất lớn**:

- **Phần đã khớp (~40–50% ở mức khung):**
  - Cấu trúc 5 thành phần chạy độc lập + `common-library` đã khớp (`api-gateway` :8080, `identity-service` :8081, `commerce-service` :8082, `aftersales-service` :8083, `realtime-service` :8084).
  - Các luồng lõi vừa nâng cấp ở `identity-service` (đăng ký xác minh OTP qua Redis `PENDING_REG`, giới hạn sai OTP 5 lần, đăng nhập gộp Email + Google, khóa 3 lần/IP và 20 lần/giờ theo email, 2FA `challengeId`, grace period 15s khi refresh, thu hồi refresh token khi logout, gửi email `@Async` có retry) đã bám khá sát nghiệp vụ bảo mật cơ bản.
  - Khung module `aftersales-service` đã tách riêng thành công với các entity nền (`ReturnRequest`, `ReturnItem`, `ReturnItemQuota`, `BodyProfile`, `AftersalesOutboxEvent`, `ProcessedEvent`).
- **Phần lệch lớn (~50–60% ở mức chi tiết kỹ thuật, schema & hợp đồng API):**
  - Toàn bộ **tên bảng DB, Flyway migration, tách biến thể SKU (`catalog_variants`)**, **chuyển JWT từ `HS256` sang `RS256` + JWKS**, **bỏ hẳn luồng B2B Agent**, **tái cấu trúc checkout + trạng thái đơn/thanh toán trong `commerce-service`**, **hoàn thiện consumer/SSE/chat rate-limit ở `realtime-service`**, **cập nhật Frontend & bộ test `AC-01`..`AC-30`**.

---

## 2. Ảnh hưởng về Cơ sở dữ liệu, Migration & Phạm vi nghiệp vụ (Database & Scope)

### 2.1. Flyway Migration vs `ddl-auto: update`

- **Hiện trạng:** Code đang dùng Hibernate `ddl-auto: update`, chưa áp dụng quản lý schema theo phiên bản bằng **Flyway** trên từng schema.
- **Theo `.docx`:** Yêu cầu 3 schema MySQL tách biệt có quản lý **Flyway** cho từng service có DB quan hệ.
- **Tác động:** Cần tạo bộ script migration `V1__...` cho từng service và chuyển cấu hình sang `validate` để tránh lệch bảng giữa dev/staging/prod.

### 2.2. Đặt lại tiền tố & cấu trúc bảng (Schema Refactor)

Đối chiếu tên bảng hiện tại (`@Table` / `@CollectionTable` / `@Document`) với quy ước prefix trong `.docx`:

| Service                | Bảng / Collection hiện có trong code                                                                                                                                                                                            | Khác biệt / Cần bổ sung theo `.docx`                                                                                                                                                                                                                                                                                                                                                                                                                  |
| ---------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `identity-service`   | `users`, `roles`, `permissions`, `agent_profiles`                                                                                                                                                                          | Chưa có prefix `identity_*`; cần thêm **`identity_audit_logs`**; bảng `users` thiếu `must_change_password`; **`agent_profiles`** thuộc luồng B2B bị loại bỏ                                                                                                                                                                                                                                                                |
| `commerce-service`   | `products` (`product_colors`, `product_sizes`, `product_stocks`), Mongo `products_catalog`, `orders`, `order_items`, `invoices`, `promotions`, `user_voucher_wallets`, `outbox_events`, `processed_events` | Chưa có prefix `catalog_*`, `ordering_*`, `payment_*`, `promotion_*`; thiếu **`catalog_variants`** (`sku`, `CHECK quantity >= 0`, `low_stock_threshold`), **`catalog_product_images`**, **`catalog_size_charts`**, **`catalog_stock_movements`**; thiếu **`ordering_order_events`**; thiếu **`payment_anomalies`**, **`payment_refunds`**; thiếu **`promotion_usages`** |
| `aftersales-service` | `returns_requests`, `returns_photos`, `returns_items`, `returns_item_quotas`, `sizing_body_profiles`, `outbox_events`, `processed_events`                                                                            | Tên bảng domain đã bám prefix `returns_*` và `sizing_body_profiles`                                                                                                                                                                                                                                                                                                                                                                               |
| `realtime-service`   | Mongo `notifications`, `conversations`, `chat_messages`                                                                                                                                                                      | Thiếu Mongo **`processed_events`** để chống xử lý trùng event từ Kafka                                                                                                                                                                                                                                                                                                                                                                      |

### 2.3. Loại bỏ luồng B2B Agent

- **Hiện trạng:** [`IdentityDataSeeder.java`](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/core/config/IdentityDataSeeder.java) đang seed **28 permissions** (bao gồm `*_AGENTS`, `*_DEBTS`, `VIEW_USERS`/`CREATE_USERS`/`UPDATE_USERS`/`DELETE_USERS`, `CREATE_INBOX`) và **4 roles** (`ADMIN`, `STAFF`, `CUSTOMER`, `AGENT`), kèm `agent_profiles` và luồng B2B Agent (`AgentProfile`, `AdminAgentController`, `registerAgent`).
- **Theo `.docx`:** Không còn vai trò/luồng B2B Agent; đặc tả chuẩn hóa còn **23 permissions**.
- **Tác động:** Cần rà xóa `AgentProfile`, `AdminAgentController`, `registerAgent`, các permission `*_AGENTS` / `*_DEBTS`, `Promotion.targetType = AGENT` (nếu bỏ hẳn B2B) và phần giao diện/route B2B tương ứng ở Frontend.

---

## 3. Chi tiết ảnh hưởng theo từng Backend Service

### 3.1. `api-gateway` (:8080)

File cấu hình hiện tại: [`application.yml`](file:///D:/Holiday/microservices/api-gateway/src/main/resources/application.yml)

- **Chưa có tầng xác thực tại Gateway:** Hiện tại Gateway mới làm static routing sang `:8081..:8084`, chưa tự verify JWT **RS256** (JWKS) và chưa kiểm tra Redis `blacklist:token:*` cũng như `locked_user:<userId>`.
- **Thiếu header truy vết & bảo vệ nội bộ:** Chưa có filter gắn/forward `X-Request-Id`, `traceparent` và chưa chặn/xác thực `X-Internal-Key` cho các route `/api/v1/internal/**`.
- **Lệch route Promotion:** Gateway đang định tuyến `/api/v1/staff/promotions/**`, trong khi `.docx` quy định `/api/v1/admin/promotions/**`.

### 3.2. `identity-service` (:8081)

Các file chính đã kiểm tra: [`AuthenticationServiceImpl.java`](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/modules/auth/service/AuthenticationServiceImpl.java), [`OAuth2ServiceImpl.java`](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/modules/auth/service/OAuth2ServiceImpl.java), [`TwoFactorAuthServiceImpl.java`](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/modules/auth/service/TwoFactorAuthServiceImpl.java), [`TokenManagementServiceImpl.java`](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/modules/auth/service/TokenManagementServiceImpl.java), [`AuthController.java`](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/modules/auth/controller/AuthController.java), [`IdentityDataSeeder.java`](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/core/config/IdentityDataSeeder.java).

1. **Chuyển thuật toán JWT từ `HS256` sang `RS256` + JWKS (ảnh hưởng dây chuyền toàn hệ thống):**
   - Hiện tại dùng `JwtProvider` và `JwtTokenVerifier` với shared secret `HS256`.
   - `.docx` yêu cầu `identity-service` giữ private key để ký **`RS256`** kèm `kid`, mở endpoint `/internal/.well-known/jwks.json` để `api-gateway` và các service khác verify bằng public key.
2. **Google Login dùng ID Token thay vì Access Token:**
   - Hiện tại `OAuth2ServiceImpl` nhận `access_token` và gọi `tokeninfo` + `userinfo`.
   - `.docx` yêu cầu Frontend gửi **Google ID Token** và backend verify chữ ký + `aud` bằng thư viện `GoogleIdTokenVerifier`.
3. **Khóa người dùng tức thời (`locked_user:<userId>`):**
   - Chưa có cơ chế ghi key Redis `locked_user:<userId>` (TTL 5 phút) khi Admin khóa tài khoản để ép từ chối mọi request còn hạn Access Token tại Gateway/các service.
4. **Audit Log tập trung (`identity_audit_logs`):**
   - Chưa có bảng `identity_audit_logs`, Kafka consumer đọc topic `audit.events` (ví dụ `AUDIT_RECORDED` từ `aftersales-service` hoặc `commerce-service`), và API `GET /api/v1/admin/audit-logs`.
5. **Bắt buộc đổi mật khẩu & Internal stats:**
   - Thiếu cột/luồng `must_change_password`.
   - Thiếu endpoint `GET /internal/stats/new-customers` phục vụ `reporting` của `commerce-service`.
6. **Chuẩn hóa Role/Permission:**
   - Đang seed 28 permissions và 4 roles (`ADMIN`, `STAFF`, `CUSTOMER`, `AGENT`) -> cần thu gọn về đúng 23 permissions theo `.docx`.

### 3.3. `commerce-service` (:8082) — **Service chịu ảnh hưởng nặng nhất**

Các file chính đã kiểm tra: [`Product.java`](file:///D:/Holiday/microservices/commerce-service/src/main/java/atmin/modules/product/entity/Product.java), [`Order.java`](file:///D:/Holiday/microservices/commerce-service/src/main/java/atmin/modules/order/entity/Order.java), [`Promotion.java`](file:///D:/Holiday/microservices/commerce-service/src/main/java/atmin/modules/promotion/entity/Promotion.java), [`OrderServiceImpl.java`](file:///D:/Holiday/microservices/commerce-service/src/main/java/atmin/modules/order/service/OrderServiceImpl.java), [`InternalOrderController.java`](file:///D:/Holiday/microservices/commerce-service/src/main/java/atmin/modules/order/controller/InternalOrderController.java), [`InternalProductController.java`](file:///D:/Holiday/microservices/commerce-service/src/main/java/atmin/modules/product/controller/InternalProductController.java), [`PaymentServiceImpl.java`](file:///D:/Holiday/microservices/commerce-service/src/main/java/atmin/modules/payment/service/PaymentServiceImpl.java), [`ProductService.java`](file:///D:/Holiday/microservices/commerce-service/src/main/java/atmin/modules/product/service/ProductService.java), [`DashboardService.java`](file:///D:/Holiday/microservices/commerce-service/src/main/java/atmin/modules/reporting/service/DashboardService.java).

1. **Ranh giới Modular Monolith (Spring Modulith):**
   - Chưa cấu hình kiểm thử biên module bằng Spring Modulith (`ApplicationModules.verify()`) để bảo đảm `catalog`, `media`, `ordering`, `payment`, `promotion`, `reporting` chỉ giao tiếp qua API nội bộ / domain event sạch.
2. **Module `catalog`:**
   - **Tồn kho hiện tại:** [`Product.java`](file:///D:/Holiday/microservices/commerce-service/src/main/java/atmin/modules/product/entity/Product.java) dùng `@ElementCollection` (`product_colors`, `product_sizes`, `product_stocks`) trên bảng `products` (`status`: `DRAFT`, `ACTIVE`, `OUT_OF_STOCK`).
   - **Theo `.docx`:** Tách bảng **`catalog_variants`** có `sku`, `low_stock_threshold`, ràng buộc DB `CHECK (quantity >= 0)`, cùng `catalog_product_images`, `catalog_size_charts`, `catalog_stock_movements` (lịch sử biến động kho).
   - **API & đồng bộ đọc:** `ProductController` đang dùng offset pagination (`page`/`size`), chưa có **cursor pagination** (`<= 48` item/trang), chưa có `availableFrom`, chưa có size chart, và chưa có job 5 phút đối soát (reconciliation) Mongo ↔ MySQL + fallback đọc MySQL khi Mongo gặp sự cố.
3. **Module `media`:**
   - Thiếu kiểm tra **magic bytes** thực tế của file ảnh (chỉ hỗ trợ JPEG/PNG/WebP, giới hạn `<= 5MB`).
4. **Module `ordering`:**
   - **Tồn dư Saga cũ:** [`OrderServiceImpl.java`](file:///D:/Holiday/microservices/commerce-service/src/main/java/atmin/modules/order/service/OrderServiceImpl.java) vẫn gọi `reduceStockBatch` tách rời khỏi `persistOrderWithOutbox`, và trong module vẫn còn `ProductSagaConsumer` / `PromotionSagaConsumer` từ kiến trúc microservices cũ. Theo `.docx`, sau khi gộp vào `commerce-service`, checkout (tạo đơn + trừ kho `catalog_variants` + giữ/khấu trừ voucher + ghi outbox) phải nằm trong **một local `@Transactional` duy nhất**, loại bỏ hoàn toàn saga trừ kho/voucher qua Kafka giữa các module nội bộ.
   - **Tách `payment_status` & trạng thái đơn:** [`Order.java`](file:///D:/Holiday/microservices/commerce-service/src/main/java/atmin/modules/order/entity/Order.java) đang gộp `OrderStatus` (`PENDING`, `PENDING_PAYMENT`, `PAID`, `COMPLETED`, `CANCELLED`) và `ShippingStatus` (`NOT_SHIPPED`, `SHIPPING`, `DELIVERED`). `.docx` yêu cầu tách rõ **`payment_status`** (`UNPAID`, `PAID`, `REFUND_PENDING`, `REFUNDED`) khỏi trạng thái đơn (`CONFIRMED`, `SHIPPING`, `DELIVERED`, ...), bổ sung `ordering_order_events`.
   - **Timeout & Scheduler:** Thiếu **`payment_expires_at` (15 phút)** + job tự hủy đơn quá hạn thanh toán để hoàn kho, job tự hoàn tất đơn sau **7 ngày** giao thành công, và xử lý webhook PayOS về muộn sau khi đơn đã hủy (`REFUND_PENDING`).
5. **Module `payment`:**
   - Thiếu bảng **`payment_anomalies`** (ghi nhận sai lệch webhook/số tiền/trạng thái), **`payment_refunds`** (theo dõi hoàn tiền thủ công/tự động), bộ API `/api/v1/admin/payments/**` và event `REFUND_COMPLETED`.
6. **Module `promotion`:**
   - Endpoint admin hiện đang đặt dưới `/api/v1/staff/promotions` (cần đổi về `/api/v1/admin/promotions` theo `.docx` + cập nhật Gateway & Frontend).
   - [`Promotion.java`](file:///D:/Holiday/microservices/commerce-service/src/main/java/atmin/modules/promotion/entity/Promotion.java) thiếu `max_discount_amount`, `start_date`, `per_user_limit`, và chưa có bảng `promotion_usages` theo dõi lượt dùng theo từng user/đơn.
7. **Module `reporting`:**
   - [`DashboardService.java`](file:///D:/Holiday/microservices/commerce-service/src/main/java/atmin/modules/reporting/service/DashboardService.java) chưa gọi sang `aftersales-service` (với cờ degrade **`partial = true`** khi aftersales lỗi/timeout), chưa gọi `GET /internal/stats/new-customers` của `identity-service`, và chưa cache qua key Redis `cache:dashboard`.

### 3.4. `aftersales-service` (:8083)

Các file chính đã kiểm tra trong `D:\Holiday\microservices\aftersales-service\src\main\java`: `ReturnRequest`, `ReturnItem`, `ReturnItemQuota`, `BodyProfile`, `AftersalesOutboxEvent`, `ProcessedEvent`, `ReturnService`, `SizingService`.

1. **Bảo mật dữ liệu ngân hàng hoàn tiền:** Trường `refund_bank_info` chưa được mã hóa **AES-GCM** ở tầng ứng dụng trước khi lưu DB.
2. **Tính toán hạn trả & số tiền hoàn:** Cần lấy mốc `deliveredAt` chuẩn xác và tính tiền hoàn theo tỷ lệ giảm giá/voucher + phí ship của đơn gốc thay vì tính đơn giản theo đơn giá item.
3. **Module `sizing`:** `SizingService` hiện mới dùng ngưỡng heuristic cứng; chưa đọc dữ liệu **`catalog_size_charts`** thực tế của từng sản phẩm từ `commerce-service`.
4. **Audit & Internal stats:** Chưa phát sự kiện `AUDIT_RECORDED` lên topic `audit.events` cho các thao tác duyệt/từ chối đổi trả; thiếu endpoint `GET /internal/stats/returns` cho `reporting`.

### 3.5. `realtime-service` (:8084)

Các file chính đã kiểm tra: [`SecurityConfig.java`](file:///D:/Holiday/microservices/realtime-service/src/main/java/atmin/core/security/SecurityConfig.java), [`WebSocketConfig.java`](file:///D:/Holiday/microservices/realtime-service/src/main/java/atmin/modules/chat/config/WebSocketConfig.java), [`ChatSubscriptionSecurityConfig.java`](file:///D:/Holiday/microservices/realtime-service/src/main/java/atmin/modules/chat/config/ChatSubscriptionSecurityConfig.java), [`NotificationKafkaConsumer.java`](file:///D:/Holiday/microservices/realtime-service/src/main/java/atmin/modules/notification/kafka/NotificationKafkaConsumer.java).

1. **Kafka Consumer & Idempotency:** `NotificationKafkaConsumer` hiện mới lắng nghe `payment-success-topic`; chưa consume đầy đủ 2 topic hợp nhất **`commerce.events`** và **`aftersales.events`**, và chưa có bảng Mongo **`processed_events`** để chống trùng tin nhắn.
2. **SSE Notifications:** Thiếu cơ chế **heartbeat 25 giây**, hỗ trợ **`Last-Event-ID`** để phát bù sự kiện khi rớt mạng, và **Redis Pub/Sub** để fan-out thông báo khi chạy nhiều instance.
3. **Chat WebSocket & Bảo mật:** Thiếu rate-limit Redis **`rate:chat:<userId>`** (10 tin nhắn / 10 giây); `SecurityConfig` đã check JWT + `blacklist:token:*` nhưng chưa check **`locked_user:<userId>`**.

---

## 4. Ảnh hưởng tới Frontend (`client/`), Kiểm thử & Tài liệu

### 4.1. Frontend [`client/src/features`](file:///D:/Holiday/client/src/features)

Các feature hiện có: `auth`, `dashboard`, `inbox`, `orders`, `payment`, `products`, `profile`, `promotions`, `users`.

- **Cần thêm mới màn hình/luồng:**
  - Luồng **đổi trả hàng (`returns`)** cho Khách hàng & Admin.
  - Tính năng **gợi ý kích thước (`sizing` / `BodyProfile`)** trên trang chi tiết sản phẩm & hồ sơ cá nhân.
  - Trang Admin: **`audit-logs`**, quản lý hoàn tiền & bất thường thanh toán (**`payment_refunds` / `payment_anomalies`**).
- **Cần chỉnh sửa luồng hiện tại:**
  - Nếu chuyển Google Login sang ID Token: cập nhật Google SDK ở `features/auth` gửi `id_token` thay vì `access_token`.
  - Nếu chuyển Catalog sang cursor pagination: sửa API client & state phân trang ở `features/products`.
  - Đồng bộ endpoint promotion (`/api/v1/admin/promotions` thay cho `/api/v1/staff/promotions`).
  - Gỡ bỏ UI/route liên quan đến B2B Agent nếu loại bỏ nghiệp vụ B2B.

### 4.2. Kiểm thử (Testing) & Chất lượng

- **Hiện trạng:** Chưa có bộ test tích hợp với **Testcontainers**, chưa có Spring Modulith test, chưa có Contract test giữa các service và chưa có script tải `k6`.
- **Theo `.docx`:** Đòi hỏi bao phủ bộ tiêu chí nghiệm thu **`AC-01`..`AC-30`** (kịch bản race-condition trừ kho, idempotency webhook PayOS, timeout 15 phút, SSE reconnect, bảo mật RS256/RBAC/locked_user, v.v.).

### 4.3. Tài liệu trong repo (`docs/`)

- Các tài liệu [`SRS.md`](file:///D:/Holiday/docs/SRS.md) và [`PROJECT_STRUCTURE.md`](file:///D:/Holiday/docs/PROJECT_STRUCTURE.md) hiện vẫn mô tả kiến trúc **12 module cũ** (trước khi gộp thành `commerce-service` / `aftersales-service` / `realtime-service`), cần được cập nhật lại để tránh lệch nguồn sự thật trong repo.

---

## 5. Hai phương án triển khai & Đề xuất

### Phương án A — Đập sửa 100% theo `Holiday_Fashion.docx` ngay lập tức

- **Nội dung:** Đổi toàn bộ sang `RS256`/JWKS, Flyway + đổi prefix toàn bộ bảng DB, tách `catalog_variants`, viết lại luồng `Order`/`Payment`, bỏ B2B Agent, hoàn thiện toàn bộ `aftersales` + `realtime` + `client` + bộ test `AC-01`..`AC-30`.
- **Rủi ro:** Lịch trình mục tiêu trong [`Holiday_Fashion.xlsx`](<file:///D:/Holiday/Trần%20Trí%20Dương/Holiday_Fashion.xlsx>) là 6 tuần (`2026-12-07` → `2027-01-15`, ~28–32 giờ/tuần); làm đồng loạt toàn bộ schema + RS256 + refactor checkout rất dễ gây vỡ dây chuyền, tốn nhiều thời gian fix tích hợp Docker & Frontend sát deadline.

### Phương án B — Chia 2 pha (Ưu tiên lõi sống còn trước `2027-01-15`, chuẩn hóa hạ tầng theo đợt)

- **Pha 1 (Làm ngay — ưu tiên bảo vệ dữ liệu & hoàn thành tính năng chạy được trước `2027-01-15`):**
  1. Dọn `commerce-service`: bỏ `ProductSagaConsumer`/`PromotionSagaConsumer`, gộp trừ kho + tạo đơn + outbox vào 1 `@Transactional` trong `OrderServiceImpl`, thêm `payment_expires_at` (15 phút) + job hủy đơn quá hạn hoàn kho, tách `payment_status` rõ ràng.
  2. Chuẩn hóa **3 Kafka topic** (`commerce.events`, `aftersales.events`, `audit.events`) + cập nhật `realtime-service` tiêu thụ đủ event + thêm `processed_events` trên Mongo + SSE heartbeat/Last-Event-ID.
  3. Hoàn thiện phần còn thiếu của `aftersales-service` (AES-GCM cho `refund_bank_info`, tính hoàn tiền chuẩn, UI `returns` & `sizing` trên `client/`) và đồng bộ path `/api/v1/admin/promotions`.
  4. Bổ sung **Testcontainers** cho các kịch bản lõi (`AC` đặt hàng trừ kho đồng thời, webhook PayOS idempotent, hoàn trả).
- **Pha 2 (Làm sau hoặc cuốn chiếu nếu kịp trước `15/01`):**
  1. Chuyển `HS256` → `RS256`/JWKS + xác thực JWT/blacklist/`locked_user` tại `api-gateway`.
  2. Tách `catalog_variants` + Flyway + đổi prefix toàn bộ bảng DB + cursor pagination.
  3. Bổ sung `identity_audit_logs`, `payment_anomalies`, `payment_refunds`, `reporting` gọi `aftersales`/`identity` (`partial = true`), Google ID Token, `k6`.

### Khuyến nghị (Recommended)

- **Chọn Phương án B.**
- **Lý do:** Theo [`Holiday_Fashion.xlsx`](<file:///D:/Holiday/Trần%20Trí%20Dương/Holiday_Fashion.xlsx>), quỹ thời gian tới `2027-01-15` là ~28–32 giờ/tuần. Phương án B giúp hệ thống chạy thông suốt toàn bộ luồng nghiệp vụ thương mại điện tử + đổi trả + realtime + đúng các ràng buộc an toàn giao dịch quan trọng nhất mà không bị kẹt hàng loạt lỗi breaking-change do đổi đồng thời tên bảng DB, Flyway và RS256 ở giữa chặng.
