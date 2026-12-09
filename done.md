# Danh sách Chức năng & Task Hệ thống đã hoàn thiện (`Holiday`)

> Tổng hợp toàn bộ các chức năng của hệ thống **Holiday E-Commerce Platform** theo luồng người dùng **từ ngoài đăng nhập vào các phân hệ bên trong** (cả Frontend React & Backend Microservices), kèm trạng thái hoàn thiện đến thời điểm hiện tại.

---

## 1. Lối vào hệ thống & Xác thực (Public → Auth)

| Chức năng | Frontend (`client/`) | Backend API (`identity-service`) | Trạng thái |
| :--- | :--- | :--- | :---: |
| Trang chủ / Điều hướng khởi đầu | `/` (`App`) | — | [x] |
| Đăng nhập khách hàng / đại lý | `/login` (`UserLoginPage`) | `POST /api/v1/auth/login` | [x] (đã test Docker) |
| Đăng nhập Quản trị / Nhân viên (+ 2FA) | `/admin-login` (`AdminLoginPage`) | `POST /api/v1/auth/login` → `/verify-2fa` | [x] (Admin bật `require2fa`) |
| Đăng nhập bằng Google OAuth2 | `/login` (`GoogleLogin`) | `POST /api/v1/auth/google` | [x] (cần `GOOGLE_CLIENT_ID` để test) |
| Đăng ký tài khoản Khách hàng | `/register` (`RegisterPage`) | `POST /api/v1/auth/register` | [x] |
| Đăng ký hồ sơ Đại lý B2B | `/register` | `POST /api/v1/auth/register/agent` | [x] |
| Quên mật khẩu & Đặt lại mật khẩu | `/forgot-password`, `/reset-password` | `POST /api/v1/auth/forgot-password`, `/reset-password` | [x] (cần `MAIL_PASSWORD` để gửi mail thật) |
| Làm mới Token, Đổi mật khẩu & Đăng xuất | Interceptor / Profile | `POST /refresh` (HttpOnly Cookie), `/change-password`, `/logout` | [x] (lưu Refresh Token trên Redis) |

---

## 2. Hồ sơ cá nhân & Upload Media (Sau khi đăng nhập)

| Chức năng | Frontend (`client/`) | Backend API (`identity` + `media`) | Trạng thái |
| :--- | :--- | :--- | :---: |
| Cập nhật thông tin cá nhân | `/admin/settings` (`AdminProfile`) | `PUT /api/v1/users/me` | [x] |
| Đổi ảnh đại diện (Avatar) | Profile / Settings | `POST /api/v1/users/me/avatar` | [x] |
| Upload ảnh/tài liệu lên Cloud | Dùng trong sản phẩm / hồ sơ | `POST /api/v1/media/upload` (`media-service`) | [x] (cần `CLOUDINARY_*` khi chạy thật) |

---

## 3. Phân hệ Khách hàng B2C (`/b2c`)

| Chức năng | Frontend (`client/`) | Backend API | Trạng thái |
| :--- | :--- | :--- | :---: |
| **Xem, tìm kiếm & lọc sản phẩm** | `/b2c` (`B2CPortal`) | `GET /api/v1/products`, `/products/colors` (`product-service`) | [x] (đã test MongoDB CQRS Read + Redis Cache) |
| **Ví Voucher cá nhân & Kiểm tra mã** | `/b2c/promotions` (`MyPromotions`) | `GET /api/v1/promotions/my-vouchers`, `POST /validate`, `DELETE /my-vouchers/{id}` | [x] (mã mới fix DTO `PromotionDTO`, cần test lại flow áp mã) |
| **Đặt hàng COD + Chống bấm trùng** | `/b2c` (Checkout) | `POST /api/v1/orders` (`Idempotency-Key`) | [x] (đã test Docker: đơn + Outbox `PUBLISHED` + trừ kho Mongo/MySQL) |
| **Đặt hàng & Thanh toán PayOS** | `/payment/success`, `/payment/cancel` (`PaymentResultPage`) | `POST /api/v1/orders` (`PAYOS`) + `POST /api/v1/payment/webhook` | [x] (code xong, cần điền `PAYOS_*` trong `.env` để test link & webhook) |
| **Lịch sử đơn hàng & Hủy đơn** | `/b2c/orders` (`OrderHistoryPage`) | `GET /api/v1/orders/my-orders`, `POST /api/v1/orders/{id}/cancel` | [x] (đã test Docker hủy đơn tự hoàn tồn kho) |
| **Thông báo cá nhân & Real-time SSE** | `NotificationMenu` | `GET /api/v1/notifications/my`, `PUT /read`, `GET /stream` | [x] (đã test MongoDB TTL 90d + GET `/my`) |
| **Chat hỗ trợ khách hàng real-time** | Widget Chat | `/api/v1/chat/start`, `/my-conversations`, `/{id}/messages`, `/{id}/read`, WS `/chat.send`, `/chat.typing` | [x] (đã test MongoDB + Cursor + Aggregation) |

---

## 4. Phân hệ Đại lý B2B (`/b2b`)

