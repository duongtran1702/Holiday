# Lộ Trình Nâng Cấp Kiến Trúc & Tư Duy Backend (`Holiday`)

> **Nền tảng hiện tại:** Đã hoàn tất **Chặng 0** (xem [update.md](./update.md)) — 12 modules Microservices sạch xung đột classpath, `common-library` tinh gọn, Feign Clients dùng chung có Circuit Breaker, và `.\gradlew.bat clean compileJava testClasses` pass 100%.
> **Mục tiêu 4 chặng tiếp theo:** Chuyển từ mức *"dựng được microservices chạy đúng luồng"* sang tư duy **Backend Senior/Production-Ready**: chọn đúng DB cho đúng dữ liệu (**Polyglot Persistence + MongoDB**), đảm bảo nhất quán dữ liệu phân tán ở tải cao, tìm kiếm nhanh, quan sát được toàn hệ thống và kiểm thử/triển khai chuẩn Production.

---

## Tổng quan 4 Chặng

|   Chặng   | Chủ đề cốt lõi                                    | Trọng tâm công nghệ                                                         | Module tác động chính                                                                  | Thời lượng dự kiến |
| :---------: | :----------------------------------------------------- | :------------------------------------------------------------------------------ | :----------------------------------------------------------------------------------------- | :---------------------: |
| **1** | **Polyglot Persistence & MongoDB thực chiến**  | MongoDB, Spring Data MongoDB, TTL/ESR Index, Aggregation, Cursor Pagination     | `docker-compose`, `notification-service`, `chat-service`, (`product-service` CQRS) |       1–2 tuần       |
| **2** | **Distributed Consistency & High Concurrency**   | Outbox/Debezium CDC, Idempotent Consumer, DLT, Idempotency-Key, Redis Lock/Lua  | `order-service`, `product-service`, `payment-service`, `promotion-service`         |         2 tuần         |
| **3** | **Search Engine, Security & Full Observability** | Elasticsearch/OpenSearch, Prometheus + Grafana + Loki, Rate Limiter, RS256 JWKS | `api-gateway`, `product-service`, `identity-service`, `config-server`              |         2 tuần         |
| **4** | **Testing thật, Migration & Cloud-Native**      | Testcontainers, Flyway/Liquibase, Schema Registry, Kubernetes (Probes, HPA)     | Toàn bộ `microservices/` & hạ tầng                                                   |         2 tuần         |

---

## Chặng 1: Áp dụng MongoDB thực chiến (Polyglot Persistence)

### Mục tiêu tư duy

- Hiểu rõ **Polyglot Persistence**: giữ **MySQL** cho các domain cần ACID tài chính/quan hệ chặt (`order-service`, `payment-service`, `identity-service`, `promotion-service`), và chuyển các domain dữ liệu dạng Document, schema linh hoạt, ghi nối nhiều sang **MongoDB**.
- Thành thạo thiết kế Document (**Embed vs Reference**), đánh **Compound Index theo quy tắc ESR (Equality → Sort → Range)**, **TTL Index**, **Cursor-based Pagination** và **Aggregation Pipeline**.

### Công việc chi tiết

- **1.1. Hạ tầng MongoDB (`microservices/docker-compose.yml` & `config-server` / `.env.example`)**
  - [X] Thêm service `mongodb` (kèm volume `mongo-data` và `healthcheck`) vào `microservices/docker-compose.yml`.
  - [X] Cấu hình URI kết nối MongoDB riêng từng DB (`holiday_notification`, `holiday_chat`) qua biến môi trường.
- **1.2. Chuyển `notification-service` sang MongoDB**
  - [X] Đổi `spring-boot-starter-data-jpa` + `mysql-connector-j` sang `spring-boot-starter-data-mongodb`.
  - [X] Chuyển entity `Notification` sang `@Document(collection = "notifications")`; đổi cột `metadata` (hiện đang lưu JSON string dạng `TEXT`) thành `Map<String, Object>` để truy vấn/index trực tiếp các thuộc tính con.
  - [X] Tạo **TTL Index** trên `createdAt` (tự động xóa thông báo cũ sau 90 ngày).
  - [X] Tạo **Compound Index** theo ESR Rule: `{ targetUserId: 1, isRead: 1, createdAt: -1 }` và `{ targetRole: 1, isRead: 1, createdAt: -1 }`.
- **1.3. Chuyển `chat-service` sang MongoDB**
  - [X] Chuyển `Conversation` và `ChatMessage` sang MongoDB Document Model; nhúng (`embed`) thông tin tóm tắt tin nhắn cuối (`lastMessage`) vào `Conversation` để load danh sách hội thoại trong 1 query.
  - [X] Đánh **Compound Index** `{ conversationId: 1, createdAt: -1 }` trên `chat_messages`.
  - [X] Thay phân trang `OFFSET` bằng **Cursor-based Pagination** (`createdAt < cursor` / `_id < lastId`) để tốc độ cuộn lịch sử tin nhắn ổn định khi dữ liệu lớn.
  - [X] Viết ít nhất 1 truy vấn bằng **Aggregation Pipeline** (thống kê số tin chưa đọc theo từng `conversationId`).
