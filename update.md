# Changelog Kiến trúc & Hiệu suất (`Holiday`)

> Tóm tắt các giai đoạn phát triển chính của dự án **Holiday E-Commerce Platform** (chỉ ghi nhận thay đổi lớn về kiến trúc, độ tin cậy và hiệu suất).

## Tổng quan các giai đoạn

| Giai đoạn | Ngày | Trọng tâm chính | Kiểm chứng build |
| :--- | :---: | :--- | :--- |
| **Nền tảng `[50ac8cf]`** | `2026-10-01` | Khởi tạo 12 microservices (Spring Boot 3.4, MySQL, Kafka, Redis) | Git `HEAD` (`476 files`) |
| **Chặng 0** | `2026-12-07` | Dọn `common-library`, gỡ xung đột classpath, thu hẹp scan & config | `PASS` (12/12 modules, `2m 17s`) |
| **Chặng 1 (+ 1.4 CQRS)** | `2026-12-07` | Polyglot Persistence (MongoDB cho `notification`, `chat`) & CQRS cho `product` | `PASS` (các module chuyển đổi + `docker compose config`) |
| **Nâng cấp Boot 4.2** | `2026-12-07` | Spring Boot `4.2.0` + Cloud `2026.0.0`, Virtual Threads, Redis Cache, Index | `PASS` (12/12 modules, `3m 44s`) |
| **Chặng 2 (+ Gia cố)** | `2026-12-07` | Outbox/Saga Idempotency, DLT, PayOS Webhook, bù trừ Voucher & chống Deadlock | `PASS` (6 modules liên quan, `42s` & `52s`) |

- **Biến động tích lũy (`microservices/` so với `HEAD`):** `123` file sửa/xóa (`+1,531 / -2,028` dòng) và `19` file tạo mới.

---

## 1. Nền tảng ban đầu (`[50ac8cf]` — `2026-10-01`)
- **Kiến trúc:** 12-module Microservices (Java 21, Spring Boot 3.4.0, Spring Cloud 2024.0.0), **Database-per-Service** trên 7 DB MySQL 8.0, Eureka, Config Server, API Gateway WebFlux, Kafka KRaft, Redis 7 và Zipkin.
- **Cơ chế nền:** Transactional Outbox + Saga (`order-service`), Resilience4j Circuit Breaker, Redis Pub/Sub cho chat real-time (`chat-service`), SSE cho thông báo (`notification-service`).

## 2. Chặng 0 — `2026-12-07` — Chuẩn hóa `common-library` & Ranh giới Service
- **Kiến trúc:** Xóa 14 cặp xung đột classpath (split-package/DTO trùng), tách Business Interface khỏi Internal Feign Contract, gom `UserClient`, `NotificationClient` và xác thực JWT về `common-library`, sửa lỗi Jackson runtime tại `identity-service`.
- **Hiệu suất & Vận hành:** Gỡ dependency nặng khỏi `common-library` để không rò rỉ sang WebFlux Gateway/`media-service`; thu hẹp `@ComponentScan` / `@EnableFeignClients` theo từng service; đồng bộ cấu hình qua `config-server`.
- **Thống kê:** `83` file tác động (`45` sửa, `31` xóa, `7` mới; `-547` dòng ròng) · `PASS` 12/12 modules.

## 3. Chặng 1 — `2026-12-07` — Polyglot Persistence & CQRS với MongoDB
- **Chuyển sang Document Model (`notification-service`, `chat-service`):** Thêm `mongo:7` vào Docker Compose, tách 2 service khỏi MySQL. Bổ sung TTL Index 90 ngày và Compound Index (ESR Rule) cho thông báo; nhúng `LastMessage`, dùng Aggregation Pipeline và batch user cho chat để triệt tiêu N+1.
- **CQRS cho `product-service` (Mục 1.4):** Giữ MySQL làm Write Side (ACID); đồng bộ qua Kafka (`product-catalog-sync-topic`, `AFTER_COMMIT`) sang MongoDB Read Side (`products_catalog`) nhúng sẵn biến thể tồn kho kèm Compound + Text Index, loại bỏ join nhiều bảng khi khách hàng duyệt sản phẩm.
- **Thống kê:** `20` files (Chặng 1 chính) + `12` files (Chặng 1.4 CQRS) · `PASS` các module liên quan & `docker compose config -q`.

## 4. Nâng cấp Spring Boot 4.2 & Tối ưu nền — `2026-12-07`
- **Nâng cấp Stack:** Lên Spring Boot `4.2.0` + Spring Cloud `2026.0.0` (Jackson 3, `RestClient.Builder`, WebFlux Gateway starter mới), đồng bộ hoàn toàn sang API không deprecated.
- **Hiệu suất & Giao dịch:** Bật Java 21 Virtual Threads, HikariCP pool, Hibernate batching và Feign HC5 keep-alive tại `config-server`; tách DB transaction khỏi HTTP call trong luồng đặt hàng; bật Redis Cache (`ProductCacheConfig`); chuyển `DashboardService` sang SQL `GROUP BY` + batch user; bổ sung MySQL Indexes.
- **Thống kê:** `23` files (`+333 / -164` dòng) · `PASS` 12/12 modules (0 deprecation warnings).

## 5. Chặng 2 — `2026-12-07` — Độ tin cậy phân tán, Idempotency & Flash-Sale Concurrency
- **Outbox & Saga:** `OutboxEventPublisher` dùng `FOR UPDATE SKIP LOCKED` và chờ Kafka ACK trước khi đánh dấu `PUBLISHED`; sửa lệch topic và bỏ hàm thừa ở `OrderSagaOrchestrator`.
- **Idempotent Consumer & DLT:** Chuẩn hóa `BaseProcessedEvent` + bảng `processed_events` (`INSERT IGNORE`) tại `order`, `product`, `promotion` để chống xử lý lặp Kafka; gắn `@RetryableTopic` (3 lần) + `@DltHandler` cho các consumer trọng yếu.
- **Checkout, Bù trừ & PayOS Webhook:** Hỗ trợ `Idempotency-Key` và lưu `paymentUrl` khi retry đơn `PAYOS`; hoàn trả cả tồn kho lẫn voucher nếu lưu đơn lỗi; gia cố webhook PayOS (`TransactionTemplate`, bắt trùng `unique(order_id)` thành công idempotent, chờ Kafka ACK trước khi commit `Invoice`).
- **Flash-Sale Concurrency:** Chuyển trừ/hoàn kho (`product-service`) sang câu lệnh `UPDATE` có điều kiện nguyên tử (`quantity >= qty`) và sắp xếp batch theo `(productId, variant)` để triệt tiêu deadlock đa dòng.
- **Kiểm chứng:** `PASS` build 5 module lõi (`42s`) và `payment-service` + `order-service` (`52s`).