| Chức năng | Frontend (`client/`) | Backend API | Trạng thái |
| :--- | :--- | :--- | :---: |
| Đặt đơn hàng sỉ B2B | `/b2b/portal` (`B2BOrderTab`) | `POST /api/v1/orders` | [x] |
| Lịch sử đơn hàng đại lý | `/b2b/history` (`B2BHistoryTab`) | `GET /api/v1/orders/my-orders` | [x] |
| Ví khuyến mãi đại lý | `/b2b/promotions` (`MyPromotions`) | `/api/v1/promotions/my-vouchers` | [x] |
| Theo dõi hạng & tiến độ chiết khấu | `/b2b/tier` (`TierProgress`) | Dữ liệu đơn hàng / user | [x] (UI + luồng đơn hàng) |

---

## 5. Phân hệ Quản trị & Nhân viên (`/admin` — Role `ADMIN` / `STAFF`)

| Chức năng | Frontend (`client/`) | Backend API | Trạng thái |
| :--- | :--- | :--- | :---: |
| **Dashboard thống kê doanh thu & đơn** | `/admin/dashboard` (`AdminOverview`) | `GET /api/v1/dashboard/metrics` (`order-service`) | [x] (đã tối ưu SQL `GROUP BY` + batch user) |
| **Quản lý Sản phẩm & Tồn kho** | `/admin/products` (`AdminProducts`) | `GET /all`, `POST`, `PUT /{id}`, `DELETE /{id}` (`/api/v1/products`) | [x] (MySQL Write → Kafka Sync → MongoDB Read + Redis Cache Evict) |
| **Quản lý Đơn hàng & Gửi lại Email** | `/admin/orders` (`AdminOrders`) | `GET /all`, `PATCH /{id}`, `POST /{id}/resend-email`, `/resend-all-failed-emails` | [x] |
| **Quản lý Khuyến mãi / Voucher** | `/admin/promotions` (`AdminPromotions`) | `GET/POST/PUT/DELETE/PATCH` `/api/v1/staff/promotions/**` | [x] *(Lưu ý Gateway cần thêm path `/api/v1/staff/promotions/**` nếu gọi qua 8080)* |
| **Quản lý Nhân viên & Khách hàng** | `/admin/users`, `/admin/customers` | `/api/v1/admin/users` (`/staff`, `/customers`, `/{id}/status`, `/{id}/permissions`) | [x] |
| **Quản lý & Duyệt Đại lý + Công nợ** | `/admin/agents` (`AdminAgents`) | `/api/v1/admin/agents` (`GET`, `/approve`, `/reject`, `/credit`) | [x] |
| **Quản lý Vai trò & Phân quyền RBAC** | Trong quản trị Users | `/api/v1/admin/roles` (`/permissions`, `GET/POST/PUT`) | [x] |
| **Hộp thư CSKH & Bot trả lời** | `/admin/inbox` (`AdminInbox`) | `GET /conversations`, `POST /{id}/bot-reply`, `GET /presence`, WS `/chat.*` | [x] (MongoDB + Redis Pub/Sub) |
| **Thông báo quản trị (Admin SSE)** | `NotificationMenu` | `GET /api/v1/notifications`, `PUT /read`, `GET /stream` | [x] |

---

## 6. Hạ tầng & Nền tảng đã hoàn thiện phía sau

- **Kiến trúc & Bảo mật:** 12 modules Spring Boot `4.2.0` + Spring Cloud `2026.0.0`, `api-gateway` WebFlux (`8080`), Eureka (`8761`), Config Server (`8888`), JWT stateless dùng chung (`DownstreamJwtSecurityAutoConfiguration`).
- **Dữ liệu & Hiệu suất:** Polyglot Persistence (5 DB MySQL giao dịch + 3 DB MongoDB cho `notification`, `chat`, `product` CQRS), Redis Cache, Java 21 Virtual Threads, HikariCP, Hibernate Batching, Feign HC5.
- **Độ tin cậy phân tán (Chặng 2):** Outbox (`FOR UPDATE SKIP LOCKED` + Broker ACK), Idempotent Consumer (`processed_events`), `@RetryableTopic` + DLT, `Idempotency-Key`, bù trừ tồn kho + voucher, Atomic Stock Update chống deadlock, PayOS Webhook idempotency.

---

## Phần còn mở để hoàn thiện / test tiếp sau
1. **Điền key môi trường thật trong `microservices/.env`:** `PAYOS_CLIENT_ID`, `PAYOS_API_KEY`, `PAYOS_CHECKSUM_KEY`, `MAIL_PASSWORD`, `CLOUDINARY_*`, `GOOGLE_CLIENT_ID` để test end-to-end các luồng thanh toán PayOS, email, Google Login và upload media.
2. **Bổ sung route nhỏ ở Gateway:** Thêm `/api/v1/staff/promotions/**` vào `api-gateway/src/main/resources/application.yml` để trang Admin Promotions gọi qua Gateway `8080` không bị 404.
3. **Các bài test & chặng tiếp theo:** Test Voucher + `k6`/`JMeter` flash-sale concurrency (Chặng 2 DoD) → **Chặng 3** (Elasticsearch, Prometheus/Grafana/Loki, Rate Limiter, RS256 JWKS) → **Chặng 4** (Flyway, Testcontainers, Kubernetes).