- **1.4. Tách Read Model cho `product-service` theo CQRS**
  - [X] Thiết kế Document catalog hợp nhất (`products_catalog` trên MongoDB) thay cho 3 bảng `@ElementCollection` (`product_colors`, `product_sizes`, `product_stocks`) ở `Product`, đồng bộ từ MySQL sang MongoDB qua Kafka event (`AFTER_COMMIT`) để đọc danh sách/chi tiết sản phẩm trong 1 lookup.

### Tiêu chí nghiệm thu (Definition of Done)

- [ ] `notification-service` và `chat-service` chạy hoàn toàn bằng MongoDB qua `docker compose up`, không còn phụ thuộc MySQL.
- [ ] Kiểm tra các query chính bằng `.explain("executionStats")` xác nhận dùng `IXSCAN` (không bị `COLLSCAN`).
- [ ] Ghi nhận mốc thay đổi kiến trúc & benchmark vào `update.md`.

---

## Chặng 2: Distributed Consistency, Saga & High Concurrency

### Mục tiêu tư duy

- Khắc phục các lỗ hổng thực chiến trong hệ thống phân tán: **At-least-once delivery**, **Duplicate messages**, **Race condition khi trừ kho**, và **Double-submit khi thanh toán/đặt hàng**.
- Phân biệt rạch ròi giữa **Synchronous RPC** và **Asynchronous Event-Driven Saga**.

### Công việc chi tiết

- **2.1. Gia cố Transactional Outbox (`order-service`)**
  - [X] Sửa `OutboxEventPublisher`: chỉ chuyển `OutboxStatus.PUBLISHED` sau khi nhận ACK thành công từ `KafkaTemplate` (`.get()`), tránh mất event khi broker gián đoạn.
  - [X] Bổ sung cơ chế chống đọc trùng khi chạy nhiều instance `order-service`: dùng `SELECT ... FOR UPDATE SKIP LOCKED`.
  - [X] Đưa các lệnh phát sự kiện trong `OrderSagaOrchestrator` đi qua `OutboxService` thay vì gọi `kafkaTemplate.send(...)` trực tiếp trong `@Transactional`.
  - [ ] *(Nâng cao)* Thử nghiệm **CDC với Debezium** đọc MySQL binlog đẩy sang Kafka để thay thế polling `@Scheduled`.
- **2.2. Idempotent Consumer & Dead Letter Topic (Kafka)**
  - [X] Tạo cơ chế **Idempotent Consumer** (bảng `processed_events` với `INSERT IGNORE` nguyên tử dùng chung `BaseProcessedEvent`) cho `ProductSagaConsumer`, `PromotionSagaConsumer`, `OrderSagaOrchestrator`, `PaymentEventListener` (cộng check trùng ở `NotificationInternalApiImpl`).
  - [X] Cấu hình `@RetryableTopic` + **Dead Letter Topic (DLT)** cho các Kafka listener nhằm tách riêng message lỗi không thể retry mãi.
- **2.3. Chuẩn hóa luồng Checkout & Flash-Sale Concurrency**
  - [X] Rà lại ranh giới giữa gọi đồng bộ và Saga bất đồng bộ trong `OrderServiceImpl.createOrder` + sửa lệch tên topic `voucher-failed-topic` ở `OrderSagaOrchestrator`.
  - [X] Nâng cấp trừ tồn kho cạnh tranh cao sang **Atomic Conditional Update** (`UPDATE product_stocks ... WHERE quantity >= :qty`) kèm sắp xếp thứ tự `(productId, variant)` chống deadlock. *(Tùy chọn nâng cao: Redis Lua Script cho flash sale siêu lớn).*
  - [X] Bổ sung **`Idempotency-Key` header** cho API tạo đơn hàng (`order-service`). *(Lưu ý: kiểm tra thêm race-condition webhook tại `payment-service` khi 2 webhook đến đồng thời).*

### Tiêu chí nghiệm thu (Definition of Done)

- [ ] Dùng **k6** hoặc **JMeter** bắn concurrent checkout cùng 1 biến thể sản phẩm: số tồn kho không bao giờ âm, tổng đơn thành công + tồn kho còn lại khớp 100%.
- [ ] Bắn trùng event Kafka / bấm checkout 2 lần cùng `Idempotency-Key` không tạo trùng đơn hoặc trừ kho 2 lần.

---

## Chặng 3: Search Engine, API Security & Full Observability

### Mục tiêu tư duy

- Tách tải đọc/tìm kiếm phức tạp khỏi OLTP database (**CQRS + Search Engine**).
- Hoàn thiện đủ 3 trụ cột **Observability (Traces – Metrics – Logs)** để chẩn đoán tắc nghẽn hệ thống thay vì chỉ nhìn console log.
- Bảo vệ Gateway và nâng chuẩn xác thực liên service.

### Công việc chi tiết

