# Danh Sách Chức Năng Chính & Theo Dõi Kiểm Thử - Holiday E-Commerce

Tài liệu tổng hợp các chức năng cốt lõi của hệ thống **Holiday** và trạng thái kiểm thử thực tế.

---

## 1. Bảng Theo Dõi Kiểm Thử (3 tính năng / đợt)

### Đợt 1 (Đã kiểm thử)
- [x] **Xác thực (`auth`)**: Đăng ký tài khoản mới, xác minh OTP qua email/Redis, tự động đăng nhập vào `/b2c`.
- [x] **Cổng B2C & Sản phẩm (`products`)**: Hiển thị danh sách 10 sản phẩm, lọc theo danh mục ("Áo"), xem chi tiết sản phẩm & chọn biến thể (Size/Color).
- [x] **Giỏ hàng & Checkout (`orders`)**: Thêm sản phẩm vào giỏ, mở modal Thanh Toán với thông tin người nhận điền sẵn.

### Đợt 2 (Đã kiểm thử)
- [x] **Đặt hàng & Lịch sử đơn hàng (`orders`, `payment`)**: Đặt hàng COD thành công (`#721172234896`, `150.000đ`), đơn hàng hiển thị đúng tại `/b2c/orders`.
- [x] **Khuyến mãi & Voucher (`promotions`)**: Mở modal Ví Ưu Đãi bình thường (chưa có voucher khả dụng cho tài khoản mới; nhập mã không hợp lệ giữ nguyên giá).
- [x] **Hậu mãi & Đổi trả (`aftersales`)**: Trang `/b2c/returns` tải bình thường, hiển thị đúng quy tắc chỉ cho đổi trả khi đơn ở trạng thái `Đã giao`.

### Đợt 3 (Đã kiểm thử)
- [x] **Tương tác thời gian thực (`inbox`)**: Đã kiểm thử realtime 2 chiều **Customer (`5173`) ↔ Admin (`5174`)** không cần F5; kết nối SSE `/api/v1/notifications/stream` mở thành công (`200 OK`).
- [x] **Hồ sơ cá nhân (`profile`)**: Mở modal `Tài khoản của tôi` thành công, hiển thị đầy đủ 3 tab: Thông tin, Số đo cơ thể, Mật khẩu.
- [x] **Quản trị & Thống kê (`dashboard`, `users`)**: Chặn đúng quyền Customer khi truy cập `/dashboard`; đăng nhập Admin (`admin@holiday.com` + 2FA) tải đầy đủ Dashboard, Sản phẩm, Đơn hàng, Nhân sự, Khuyến mãi, Hậu mãi, Inbox; Sidebar hỗ trợ thu gọn/mở rộng.

---

## 2. Danh Sách Lỗi Đã Khắc Phục & Ghi Chú

1. **[Realtime / Gateway CORS]** Đã sửa `realtime-websocket-route` trong `api-gateway/src/main/resources/application.yml` (chuyển sang `http://localhost:8084` + `DedupeResponseHeader`, thêm `localhost:5174` vào `globalcors`).
2. **[Realtime / Redis Pub/Sub]** Đã sửa `RedisChatPublisher`/`Subscriber` và `RedisNotificationPublisher`/`Subscriber` từ `GenericJacksonJsonRedisSerializer` (bị deserialize `record` thành `LinkedHashMap`) sang `StringRedisTemplate` + `ObjectMapper` (`:realtime-service:test` pass).
3. **[Realtime / Frontend WebSocket & SSE]**
   - Sửa `useChatWebSocket.ts` dùng `conversationIdRef`, `onAdminUpdateRef`, `beforeConnect` lấy token mới từ Redux store, và giới hạn `getPresence()` chỉ gọi ở Admin/Staff.
   - Sửa `NotificationMenu.tsx` unwrap `res.data` (hết lỗi `Cannot read properties of undefined (reading 'map')`) và bổ sung kết nối SSE `/api/v1/notifications/stream`.
4. **[Admin UI]** Thêm nút thu gọn/mở rộng vào `AdminSidebar.tsx` (lưu trạng thái vào `localStorage`).
5. **[Auth / Google OAuth — Ngoài phạm vi code]** `accounts.google.com/gsi/button` trả về `403` do `http://localhost:5173` (và `5174`) chưa được thêm vào *Authorized JavaScript origins* trên Google Cloud Console.
6. **[Auth / Refresh Token — Hành vi chuẩn]** `POST /api/v1/auth/refresh` trả về `401` khi người dùng chưa đăng nhập ở `/login`.
7. **[Commerce / Orders — Kiểm thử biên cực đoan]** `OrderServiceImpl.java` ném `RuntimeException` thô khi hủy/cập nhật đơn hàng không tồn tại, IDOR (user khác hủy đơn) hoặc sai trạng thái dẫn đến `HTTP 500` → **Đã sửa** (TDD `OrderServiceBoundaryTest`) sang `AccessDeniedException` (`403`), `ResourceNotFoundException` (`404`), `IllegalStateException` (`400`).
8. **[Aftersales / Returns — Kiểm thử biên cực đoan]** `ReturnService.createReturn` bị `FeignCircuitBreakerInvocationHandler` bọc `FeignException$BadRequest` gây `HTTP 500` khi IDOR hoặc `orderId` không tồn tại → **Đã sửa** (`unwrapFeignException` trong `ReturnService.java` + TDD `ReturnServiceTest`) trả về chuẩn `403` / `404` / `400`.
9. **[Realtime / Chat — Kiểm thử biên cực đoan]** `ChatService.getMessages` không giới hạn `limit` (gửi `limit=99999`) → **Đã sửa** clamp `safeLimit` trong `[1, 100]` (`ChatRateLimitAndLockTest`).

---

## 3. Kiến Trúc Microservices (`microservices/`)

| Dịch vụ | Vai trò & Chức năng chính |
| :--- | :--- |
| **`api-gateway`** | Cổng điều phối duy nhất (Spring Cloud Gateway), định tuyến request, xử lý CORS và xác thực tập trung. |
| **`identity-service`** | Quản lý định danh, xác thực JWT, 2FA OTP, Google OAuth2, quản lý User và phân quyền RBAC. |
| **`commerce-service`** | Xử lý nghiệp vụ thương mại lõi: Sản phẩm, Biến thể, Tồn kho, Giỏ hàng, Đơn hàng, Thanh toán (PayOS) và Khuyến mãi/Voucher (áp dụng Saga & Transactional Outbox). |
| **`aftersales-service`** | Xử lý các nghiệp vụ sau bán hàng: Yêu cầu đổi trả, hoàn tiền, bảo hành và khiếu nại. |
| **`realtime-service`** | Cung cấp kênh giao tiếp thời gian thực: Chat WebSocket STOMP (Redis Pub/Sub) và luồng thông báo SSE. |
| **`common-library`** | Thư viện dùng chung chứa `BaseEntity`, DTOs, Kafka Events và các cấu hình chuẩn cho toàn bộ microservices. |