- **3.1. Full-Text Search & Faceted Filter với Elasticsearch / OpenSearch**
  - [ ] Thêm `elasticsearch` (hoặc `opensearch`) vào `microservices/docker-compose.yml`.
  - [ ] Đồng bộ dữ liệu sản phẩm từ `product-service` qua Kafka sang index tìm kiếm (hỗ trợ tìm tiếng Việt không dấu, lọc theo khoảng giá, danh mục, size/màu, sắp xếp theo độ liên quan/đánh giá).
- **3.2. Hoàn thiện Observability (Traces + Metrics + Logs)**
  - [ ] Thêm **Prometheus** + **Grafana** vào `docker-compose.yml`, thu thập `/actuator/prometheus` từ toàn bộ các service.
  - [ ] Dựng dashboard theo dõi 4 chỉ số cốt lõi: HTTP latency (`p95`/`p99`), **Kafka Consumer Lag**, **HikariCP connection pool**, và trạng thái **Resilience4j Circuit Breaker**.
  - [ ] Chuẩn hóa log dạng JSON có gắn `traceId` / `spanId`, gom về **Loki** (hoặc ELK) để tra cứu đồng bộ với Zipkin (`9411`).
- **3.3. Gateway Rate Limiting & Asymmetric JWT (RS256 + JWKS)**
  - [ ] Bật `RequestRateLimiter` (Redis Token Bucket) tại `api-gateway` cho các endpoint nhạy cảm (`/api/v1/auth/**`, checkout, webhook).
  - [ ] Nâng cấp JWT từ symmetric HMAC (`secret-key` chia sẻ) sang **Asymmetric RS256 + JWKS endpoint** (`identity-service` giữ Private Key ký token, các service/Gateway verify bằng Public Key/JWKS).

### Tiêu chí nghiệm thu (Definition of Done)

- [ ] Tìm kiếm sản phẩm đa tiêu chí qua Elasticsearch đạt phản hồi ổn định, không còn quét `LIKE '%...%'` trên MySQL.
- [ ] Grafana hiển thị đầy đủ metrics của cả 8 service nghiệp vụ + Gateway, trace được từ Grafana → Loki → Zipkin theo cùng `traceId`.

---

## Chặng 4: Testing thật, DB Migration & Cloud-Native Deployment

### Mục tiêu tư duy

- Chuyển từ *"chạy tay trên máy cá nhân"* sang quy trình kỹ thuật bền vững: **schema DB có version**, **integration test chạy trên hạ tầng thật**, và **đóng gói cloud-native**.

### Công việc chi tiết

- **4.1. Database Migration chuẩn Version**
  - [ ] Thay `spring.jpa.hibernate.ddl-auto: update` bằng **Flyway** (hoặc **Liquibase**) cho các service dùng MySQL (`identity`, `order`, `payment`, `product`, `promotion`).
  - [ ] Quản lý migration cho MongoDB bằng **Mongock** (index & seed data có version).
- **4.2. Integration Testing với Testcontainers**
  - [ ] Xây dựng bộ integration test bằng **Testcontainers** (MySQL, MongoDB, Kafka, Redis thật trong Docker) cho các luồng sống còn:
    - Auth + RBAC + Refresh Token (`identity-service`)
    - Checkout + Outbox + Saga Stock/Voucher Compensation (`order-service` ↔ `product-service` ↔ `promotion-service`)
    - PayOS Webhook Idempotency (`payment-service`)
- **4.3. Contract / Schema Evolution**
  - [ ] Chuẩn hóa contract event Kafka bằng JSON Schema / Avro + **Schema Registry** (hoặc OpenAPI / Spring Cloud Contract) để giảm ràng buộc cứng khi deploy độc lập từng service.
- **4.4. Triển khai Cloud-Native (Kubernetes)**
  - [ ] Bổ sung Kubernetes manifests / Helm charts cơ bản (Deployment, Service, ConfigMap, Secret) chạy thử trên `k3s` / `Minikube` / `kind`.
  - [ ] Cấu hình `readinessProbe`, `livenessProbe` (`/actuator/health/readiness`, `/liveness`), `graceful shutdown` và **HPA (Horizontal Pod Autoscaler)**; đối chiếu sự khác biệt giữa Eureka/Config Server truyền thống với K8s native Discovery & Config.

### Tiêu chí nghiệm thu (Definition of Done)

- [ ] `.\gradlew.bat test` chạy được bộ integration test bằng Testcontainers qua toàn bộ luồng nghiệp vụ cốt lõi và pass 100%.
- [ ] Deploy thành công cụm `Holiday` lên Kubernetes local, test scale pod & rolling update không rớt request đang xử lý.

---

## Quy tắc cập nhật xuyên suốt 4 chặng

- Sau khi hoàn tất mỗi chặng (hoặc mỗi hạng mục kiến trúc lớn trong chặng), chạy verify build/test thực tế, kiểm tra `git diff --stat`, và ghi lại vào [update.md](./update.md) theo đúng 3 mục: **Thống kê code thay đổi**, **Thay đổi Kiến trúc**, và **Tác động Hiệu suất / Vận hành**.
