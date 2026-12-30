# Đặc tả Yêu cầu Phần mềm (SRS) — Holiday E-Commerce Platform

| Thuộc tính | Thông tin |
| :--- | :--- |
| **Tên dự án** | Holiday Fashion — Nền tảng Thương mại Điện tử & Phân phối Đa kênh |
| **Phiên bản tài liệu** | `2.0` (Chi tiết đầy đủ) |
| **Ngày cập nhật** | `2026-12-10` |
| **Chuẩn tham chiếu** | IEEE 830 / ISO/IEC/IEEE 29148 |
| **Phạm vi mã nguồn** | `client/` (React + TypeScript) & `microservices/` (12 Spring Boot modules) |
| **Trạng thái** | Đồng bộ trực tiếp từ mã nguồn hiện hành |

> [!NOTE]
> Mọi endpoint, tên bảng/collection, enum trạng thái, phân quyền và cơ chế bảo mật trong tài liệu này đều được đối chiếu từ mã nguồn thực tế. Các điểm nghiệp vụ chưa hoàn thiện hoặc lỗi cấu hình đang tồn tại được ghi rõ bằng nhãn **[Cần xác nhận]** hoặc **[Gap kỹ thuật]** ở Mục 9.

---

## Mục lục

1. [Giới thiệu](#1-giới-thiệu)
2. [Mô tả tổng quan hệ thống](#2-mô-tả-tổng-quan-hệ-thống)
3. [Yêu cầu chức năng & Use Cases chi tiết](#3-yêu-cầu-chức-năng--use-cases-chi-tiết)
4. [Đặc tả dữ liệu & Từ điển dữ liệu](#4-đặc-tả-dữ-liệu--từ-điển-dữ-liệu)
5. [Đặc tả giao diện ngoài & Hợp đồng API](#5-đặc-tả-giao-diện-ngoài--hợp-đồng-api)
6. [Ma trận phân quyền (RBAC & Permissions)](#6-ma-trận-phân-quyền-rbac--permissions)
7. [Yêu cầu phi chức năng (NFR)](#7-yêu-cầu-phi-chức-năng-nfr)
8. [Ma trận truy vết & Tiêu chí chấp nhận](#8-ma-trận-truy-vết--tiêu-chí-chấp-nhận)
9. [Các vấn đề tồn đọng & Điểm cần xác nhận](#9-các-vấn-đề-tồn-đọng--điểm-cần-xác-nhận)

---

## 1. Giới thiệu

### 1.1. Mục đích
Tài liệu Đặc tả Yêu cầu Phần mềm (Software Requirements Specification — SRS) xác định đầy đủ các yêu cầu chức năng, phi chức năng, mô hình dữ liệu, giao diện tích hợp và tiêu chí nghiệm thu cho nền tảng thương mại điện tử **Holiday Fashion**. Tài liệu phục vụ cho đội ngũ phát triển (Backend/Frontend), kiểm thử (QA), vận hành (DevOps) và chủ sản phẩm.

### 1.2. Phạm vi sản phẩm
Hệ thống **Holiday Fashion** là nền tảng thương mại điện tử thời trang hỗ trợ hai mô hình kinh doanh song song và một hệ thống quản trị tập trung:
- **Kênh bán lẻ (B2C):** Khách hàng đăng ký/đăng nhập (Email hoặc Google), duyệt sản phẩm, áp mã giảm giá, đặt hàng (COD hoặc chuyển khoản QR qua PayOS), theo dõi trạng thái đơn, nhận thông báo thời gian thực và chat hỗ trợ.
- **Kênh đại lý (B2B):** Đối tác đăng ký hồ sơ doanh nghiệp, chờ quản trị viên xét duyệt và cấp hạn mức công nợ (`creditLimit`), truy cập khu vực đại lý (`/b2b`).
- **Hệ thống quản trị (Back-office):** Admin và Nhân viên (với đăng nhập 2FA bắt buộc) quản lý danh mục sản phẩm, tồn kho theo biến thể, đơn hàng, trạng thái giao hàng, khuyến mãi, hồ sơ đại lý, tài khoản người dùng, phân quyền động theo vai trò/quyền, theo dõi dashboard thống kê và trả lời chat khách hàng.

**Ngoài phạm vi phiên bản hiện tại:**
- Quản lý đa kho / nhiều chi nhánh.
- Kết nối API đơn vị vận chuyển bên thứ ba (GHN, GHTK, ViettelPost).
- Hoàn tiền tự động qua cổng thanh toán khi hủy đơn đã thanh toán.
- Chức năng viết bài đánh giá (review/comment) từ người dùng (hiện chỉ lưu trường `rating` và `reviews` trên sản phẩm).

### 1.3. Thuật ngữ và Từ viết tắt
| Thuật ngữ | Giải thích |
| :--- | :--- |
| **Access Token** | JWT ký HMAC-SHA, thời hạn 5 phút (`300.000 ms`), lưu trong RAM phía client (Redux), dùng để xác thực các request API. |
| **Refresh Token** | Chuỗi UUID thời hạn 7 ngày lưu trên Redis, gắn vào Cookie `HttpOnly`, dùng để cấp lại Access Token mới mà không cần đăng nhập lại. |
| **Grace Period** | Khoảng ân hạn 15 giây cho Refresh Token vừa xoay vòng, tránh lỗi hủy nhầm phiên khi nhiều tab gửi `/refresh` đồng thời. |
| **2FA** | Xác thực 2 bước qua mã OTP 6 chữ số gửi email kèm `challengeId`, bắt buộc đối với tài khoản quản trị. |
| **CQRS** | Command Query Responsibility Segregation — tách luồng ghi (MySQL) và luồng đọc danh mục sản phẩm (MongoDB `products_catalog`). |
| **Saga & Outbox** | Cơ chế giao dịch phân tán dùng bảng `outbox_events` (`FOR UPDATE SKIP LOCKED`) phát sự kiện qua Kafka và thực hiện bù trừ khi bước sau lỗi. |
| **Idempotency** | Đảm bảo gửi lặp cùng một request (qua `Idempotency-Key` hoặc webhook trùng từ PayOS) chỉ thực thi nghiệp vụ đúng một lần. |
| **DLT** | Dead Letter Topic — hàng đợi chứa các bản tin Kafka xử lý thất bại sau 3 lần thử lại. |

### 1.4. Tài liệu tham chiếu
- [PROJECT_STRUCTURE.md](file:///D:/Holiday/docs/PROJECT_STRUCTURE.md) — Kiến trúc và hướng dẫn vận hành 12 microservices.
- [identity-service/README.md](file:///D:/Holiday/microservices/identity-service/README.md) — Đặc tả chi tiết phân hệ xác thực và bảo mật.
- [1_nghiep_vu_google_login.md](file:///D:/Holiday/docs/1_nghiep_vu_google_login.md) — Nghiệp vụ Google OAuth2.
- [2_nghiep_vu_thanh_toan_payos.md](file:///D:/Holiday/docs/2_nghiep_vu_thanh_toan_payos.md) — Nghiệp vụ thanh toán PayOS.
- [3_nghiệp_vụ_chat_realtime.md](file:///D:/Holiday/docs/3_nghiệp_vụ_chat_realtime.md) — Nghiệp vụ WebSocket STOMP Chat.
- [update.md](file:///D:/Holiday/update.md) — Nhật ký thay đổi kiến trúc và hiệu năng.

---

## 2. Mô tả tổng quan hệ thống

### 2.1. Bối cảnh kiến trúc hệ thống
Hệ thống áp dụng kiến trúc **Microservices hướng sự kiện (Event-Driven)** kết hợp **Database-per-Service** và **Polyglot Persistence** (MySQL 8.0, MongoDB 7, Redis 7).

```mermaid
flowchart TB
    Client["Frontend React + Vite + TypeScript (:5173)"]
    Gateway["API Gateway WebFlux (:8080)"]
    Eureka["Eureka Server (:8761)"]
    Config["Config Server (:8888)"]

    subgraph Services["Microservices Nghiệp vụ"]
        ID["identity-service (:8081)"]
        PR["product-service (:8082)"]
        OR["order-service (:8083)"]
        PA["payment-service (:8084)"]
        PM["promotion-service (:8085)"]
        NO["notification-service (:8086)"]
        CH["chat-service (:8087)"]
        ME["media-service (:8088)"]
    end

    subgraph Infra["Hạ tầng Dữ liệu & Messaging"]
        MySQL["MySQL 8.0 (5 DB độc lập)"]
        Mongo["MongoDB 7 (Catalog, Noti, Chat)"]
        Redis["Redis 7 (Auth, OTP, Cache, Presence)"]
        Kafka["Apache Kafka KRaft (:9092)"]
        Zipkin["Zipkin (:9411)"]
    end

    subgraph External["Dịch vụ Ngoài"]
        Google["Google OAuth2"]
        Resend["Resend SMTP (:587)"]
        PayOS["Cổng thanh toán PayOS"]
        Cloudinary["Cloudinary CDN"]
    end

    Client -->|REST / SSE / STOMP WS| Gateway
    Gateway --> ID & PR & OR & PA & PM & NO & CH & ME
    Services -.-> Eureka
    Services -.-> Config
    Services -.-> Zipkin
    ID --- MySQL & Redis
    PR --- MySQL & Mongo & Redis & Kafka
    OR --- MySQL & Kafka
    PA --- MySQL & Kafka
    PM --- MySQL & Kafka
    NO --- Mongo & Kafka
    CH --- Mongo & Redis
    ID --> Google & Resend
    OR --> Resend
    PA <--> PayOS
    ME --> Cloudinary
```

**Danh sách 12 Gradle subprojects:**

| STT | Module | Cổng | Vai trò | Lưu trữ dữ liệu |
| :-: | :--- | :-: | :--- | :--- |
| 1 | `common-library` | — | DTO hợp đồng, Kafka events, BaseEntity, `DownstreamJwtSecurityAutoConfiguration` | — |
| 2 | `eureka-server` | `8761` | Service Registry & Discovery | In-memory |
| 3 | `config-server` | `8888` | Quản lý cấu hình tập trung (`dev` / `prod`) | Native classpath |
| 4 | `api-gateway` | `8080` | Định tuyến tĩnh, CORS, xử lý lỗi Gateway, chuyển tiếp WebSocket | — |
| 5 | `identity-service` | `8081` | Xác thực, JWT, 2FA, OAuth2, User, Role, Permission, Agent | `holiday_identity` (MySQL) + Redis |
| 6 | `product-service` | `8082` | Sản phẩm, biến thể, tồn kho (Write MySQL / Read MongoDB) | `holiday_product` (MySQL) + MongoDB + Redis |
| 7 | `order-service` | `8083` | Đặt hàng, Saga, Outbox, Email xác nhận đơn, Dashboard | `holiday_order` (MySQL) |
| 8 | `payment-service` | `8084` | Tạo link PayOS, Webhook xác nhận, Hóa đơn | `holiday_payment` (MySQL) |
| 9 | `promotion-service` | `8085` | Chương trình khuyến mãi, ví voucher người dùng | `holiday_promotion` (MySQL) |
| 10 | `notification-service` | `8086` | Lưu trữ thông báo và đẩy SSE thời gian thực | MongoDB (`notifications`) |
| 11 | `chat-service` | `8087` | Hội thoại, tin nhắn STOMP WebSocket, Presence, Bot | MongoDB (`conversations`, `chat_messages`) + Redis |
| 12 | `media-service` | `8088` | Tải tệp/hình ảnh lên Cloudinary | Cloudinary |

### 2.2. Sơ đồ Use Case tổng quát

```mermaid
flowchart LR
    Guest["Khách vãng lai"]
    Cust["Khách hàng (CUSTOMER / AGENT)"]
    Staff["Nhân viên / Quản trị (STAFF / ADMIN)"]

    subgraph Public["Công khai"]
        UC_Browse["Xem & lọc sản phẩm"]
        UC_Auth["Đăng ký, Xác minh Email, Đăng nhập, Quên MK"]
    end

    subgraph CustomerZone["Khách hàng & Đại lý"]
        UC_Order["Đặt hàng COD / PayOS & Áp Voucher"]
        UC_History["Xem & Hủy đơn chờ xử lý"]
        UC_Wallet["Quản lý ví Voucher & Hồ sơ"]
        UC_Chat["Chat hỗ trợ trực tuyến"]
        UC_Noti["Nhận thông báo Realtime"]
    end

    subgraph AdminZone["Quản trị & Vận hành"]
        UC_2FA["Đăng nhập Portal Quản trị (2FA)"]
        UC_Prod["Quản lý Sản phẩm & Tồn kho"]
        UC_OrderAdm["Quản lý & Cập nhật Đơn hàng"]
        UC_Promo["Tạo & Quản lý Khuyến mãi"]
        UC_Agent["Duyệt Đại lý & Cấp hạn mức"]
        UC_RBAC["Quản lý Nhân viên, Role & Permission"]
        UC_Dash["Xem Dashboard & Báo cáo"]
    end

    Guest --> UC_Browse & UC_Auth
    Cust --> UC_Browse & UC_Order & UC_History & UC_Wallet & UC_Chat & UC_Noti
    Staff --> UC_2FA & UC_Prod & UC_OrderAdm & UC_Promo & UC_Agent & UC_RBAC & UC_Dash & UC_Chat
```

### 2.3. Phân loại người dùng (User Characteristics)
| Tác nhân | Vai trò kỹ thuật | Mô tả & Đặc điểm |
| :--- | :--- | :--- |
| **Khách vãng lai** | Chưa xác thực | Chỉ xem danh mục sản phẩm công khai và thực hiện đăng ký/đăng nhập/quên mật khẩu. |
| **Khách hàng bán lẻ** | `CUSTOMER` | Mua sắm cá nhân, thanh toán COD/PayOS, dùng voucher cá nhân, chat với nhân viên, theo dõi đơn và thông báo. |
| **Đối tác / Đại lý** | `AGENT` | Đăng ký kèm hồ sơ doanh nghiệp, chỉ kích hoạt sau khi Admin duyệt (`APPROVED`). Có thông tin hạn mức tín dụng (`creditLimit`, `usedCredit`). |
| **Nhân viên vận hành** | `STAFF` | Đăng nhập qua Portal Quản trị (bắt buộc 2FA). Chỉ thao tác trên các chức năng được cấp quyền cụ thể (Permissions). |
| **Quản trị viên** | `ADMIN` | Đăng nhập qua Portal Quản trị (bắt buộc 2FA). Sở hữu toàn bộ 28 quyền hệ thống, quản trị nhân viên, đại lý, vai trò và toàn bộ nghiệp vụ. |
| **Tác nhân ngoài** | `PayOS`, `Google`, `Resend`, `Cloudinary` | Cung cấp thanh toán QR & Webhook, định danh OAuth2, gửi email OTP/đơn hàng và lưu trữ media. |

### 2.4. Môi trường vận hành & Ràng buộc
- **Nền tảng Backend:** Java 21 LTS (bật Virtual Threads), Spring Boot `4.2.0`, Spring Cloud `2026.0.0`, Jackson 3, Gradle Multi-project.
- **Nền tảng Frontend:** React 18, TypeScript, Vite, Redux Toolkit (lưu `accessToken` trong memory), Axios (`withCredentials: true`), STOMP WebSocket client.
- **Môi trường lưu trữ & Message Broker:** MySQL 8.0, MongoDB 7, Redis 7-alpine, Apache Kafka 7.5 (KRaft).
- **Quy chuẩn vận hành:** Triển khai qua `docker-compose.yml`, hỗ trợ 2 profile `dev` và `prod` (`application-dev.yml`, `application-prod.yml`). Múi giờ chuẩn `Asia/Ho_Chi_Minh`, đơn vị tiền tệ mặc định là VND, ngôn ngữ giao diện là Tiếng Việt.

---

## 3. Yêu cầu chức năng & Use Cases chi tiết

### 3.1. Phân hệ Xác thực & Quản lý Phiên (`AUTH` — `identity-service`)

#### Danh sách yêu cầu chức năng
| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :-: |
| `FR-AUTH-01` | Đăng ký B2C: yêu cầu họ tên (≤ 100 ký tự), email hợp lệ, SĐT VN (`^(0\|\+84)[0-9]{9}$`), mật khẩu ≥ 8 ký tự. Kiểm tra trùng email/SĐT trong MySQL **trước** khi tính rate limit và gửi mail. | Cao |
| `FR-AUTH-02` | Thông tin đăng ký chưa xác minh chỉ lưu tạm trên Redis (`PENDING_REG:<email>`, TTL 10 phút); **không tạo bản ghi `users` trong MySQL** cho đến khi xác minh OTP thành công. | Cao |
| `FR-AUTH-03` | Xác minh email qua OTP 6 số (`SecureRandom`); cooldown gửi lại 60 giây; tối đa 5 mã/giờ/email; sai 5 lần/mã hủy OTP yêu cầu mã mới; sai 15 lần/giờ khóa thử OTP trong 1 giờ. | Cao |
| `FR-AUTH-04` | Đăng nhập thống nhất: 1 email tương ứng 1 tài khoản duy nhất. Bỏ chặn giữa tài khoản Google và Email/Password. | Cao |
| `FR-AUTH-05` | Chống dò mật khẩu: khóa theo `email + IP` sau **3 lần sai** (TTL 15 phút), Frontend bật Modal dẫn sang Quên mật khẩu; khóa tổng theo `email` sau **20 lần sai/giờ** trên mọi IP. | Cao |
| `FR-AUTH-06` | Đăng nhập Google: kiểm tra `aud`/`azp` qua `oauth2.googleapis.com/tokeninfo` khớp `google.client-id`, lấy `userinfo` và xác nhận `email_verified = true`. Chặn tài khoản bị khóa hoặc role quản trị. | Cao |
| `FR-AUTH-07` | Phân tách Portal: không cho role quản trị đăng nhập tại portal `customer`, và không cho `CUSTOMER`/`AGENT` đăng nhập tại portal `admin`. | Cao |
| `FR-AUTH-08` | 2FA cho Quản trị (`ADMIN`, `STAFF`, `MANAGER`...): sau mật khẩu đúng cấp `challengeId` (TTL 3 phút) + OTP 6 số gửi mail; bước `/verify-2fa` bắt buộc gửi kèm đúng `email + otpCode + challengeId`. Sai 5 lần hủy OTP và challenge. | Cao |
| `FR-AUTH-09` | Quên mật khẩu & Đặt lại mật khẩu: hỗ trợ mọi tài khoản (kể cả tài khoản tạo qua Google); OTP lưu Redis 10 phút; bắt buộc nhập đúng `email + OTP + mật khẩu mới (≥ 8 ký tự)`. Thành công thì xóa khóa login và thu hồi toàn bộ phiên. | Cao |
| `FR-AUTH-10` | Đổi mật khẩu (khi đã đăng nhập): xác thực mật khẩu cũ, mật khẩu mới khác cũ, khớp xác nhận; cập nhật `passwordChangedAt` và thu hồi toàn bộ Refresh Token trên mọi thiết bị. | Cao |
| `FR-AUTH-11` | Phiên đăng nhập đa thiết bị kiểu Facebook: đăng nhập thiết bị mới không thu hồi token của thiết bị cũ (`skipRevokeAll = true`). `accessToken` sống 5 phút giữ trong RAM; `refreshToken` (7 ngày) nằm trong cookie `HttpOnly` (ẩn khỏi JSON body). | Cao |
| `FR-AUTH-12` | Làm mới token xoay vòng kèm **Grace Period 15 giây**: nhiều tab/F5 đồng thời dùng cùng token cũ trong 15 giây đầu sẽ nhận lại cặp token mới đã cấp thay vì bị báo Reuse Attack; sau 15 giây nếu dùng lại token đã revoke thì hủy toàn bộ phiên của user. | Cao |
| `FR-AUTH-13` | Đăng xuất: đưa `accessToken` vào Redis blacklist (`blacklist:token:<token>`), xóa hoàn toàn `refresh_token:<token>` khỏi Redis, gỡ khỏi `user_refresh_tokens:<email>` và xóa cookie. | Cao |
| `FR-AUTH-14` | Chống spam email: giới hạn **10 yêu cầu/giờ/IP** cho `/register`, `/resend-verification`, `/forgot-password`. | TB |
| `FR-AUTH-15` | Gửi email `@Async` kèm retry exponential backoff (3 lần: 1s → 2s → 4s); nhận diện lỗi Resend 429/quota và tự động hoàn tác OTP, cooldown và bộ đếm giờ nếu gửi thất bại. | TB |

#### Use Cases trọng tâm phân hệ Auth

**UC-01: Đăng ký tài khoản B2C và Xác minh Email**
- **Tác nhân:** Khách vãng lai.
- **Tiền điều kiện:** Email và SĐT chưa tồn tại trong bảng `users`.
- **Luồng chính:**
  1. Người dùng nhập Họ tên, SĐT, Email, Mật khẩu, Xác nhận mật khẩu tại `/register` và gửi `POST /api/v1/auth/register`.
  2. Hệ thống kiểm tra định dạng hợp lệ và kiểm tra trùng Email/SĐT trong MySQL.
  3. Hệ thống kiểm tra giới hạn IP (≤ 10/giờ) và giới hạn gửi mã theo email (≤ 5/giờ).
  4. Hệ thống băm mật khẩu (BCrypt), lưu thông tin tạm vào Redis `PENDING_REG:<email>` (TTL 10 phút), sinh OTP 6 số (`VERIFY_EMAIL:<email>`), gửi email xác minh `@Async` và trả về HTTP 201 (chưa có token).
  5. Giao diện chuyển sang bước nhập OTP 6 số. Người dùng nhập OTP gửi `POST /api/v1/auth/verify-email`.
  6. Hệ thống đối chiếu OTP trên Redis, tạo bản ghi `User` trong MySQL (`CUSTOMER`, `isEnabled = true`, `status = "active"`), xóa `PENDING_REG:<email>` và cấp Access Token + cookie `refreshToken`.
- **Luồng thay thế & Ngoại lệ:**
  - *Email/SĐT đã tồn tại:* Trả HTTP 409 (`DuplicateResourceException`), không tiêu tốn lượt rate limit hay gửi mail.
  - *Bấm gửi lại mã (`POST /api/v1/auth/resend-verification`):* Chỉ cho phép sau 60 giây; gia hạn `PENDING_REG:<email>` thêm 10 phút và gửi OTP mới.
  - *Nhập sai OTP 5 lần:* Xóa `VERIFY_EMAIL:<email>`, khóa ô nhập OTP trên UI, trả `OTP_MAX_ATTEMPTS`, buộc người dùng bấm "Gửi lại mã".
  - *Hết 10 phút không xác minh:* Redis tự hủy `PENDING_REG:<email>`, bảng `users` không có bản ghi rác.

**UC-02: Đăng nhập thống nhất & Khóa tạm thời sau 3 lần sai**
- **Tác nhân:** Khách hàng (`CUSTOMER`), Đại lý (`AGENT`).
- **Luồng chính:**
  1. Người dùng chọn đăng nhập bằng **Email/Mật khẩu** (`POST /api/v1/auth/login`) hoặc **Google** (`POST /api/v1/auth/google`).
  2. *Nhánh Email/Mật khẩu:* Hệ thống xác định IP client (chỉ tin `X-Forwarded-For` nếu `trust-proxy-headers=true`), kiểm tra khóa tổng theo email (< 20 lần/giờ) và khóa theo `email + IP` (< 3 lần/15 phút). Xác thực qua `AuthenticationManager`, xóa bộ đếm sai, kiểm tra portal hợp lệ và cấp token (`skipRevokeAll = true`).
  3. *Nhánh Google:* Hệ thống gọi `tokeninfo` xác minh `aud`/`azp` khớp `google.client-id`, gọi `userinfo` kiểm tra `email_verified = true`. Nếu email chưa có trong MySQL thì tự tạo `CUSTOMER` (`authProvider = "GOOGLE"`); nếu đã có thì đăng nhập vào chính tài khoản đó (trừ tài khoản bị khóa hoặc role quản trị).
- **Ngoại lệ:**
  - *Sai mật khẩu 3 lần trên cùng IP:* Ghi nhận ở Redis `LOGIN_ATTEMPTS:<email>:<ip>`, trả `ACCOUNT_LOCKED_3_ATTEMPTS`. Giao diện khóa ô mật khẩu và **bật Modal Quên mật khẩu** dẫn thẳng sang `/forgot-password` (điền sẵn email).
  - *Sai tổng 20 lần/giờ trên nhiều IP:* Khóa đăng nhập password toàn cục cho email đó trong 1 giờ.

**UC-03: Đăng nhập Quản trị viên (2FA với `challengeId`)**
- **Tác nhân:** `ADMIN`, `STAFF`.
- **Luồng chính:**
  1. Quản trị viên nhập email và mật khẩu tại `/admin-login` (`portal = "admin"`).
  2. Hệ thống xác thực mật khẩu, xác nhận user có role quản trị, sinh `challengeId` (UUID) và OTP 6 số lưu Redis (TTL 3 phút), gửi OTP qua email `@Async` và trả về `{ require2fa: true, challengeId }`.
  3. Giao diện chuyển sang màn hình nhập OTP 6 số. Người dùng nhập OTP gửi `POST /api/v1/auth/verify-2fa` kèm `email`, `otpCode`, `challengeId`.
  4. Hệ thống kiểm tra `OTP_CHALLENGE:<challengeId>` khớp với email và khớp OTP, xóa các key thử thách và cấp Access Token + cookie `refreshToken`.
- **Ngoại lệ:** Sai OTP 5 lần hoặc hết hạn 3 phút -> xóa OTP và `challengeId`, yêu cầu đăng nhập lại từ bước mật khẩu.

**UC-04: Quên & Đặt lại mật khẩu**
- **Tác nhân:** Mọi người dùng đã có tài khoản (bao gồm tài khoản tạo từ Google).
- **Luồng chính:**
  1. Người dùng nhập email tại `/forgot-password` (`POST /api/v1/auth/forgot-password`).
  2. Hệ thống kiểm tra user tồn tại, áp dụng giới hạn 10 req/giờ/IP và 5 mã/giờ/email, gửi OTP 6 số lưu Redis `RESET_OTP:<email>` (TTL 10 phút).
  3. Tại `/reset-password`, người dùng nhập OTP 6 số và mật khẩu mới (≥ 8 ký tự), gửi `POST /api/v1/auth/reset-password` kèm `email`.
  4. Hệ thống xác thực OTP (tối đa 5 lần/mã, 15 lần/giờ), cập nhật mật khẩu mới + `passwordChangedAt`, xóa toàn bộ khóa đăng nhập (`LOGIN_ATTEMPTS:<email>:*` & `LOGIN_GLOBAL_ATTEMPTS:<email>`) và thu hồi toàn bộ Refresh Token của user.

---

### 3.2. Phân hệ Hồ sơ cá nhân & Lưu trữ Media (`PROF`, `MEDIA` — `identity-service`, `media-service`)

| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :-: |
| `FR-PROF-01` | Người dùng đã đăng nhập cập nhật họ tên, số điện thoại, địa chỉ qua `PUT /api/v1/users/me`. | Cao |
| `FR-PROF-02` | Người dùng tải lên ảnh đại diện qua `POST /api/v1/users/me/avatar`; `identity-service` gọi `media-service` tải lên Cloudinary và lưu `avatarUrl`. | TB |
| `FR-MEDIA-01` | `media-service` cung cấp `POST /api/v1/media/upload` nhận `MultipartFile`, lưu lên Cloudinary và trả về `mediaUrl` (dùng cho sản phẩm, avatar, chat đính kèm). | Cao |

---

### 3.3. Phân hệ Đại lý B2B (`AGENT` — `identity-service`)

| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :-: |
| `FR-AGENT-01` | Đối tác đăng ký tài khoản B2B qua `POST /api/v1/auth/register/agent` gồm: người đại diện, SĐT, email, mật khẩu, tên doanh nghiệp, mã số thuế (tùy chọn), địa chỉ kinh doanh. Hệ thống tạo `User` (`isEnabled = false`, `status = "pending"`) và `AgentProfile` (`AgentStatus.PENDING`). Không cấp token. | Cao |
| `FR-AGENT-02` | Quản trị viên/nhân viên có quyền `VIEW_AGENTS` xem danh sách hồ sơ đại lý phân trang qua `GET /api/v1/admin/agents`. | Cao |
| `FR-AGENT-03` | Người có quyền `UPDATE_AGENTS` phê duyệt (`PATCH /{id}/approve` → `APPROVED`, kích hoạt `User.isEnabled = true`) hoặc từ chối (`PATCH /{id}/reject` → `REJECTED`) hồ sơ đại lý. | Cao |
| `FR-AGENT-04` | Người có quyền `UPDATE_AGENTS` thiết lập hạn mức công nợ (`creditLimit`) qua `PATCH /{id}/credit`. | TB |
| `FR-AGENT-05` | **[Cần xác nhận]** Hiện tại `OrderServiceImpl` chưa tích hợp áp giá sỉ theo cấp đại lý hoặc trừ `usedCredit` khi đặt hàng. | TB |

**Vòng đời trạng thái Đại lý (`AgentStatus`):** `PENDING` → `APPROVED` | `REJECTED`; `APPROVED` → `SUSPENDED` (khi khóa tài khoản).

---

### 3.4. Phân hệ Sản phẩm & Tồn kho (`PROD` — `product-service`)

| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :-: |
| `FR-PROD-01` | Khách hàng (không cần đăng nhập) xem danh sách sản phẩm phân trang (`GET /api/v1/products`), hỗ trợ tìm kiếm (`search`), lọc theo danh mục (`category`), sắp xếp (`sort`), và lấy danh sách màu sắc (`GET /api/v1/products/colors`). | Cao |
| `FR-PROD-02` | Dữ liệu đọc danh mục sản phẩm phục vụ khách hàng sử dụng **CQRS Read Model** (`ProductCatalogDocument` trên MongoDB `products_catalog`) kèm Text Index (`name`, `category`, `material`) và Compound Index + Redis Cache. | Cao |
| `FR-PROD-03` | Mỗi sản phẩm chứa: `id`, `name`, `category`, `price` (BigDecimal), `material`, `rating`, `reviews`, `image`, `badge`, `status` (`DRAFT`, `ACTIVE`, `OUT_OF_STOCK`), tập `colors`, `sizes`, và bản đồ tồn kho theo biến thể `stock` (`"<size>-<color>" -> số lượng`). | Cao |
| `FR-PROD-04` | Quản trị/nhân viên có quyền `VIEW_PRODUCTS`, `CREATE_PRODUCTS`, `UPDATE_PRODUCTS`, `DELETE_PRODUCTS` xem toàn bộ (`GET /all`), thêm, sửa, xóa sản phẩm. Khi ghi MySQL xong (`AFTER_COMMIT`), phát sự kiện Kafka (`product-catalog-sync-topic`) để đồng bộ sang MongoDB Read Model. | Cao |
| `FR-PROD-05` | Chỉ sản phẩm ở trạng thái `ACTIVE` mới được phép đặt mua. | Cao |
| `FR-PROD-06` | Trừ tồn kho hàng loạt (`/api/v1/internal/products/reduce-stock-batch`) thực hiện cập nhật nguyên tử có điều kiện (`quantity >= qty`) và sắp xếp theo `(productId, variant)` để chống race condition (bán âm kho) và deadlock khi mua đồng thời (Flash-sale). | Cao |
| `FR-PROD-07` | Hoàn tồn kho (`/api/v1/internal/products/increase-stock`) khi đơn bị hủy hoặc Saga bù trừ. | Cao |

---

### 3.5. Phân hệ Đơn hàng & Checkout (`ORD` — `order-service`)

| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :-: |
| `FR-ORD-01` | Người dùng đã đăng nhập tạo đơn (`POST /api/v1/orders`) gồm: `shippingAddress` (10–500 ký tự), `phoneNumber` (regex VN), `paymentMethod` (`COD` hoặc `PAYOS`), `items` (1–100 dòng: `productId`, `quantity > 0`, `selectedColor`, `selectedSize`), và `voucherCode` (tùy chọn). | Cao |
| `FR-ORD-02` | Hỗ trợ header `Idempotency-Key`: nếu gửi lặp cùng khóa cho cùng user, hệ thống trả về đơn hàng đã tạo trước đó (bao gồm `paymentUrl` nếu là đơn `PAYOS`), không tạo đơn trùng và không trừ kho lần 2. | Cao |
| `FR-ORD-03` | Hệ thống tự lấy giá sản phẩm từ `product-service` (không tin giá từ client), tính tổng tiền, kiểm tra và áp dụng voucher (`discountAmount` hoặc `discountPercentage`, đảm bảo tổng tiền ≥ 0). | Cao |
| `FR-ORD-04` | Nếu áp voucher thất bại sau khi đã trừ kho, hệ thống lập tức hoàn lại toàn bộ tồn kho đã giữ (`rollbackCheckoutReservations`). | Cao |
| `FR-ORD-05` | Lưu đơn hàng, chi tiết đơn (`OrderItem`) và bản ghi sự kiện `ORDER_CREATED` vào bảng `outbox_events` trong cùng một transaction DB (không gọi HTTP ngoài khi giữ connection DB). | Cao |
| `FR-ORD-06` | `OutboxEventPublisher` quét bảng `outbox_events` (`FOR UPDATE SKIP LOCKED`), phát sự kiện lên Kafka (`order-created-topic`, `order-cancelled-topic`, `order-status-updated-topic`) và chỉ đánh dấu `PUBLISHED` khi Kafka Broker ACK. | Cao |
| `FR-ORD-07` | Nếu đơn `PAYOS`: gọi `payment-service` tạo link thanh toán QR và lưu `paymentUrl`; nếu `COD`: gửi email xác nhận đơn hàng (có job `OrderEmailRetryJob` tự động thử lại nếu gửi lỗi). | Cao |
| `FR-ORD-08` | Khách hàng xem đơn của mình (`GET /api/v1/orders/my-orders`) và hủy đơn của mình (`POST /api/v1/orders/{id}/cancel`) khi đơn còn ở trạng thái `PENDING` hoặc `PENDING_PAYMENT`. Hủy thành công sẽ hoàn kho, ghi Outbox `ORDER_CANCELLED` và thông báo cho Admin. | Cao |
| `FR-ORD-09` | Nhân viên/Admin có quyền `VIEW_ORDERS` xem tất cả đơn (`GET /api/v1/orders/all`); quyền `UPDATE_ORDERS` cập nhật trạng thái đơn và trạng thái giao hàng (`PATCH /api/v1/orders/{id}`). | Cao |
| `FR-ORD-10` | Quy tắc chuyển trạng thái: không thay đổi đơn đã `CANCELLED` hoặc `COMPLETED`; không cho phép lùi trạng thái (trừ chuyển sang `CANCELLED`). Khi Admin chuyển đơn sang `CANCELLED`, hệ thống hoàn lại tồn kho. | Cao |
| `FR-ORD-11` | `OrderSagaOrchestrator` lắng nghe `stock-reservation-failed-topic` và `voucher-failed-topic` (idempotent qua `processed_events`, retry 3 lần + DLT); nếu xảy ra lỗi phân tán sẽ tự động bù trừ đơn về `CANCELLED` và phát `ORDER_CANCELLED`. | Cao |
| `FR-ORD-12` | Admin gửi lại email cho một đơn lỗi (`POST /api/v1/orders/{id}/resend-email`) hoặc gửi lại hàng loạt các đơn gửi lỗi (`POST /api/v1/orders/resend-all-failed-emails`). | TB |

#### Sequence Diagram — UC-08: Đặt hàng, Saga & Transactional Outbox

```mermaid
sequenceDiagram
    actor User as Khách hàng
    participant Order as order-service
    participant Product as product-service
    participant Promo as promotion-service
    participant Pay as payment-service
    participant DB as holiday_order (MySQL)
    participant Kafka as Kafka Broker

    User->>Order: POST /api/v1/orders (Idempotency-Key)
    Order->>Order: Kiểm tra trùng Idempotency-Key
    Order->>Product: Lấy thông tin sản phẩm & giá (batch)
    Order->>Product: Trừ tồn kho nguyên tử (reduce-stock-batch)
    alt Có Voucher
        Order->>Promo: Validate & Use Voucher
        alt Voucher lỗi
            Order->>Product: Hoàn lại tồn kho (increaseStock)
            Order-->>User: Báo lỗi mã giảm giá
        end
    end
    Order->>DB: Transaction: Lưu Order + OrderItems + OutboxEvent (ORDER_CREATED)
    alt Thanh toán PAYOS
        Order->>Pay: Tạo link thanh toán (create-link)
        Pay-->>Order: checkoutUrl
        Order->>DB: Lưu paymentUrl (status = PENDING_PAYMENT)
    else Thanh toán COD
        Order->>Order: Gửi email xác nhận đơn (status = PENDING)
    end
    Order-->>User: Trả về OrderResponse (+ paymentUrl)
    loop Outbox Publisher
        Order->>DB: Đọc Outbox (FOR UPDATE SKIP LOCKED)
        Order->>Kafka: Publish order-created-topic (chờ ACK)
        Order->>DB: Đánh dấu PUBLISHED
    end
```

#### State Diagram — Vòng đời Trạng thái Đơn hàng & Giao hàng

```mermaid
stateDiagram-v2
    [*] --> PENDING : Đặt hàng COD
    [*] --> PENDING_PAYMENT : Đặt hàng PAYOS
    PENDING_PAYMENT --> PAID : Webhook PayOS thành công (00)
    PENDING --> COMPLETED : Giao thành công
    PAID --> COMPLETED : Giao thành công
    PENDING --> CANCELLED : Khách/Admin hủy hoặc Saga lỗi
    PENDING_PAYMENT --> CANCELLED : Khách/Admin hủy hoặc Saga lỗi
    PAID --> CANCELLED : Admin hủy (hoàn kho)
    COMPLETED --> [*]
    CANCELLED --> [*]
```
Trạng thái giao hàng độc lập (`ShippingStatus`): `NOT_SHIPPED` → `SHIPPING` → `DELIVERED`.

---

### 3.6. Phân hệ Thanh toán PayOS (`PAY` — `payment-service`)

| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :-: |
| `FR-PAY-01` | Cung cấp API nội bộ `POST /api/v1/internal/payments/create-link` gọi PayOS SDK tạo link thanh toán với `orderCode`, `amount`, `returnUrl` (`/payment/success`), `cancelUrl` (`/payment/cancel`). | Cao |
| `FR-PAY-02` | Tiếp nhận webhook công khai `POST /api/v1/payment/webhook` từ PayOS; xác minh chữ ký bằng `payOS.webhooks().verify(webhookBody)` sử dụng `PAYOS_CHECKSUM_KEY`. Từ chối nếu chữ ký sai. | Cao |
| `FR-PAY-03` | Chỉ xử lý gạch nợ khi mã giao dịch từ webhook là `"00"`. Kiểm tra tồn tại `orderCode` qua `OrderInternalApi`. | Cao |
| `FR-PAY-04` | Xử lý webhook **Idempotent** 2 lớp: kiểm tra `existsByOrderId` trước và bắt ràng buộc `unique(order_id)` (`DataIntegrityViolationException`) khi có nhiều webhook đến đồng thời. | Cao |
| `FR-PAY-05` | Lưu bản ghi `Invoice` và phát sự kiện `PaymentSuccessEvent` lên Kafka (`payment-success-topic`, chờ ACK tối đa 5 giây) trong cùng `TransactionTemplate`. Nếu Kafka lỗi, rollback `Invoice` để PayOS tự động gửi lại webhook. | Cao |
| `FR-PAY-06` | `PaymentEventListener` bên `order-service` lắng nghe `payment-success-topic` để chuyển đơn sang `PAID` và gửi email xác nhận kèm thông tin hóa đơn. | Cao |

#### Sequence Diagram — UC-09: Xử lý Webhook PayOS & Tự động gạch nợ

```mermaid
sequenceDiagram
    actor User as Khách hàng
    participant PayOS as Cổng PayOS
    participant Pay as payment-service
    participant OrderAPI as order-service (Internal API)
    participant DB as holiday_payment (MySQL)
    participant Kafka as Kafka (payment-success-topic)
    participant OrderListener as order-service (Listener)

    User->>PayOS: Quét QR & Chuyển khoản thành công
    PayOS->>Pay: POST /api/v1/payment/webhook
    Pay->>Pay: payOS.webhooks().verify(webhookBody)
    alt Chữ ký không hợp lệ
        Pay-->>PayOS: 400 Bad Request
    else Chữ ký hợp lệ & code == "00"
        Pay->>OrderAPI: getOrderByCode(orderCode)
        Pay->>DB: Kiểm tra existsByOrderId (Idempotency)
        alt Chưa có Invoice
            Pay->>DB: Transaction: saveAndFlush(Invoice)
            Pay->>Kafka: Send PaymentSuccessEvent (chờ ACK 5s)
            alt Kafka ACK thành công
                Pay-->>PayOS: 200 OK
                Kafka->>OrderListener: Consume PaymentSuccessEvent
                OrderListener->>OrderListener: Cập nhật Order -> PAID & gửi email
            else Kafka lỗi
                Pay->>DB: Rollback Transaction
                Pay-->>PayOS: 500 (để PayOS retry)
            end
        else Đã có Invoice (hoặc trùng concurrent unique order_id)
            Pay-->>PayOS: 200 OK (Idempotent)
        end
    end
```

---

### 3.7. Phân hệ Khuyến mãi & Ví Voucher (`PROMO` — `promotion-service`)

| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :-: |
| `FR-PROMO-01` | Nhân viên/Admin (`CREATE_PROMOTIONS`, `UPDATE_PROMOTIONS`, `DELETE_PROMOTIONS`, `VIEW_PROMOTIONS`) tạo, sửa, xóa và bật/tắt (`ACTIVE` / `INACTIVE`) chương trình khuyến mãi. | Cao |
| `FR-PROMO-02` | Mỗi khuyến mãi định nghĩa: `code` (duy nhất), `type` (`PERCENT` / `FIXED`), `discountPercentage` hoặc `discountAmount`, `minOrderValue`, `expiryDate` (null = vô thời hạn), `usageLimit` (null = vô hạn), `targetType` (`ALL`, `CUSTOMER`, `AGENT`, `SPECIFIC_EMAILS`). | Cao |
| `FR-PROMO-03` | Khi phát hành voucher theo đối tượng, hệ thống ghi nhận vào ví voucher người dùng (`user_voucher_wallets`, trạng thái `AVAILABLE` / `USED`). | Cao |
| `FR-PROMO-04` | Khách hàng xem ví voucher (`GET /api/v1/promotions/my-vouchers`), xóa voucher khỏi ví (`DELETE /my-vouchers/{id}`) và kiểm thử mã khi thanh toán (`POST /api/v1/promotions/validate`). | Cao |
| `FR-PROMO-05` | Điều kiện hợp lệ của voucher: chương trình `ACTIVE`, chưa quá `expiryDate`, `usedCount < usageLimit`, `totalAmount >= minOrderValue`, và voucher trong ví của user chưa dùng (`AVAILABLE`). | Cao |
| `FR-PROMO-06` | Hỗ trợ trừ lượt dùng (`/api/v1/internal/promotions/use`) và hoàn lượt dùng (`/api/v1/internal/promotions/rollback`) khi đơn bị hủy hoặc Saga bù trừ. | Cao |

---

### 3.8. Phân hệ Thông báo Thời gian thực (`NOTI` — `notification-service`)

| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :-: |
| `FR-NOTI-01` | Lưu trữ thông báo trong MongoDB (`notifications`) với TTL Index tự động xóa sau **90 ngày** (`expireAfter = "90d"`). | Cao |
| `FR-NOTI-02` | Lắng nghe sự kiện từ Kafka (`NotificationKafkaConsumer`) và API nội bộ (`/api/v1/internal/notifications`) để sinh thông báo cho từng user (`targetUserId`) hoặc vai trò quản trị (`targetRole = "ADMIN"`). | Cao |
| `FR-NOTI-03` | Cung cấp luồng đẩy sự kiện thời gian thực qua **Server-Sent Events** tại `GET /api/v1/notifications/stream` (`text/event-stream`). | Cao |
| `FR-NOTI-04` | Khách hàng xem thông báo của mình (`GET /api/v1/notifications/my`); Admin/người có quyền `VIEW_REPORTS` xem thông báo hệ thống (`GET /api/v1/notifications`); hỗ trợ đánh dấu đã đọc hàng loạt (`PUT /api/v1/notifications/read`). | Cao |

---

### 3.9. Phân hệ Chat Hỗ trợ Thời gian thực (`CHAT` — `chat-service`)

| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :-: |
| `FR-CHAT-01` | Khách hàng khởi tạo hoặc lấy lại cuộc hội thoại với cửa hàng qua `POST /api/v1/chat/start`. | Cao |
| `FR-CHAT-02` | Khách hàng xem hội thoại của mình (`GET /my-conversations`); nhân viên có quyền `VIEW_INBOX` xem toàn bộ hội thoại (`GET /conversations`). | Cao |
| `FR-CHAT-03` | Tải lịch sử tin nhắn sử dụng **Cursor-based Pagination** (`GET /api/v1/chat/{conversationId}/messages?cursor=...&limit=20`). Chỉ người tham gia hội thoại hoặc nhân viên hỗ trợ mới được phép đọc. | Cao |
| `FR-CHAT-04` | Gửi tin nhắn (`TEXT` hoặc đính kèm `mediaUrl`, hỗ trợ `replyToId`) và tín hiệu đang gõ qua **WebSocket STOMP** (`/ws-chat`, destination `/app/chat.send`, `/app/chat.typing`), broadcast đến `/topic/conversation/{id}` và `/topic/admin/conversations`. | Cao |
| `FR-CHAT-05` | Đánh dấu đã đọc (`POST /api/v1/chat/{conversationId}/read`) bằng bulk update trên MongoDB và broadcast sự kiện đọc (`READ`). | TB |
| `FR-CHAT-06` | Hỗ trợ trả lời tự động từ Bot (`POST /api/v1/chat/{conversationId}/bot-reply`) và theo dõi trạng thái trực tuyến (`GET /api/v1/chat/presence` qua Redis). | Thấp |

---

### 3.10. Phân hệ Quản trị Người dùng, Phân quyền & Dashboard (`ADM`, `DASH`)

| Mã | Mô tả yêu cầu | Ưu tiên |
| :--- | :--- | :-: |
| `FR-ADM-01` | Admin tạo tài khoản nhân viên (`POST /api/v1/admin/users/staff`), hệ thống tự sinh mật khẩu tạm và gửi email chào mừng qua `AuthEmailServiceImpl.sendNewStaffEmail()`. | Cao |
| `FR-ADM-02` | Admin xem danh sách nhân viên (`GET /staff`), danh sách khách hàng (`GET /customers`), khóa/mở khóa người dùng (`PATCH /{id}/status`). | Cao |
| `FR-ADM-03` | Admin xem tất cả vai trò, quyền (`GET /api/v1/admin/roles`, `/permissions`), tạo/cập nhật vai trò và gán quyền trực tiếp cho nhân viên (`PUT /api/v1/admin/users/{id}/permissions`). | Cao |
| `FR-DASH-01` | Người dùng có quyền `VIEW_REPORTS` hoặc `ROLE_ADMIN` xem số liệu Dashboard (`GET /api/v1/dashboard/metrics`): doanh thu hôm nay, số đơn mới, số SKU sắp hết hàng, số đại lý active, tổng khách hàng, khách mới hôm nay, dữ liệu biểu đồ doanh thu, tỷ lệ trạng thái đơn, danh sách sản phẩm sắp hết và đơn gần đây. | Cao |

---

## 4. Đặc tả dữ liệu & Từ điển dữ liệu

### 4.1. Sơ đồ quan hệ thực thể tổng quát (ERD)

```mermaid
erDiagram
    USER ||--o{ USER_ROLE : "gắn vai trò"
    ROLE ||--o{ USER_ROLE : "thuộc về"
    ROLE }o--o{ PERMISSION : "sở hữu quyền"
    USER ||--o| AGENT_PROFILE : "hồ sơ đại lý"
    USER ||--o{ ORDER : "đặt (qua userId)"
    ORDER ||--|{ ORDER_ITEM : "bao gồm"
    PRODUCT ||--o{ ORDER_ITEM : "tham chiếu productId"
    ORDER ||--o| INVOICE : "xuất hóa đơn"
    PROMOTION ||--o{ USER_VOUCHER_WALLET : "phát hành"
    USER ||--o{ USER_VOUCHER_WALLET : "sở hữu (qua userId)"
    CONVERSATION ||--|{ CHAT_MESSAGE : "chứa tin nhắn"
    USER ||--o{ NOTIFICATION : "nhận thông báo"
```

### 4.2. Từ điển dữ liệu chi tiết

#### A. Cơ sở dữ liệu MySQL (5 schema độc lập)

**1. Schema `holiday_identity` (`identity-service`)**
- **Bảng `users`**:
  - `id` (VARCHAR 36, PK), `email` (NOT NULL, unique index kết hợp `deleted_at`), `password_hash` (BCrypt, NOT NULL), `full_name` (NOT NULL), `phone_number` (VARCHAR 20, UNIQUE), `address`, `avatar_url`, `status` (VARCHAR 20: `active`, `pending`...), `is_enabled` (BOOLEAN, default `true`), `reset_token`, `reset_token_expiry`, `password_changed_at`, `auth_provider` (VARCHAR 20: `LOCAL`, `GOOGLE`), `last_seen_notification_at`, `is_online`, `last_seen_at`, cùng các trường kế thừa `BaseEntity` (`created_at`, `updated_at`, `deleted_at`).
- **Bảng `roles` & `permissions` & `user_role`**: Định nghĩa vai trò (`ADMIN`, `STAFF`, `CUSTOMER`, `AGENT`) và 28 quyền chi tiết.
- **Bảng `agent_profiles`**:
  - `id` (VARCHAR 36, PK), `user_id`, `business_name`, `tax_code`, `business_address`, `credit_limit` (`BigDecimal`), `used_credit` (`BigDecimal`), `status` (`PENDING`, `APPROVED`, `REJECTED`, `SUSPENDED`).

**2. Schema `holiday_product` (`product-service`)**
- **Bảng `products`** (Write Side):
  - `id` (VARCHAR 36, PK), `name`, `category`, `price` (`BigDecimal`), `material`, `rating` (`Double`), `reviews` (`Integer`), `image`, `badge`, `status` (`DRAFT`, `ACTIVE`, `OUT_OF_STOCK`), `colors` (`Set<String>`), `sizes` (`Set<String>`), `stock` (`Map<String, Integer>` theo khóa `<size>-<color>`).
- **Bảng `processed_events`**: Lưu `event_id` đã xử lý để chống trùng lặp Kafka consumer.

**3. Schema `holiday_order` (`order-service`)**
- **Bảng `orders`**:
  - `id` (VARCHAR 36, PK), `order_code` (Long, UNIQUE), `idempotency_key`, `payment_url`, `user_id`, `total_amount` (`BigDecimal`), `status` (`PENDING`, `PENDING_PAYMENT`, `PAID`, `COMPLETED`, `CANCELLED`), `payment_method` (`COD`, `PAYOS`), `shipping_address`, `phone_number`, `shipping_status` (`NOT_SHIPPED`, `SHIPPING`, `DELIVERED`), `estimated_delivery_date`, `email_status` (`PENDING`, `SENT`, `FAILED`), `email_retry_count`.
- **Bảng `order_items`**: `id`, `order_id`, `product_id`, `product_name`, `product_image_url`, `quantity`, `price`, `selected_color`, `selected_size`.
- **Bảng `outbox_events`**: Lưu payload sự kiện chưa phát (`PENDING` / `PUBLISHED` / `FAILED`) phục vụ Transactional Outbox.
- **Bảng `processed_events`**: Chống xử lý lặp cho Saga listener.

**4. Schema `holiday_payment` (`payment-service`)**
- **Bảng `invoices`**:
  - `id` (VARCHAR 36, PK), `order_id` (UNIQUE — chống trùng webhook đồng thời), `invoice_number` (`INV-...`), `issued_date`, `total_amount`, `payment_status` (`PAID`), `transaction_reference`.

**5. Schema `holiday_promotion` (`promotion-service`)**
- **Bảng `promotions`**:
  - `id` (VARCHAR 36, PK), `code` (UNIQUE), `discount_percentage`, `discount_amount`, `min_order_value`, `type` (`PERCENT`, `FIXED`), `expiry_date`, `usage_limit`, `used_count`, `target_type` (`CUSTOMER`, `AGENT`, `SPECIFIC_EMAILS`, `ALL`), `status` (`ACTIVE`, `INACTIVE`).
- **Bảng `user_voucher_wallets`**:
  - `id` (VARCHAR 36, PK), `user_id` (index), `promotion_id` (index), `status` (`AVAILABLE`, `USED`).
- **Bảng `processed_events`**: Chống xử lý lặp Kafka consumer.

#### B. Cơ sở dữ liệu MongoDB (`holiday-mongodb`)
- **Collection `products_catalog` (`product-service` — Read Side)**: Bản sao phi chuẩn hóa của `Product` kèm `TextIndexed` (`name` weight 3, `category` weight 2, `material` weight 1) và 3 Compound Indexes (`status+category+createdAt`, `status+category+price`, `status+rating`).
- **Collection `notifications` (`notification-service`)**: `id`, `type`, `entityType`, `entityId`, `title`, `message`, `severity`, `targetRole`, `targetUserId`, `actionUrl`, `metadata`, `isRead`, `isResolved`, `createdAt` (TTL Index `expireAfter = "90d"`).
- **Collection `conversations` (`chat-service`)**: `id`, `type` (`DIRECT`), `name`, `avatarUrl`, `customerId`, `status` (`OPEN`), `lastMessage` (embedded object tránh N+1 query), `createdAt`, `updatedAt`.
- **Collection `chat_messages` (`chat-service`)**: `id`, `conversationId`, `senderId`, `senderName`, `senderAvatar`, `content`, `contentType` (`TEXT`), `mediaUrl`, `replyToId`, `status` (`SENT`, `READ`), `deletedAt`, `createdAt`.

#### C. Bộ nhớ đệm Redis (`holiday-redis`)
| Key Pattern | TTL | Mục đích |
| :--- | :-: | :--- |
| `PENDING_REG:<email>` | 10 phút | Dữ liệu đăng ký B2C tạm thời trước khi verify OTP |
| `VERIFY_EMAIL:<email>` / `VERIFY_EMAIL_ATTEMPTS:<email>` | 10 phút | OTP xác minh email & bộ đếm sai (tối đa 5/mã) |
| `RESET_OTP:<email>` / `RESET_OTP_ATTEMPTS:<email>` | 10 phút | OTP khôi phục mật khẩu & bộ đếm sai (tối đa 5/mã) |
| `OTP_HOURLY_SEND:<prefix><email>` | 1 giờ | Trần gửi OTP tối đa 5 mã/giờ theo email |
| `OTP_HOURLY_ATTEMPTS:<prefix><email>` | 1 giờ | Bộ đếm sai OTP gộp tối đa 15 lần/giờ |
| `IP_RATE:<action>:<ip>` | 1 giờ | Giới hạn 10 yêu cầu/giờ theo IP (`register`, `resend`, `forgot`) |
| `LOGIN_ATTEMPTS:<email>:<ip>` | 15 phút | Khóa đăng nhập sau 3 lần sai mật khẩu trên cùng IP |
| `LOGIN_GLOBAL_ATTEMPTS:<email>` | 1 giờ | Khóa toàn cục sau 20 lần sai mật khẩu/giờ |
| `OTP:<email>` / `OTP_ATTEMPTS:<email>` / `OTP_CHALLENGE:<challengeId>` | 3 phút | OTP 2FA, số lần sai (5) và phiên thử thách cho Admin |
| `refresh_token:<token>` / `user_refresh_tokens:<email>` | 7 ngày | Quản lý phiên đa thiết bị & thu hồi Refresh Token |
| `refresh_grace:<oldToken>` | 15 giây | Cache kết quả refresh trong khoảng ân hạn multi-tab |
| `blacklist:token:<token>` | Còn lại của JWT | Danh sách đen Access Token đã đăng xuất |

---

## 5. Đặc tả giao diện ngoài & Hợp đồng API

### 5.1. Định tuyến tại API Gateway (`:8080`)
Cấu hình CORS cho phép `http://localhost:5173`, `http://127.0.0.1:5173`, `${FRONTEND_URL}` với `allowCredentials: true`.

| Đường dẫn Gateway | Đích chuyển tiếp |
| :--- | :--- |
| `/api/v1/auth/**` | `lb://identity-service` |
| `/api/v1/users/**`, `/api/v1/admin/users/**`, `/api/v1/admin/roles/**`, `/api/v1/admin/agents/**` | `lb://identity-service` |
| `/api/v1/products/**`, `/api/v1/admin/products/**`, `/api/v1/categories/**`, `/api/v1/brands/**` | `lb://product-service` |
| `/api/v1/orders/**`, `/api/v1/admin/orders/**`, `/api/v1/dashboard/**` | `lb://order-service` |
| `/api/v1/payment/**`, `/api/v1/payments/**` | `lb://payment-service` |
| `/api/v1/promotions/**`, `/api/v1/admin/promotions/**`, `/api/v1/user/promotions/**` | `lb://promotion-service` |
| `/api/v1/notifications/**` | `lb://notification-service` |
| `/api/v1/media/**` | `lb://media-service` |
| `/api/v1/chat/**` & `/ws-chat/**` (WS) | `lb://chat-service` & `lb:ws://chat-service` |

> [!WARNING]
> **[Gap kỹ thuật]** `AdminPromotionController` đang đặt `@RequestMapping("/api/v1/staff/promotions")`, trong khi `api-gateway` chỉ định tuyến `/api/v1/promotions/**`, `/api/v1/admin/promotions/**` và `/api/v1/user/promotions/**`. Các request quản lý khuyến mãi đi qua cổng `8080` sẽ bị 404 nếu chưa đồng bộ path.

### 5.2. Bảng tổng hợp REST API Endpoints

**Định dạng chuẩn thành công (`ApiResponse<T>`):** `{ status, message, data, timestamp }` (một số endpoint ở `promotion-service` và `media-service` trả DTO/Map trực tiếp).  
**Định dạng chuẩn lỗi (`ApiErrorResponse`):** `{ timestamp, status, error, message, path }`.

#### Auth & User (`identity-service`)
| Method | Endpoint | Quyền | Mô tả |
| :-: | :--- | :--- | :--- |
| `POST` | `/api/v1/auth/register` | Public | Lưu đăng ký tạm Redis & gửi OTP xác minh email |
| `POST` | `/api/v1/auth/verify-email` | Public | Xác minh OTP, tạo user DB & cấp phiên đăng nhập |
| `POST` | `/api/v1/auth/resend-verification` | Public | Gửi lại OTP xác minh email |
| `POST` | `/api/v1/auth/register/agent` | Public | Đăng ký hồ sơ đại lý B2B (`PENDING`) |
| `POST` | `/api/v1/auth/login` | Public | Đăng nhập Email/Mật khẩu (có khóa IP & 2FA) |
| `POST` | `/api/v1/auth/google` | Public | Đăng nhập Google OAuth2 (verify `aud`) |
| `POST` | `/api/v1/auth/verify-2fa` | Public | Xác minh 2FA kèm `challengeId` |
| `POST` | `/api/v1/auth/refresh` | Cookie/Public | Xoay vòng Refresh Token & cấp Access Token mới |
| `POST` | `/api/v1/auth/logout` | Authenticated | Blacklist Access Token & xóa Refresh Token Redis |
| `POST` | `/api/v1/auth/change-password` | Authenticated | Đổi mật khẩu & thu hồi mọi phiên |
| `POST` | `/api/v1/auth/forgot-password` | Public | Gửi OTP khôi phục mật khẩu |
| `POST` | `/api/v1/auth/reset-password` | Public | Đặt lại mật khẩu với `email + token` |
| `PUT` | `/api/v1/users/me` | Authenticated | Cập nhật thông tin cá nhân |
| `POST` | `/api/v1/users/me/avatar` | Authenticated | Đổi ảnh đại diện |
| `GET` | `/api/v1/admin/agents` | `VIEW_AGENTS` / `ADMIN` | Danh sách đại lý phân trang |
| `PATCH` | `/api/v1/admin/agents/{id}/approve` \| `reject` \| `credit` | `UPDATE_AGENTS` / `ADMIN` | Duyệt, từ chối hoặc cấp hạn mức công nợ đại lý |
| `POST/GET` | `/api/v1/admin/users/staff` | `ROLE_ADMIN` | Tạo mới & xem danh sách nhân viên |
| `GET` | `/api/v1/admin/users/customers` | `ROLE_ADMIN` | Danh sách khách hàng |
| `PATCH` | `/api/v1/admin/users/{id}/status` | `ROLE_ADMIN` | Khóa / mở khóa tài khoản |
| `PUT` | `/api/v1/admin/users/{id}/permissions` | `ROLE_ADMIN` | Gán quyền trực tiếp cho nhân viên |
| `GET/POST/PUT` | `/api/v1/admin/roles` & `/permissions` | `ROLE_ADMIN` | Quản lý vai trò và danh mục quyền |

#### Product, Order, Payment, Promotion, Notification, Chat, Media
| Service | Method | Endpoint | Quyền | Mô tả |
| :-: | :-: | :--- | :--- | :--- |
| Product | `GET` | `/api/v1/products`, `/colors` | Public | Tìm kiếm, lọc, phân trang sản phẩm & màu sắc |
| Product | `GET` | `/api/v1/products/all` | `VIEW_PRODUCTS` / `ADMIN` | Lấy toàn bộ sản phẩm (quản trị) |
| Product | `POST/PUT/DELETE` | `/api/v1/products`, `/{id}` | `CREATE`/`UPDATE`/`DELETE_PRODUCTS` / `ADMIN` | Thêm, sửa, xóa sản phẩm |
| Order | `POST` | `/api/v1/orders` | Authenticated | Tạo đơn hàng (hỗ trợ `Idempotency-Key`) |
| Order | `GET` | `/api/v1/orders/my-orders` | Authenticated | Xem đơn hàng cá nhân |
| Order | `POST` | `/api/v1/orders/{id}/cancel` | Authenticated | Khách tự hủy đơn đang chờ |
| Order | `GET` | `/api/v1/orders/all` | `VIEW_ORDERS` / `ADMIN` | Xem tất cả đơn hàng |
| Order | `PATCH` | `/api/v1/orders/{id}` | `UPDATE_ORDERS` / `ADMIN` | Cập nhật trạng thái đơn & giao hàng |
| Order | `POST` | `/api/v1/orders/{id}/resend-email`, `/resend-all-failed-emails` | `ROLE_ADMIN` | Gửi lại email đơn hàng lỗi |
| Order | `GET` | `/api/v1/dashboard/metrics` | `VIEW_REPORTS` / `ADMIN` | Lấy số liệu thống kê Dashboard |
| Payment | `POST` | `/api/v1/payment/webhook` | Public (PayOS Signature) | Webhook nhận kết quả thanh toán PayOS |
| Promotion | `GET/DELETE` | `/api/v1/promotions/my-vouchers`, `/{id}` | Authenticated | Xem và xóa voucher trong ví |
| Promotion | `POST` | `/api/v1/promotions/validate` | Authenticated | Kiểm tra mã giảm giá hợp lệ |
| Promotion | `GET/POST/PUT/DELETE/PATCH` | `/api/v1/staff/promotions/**` | `*_PROMOTIONS` | Quản lý chương trình khuyến mãi |
| Noti | `GET` | `/api/v1/notifications/my`, `/stream` | Authenticated | Xem thông báo cá nhân & kết nối SSE |
| Noti | `GET` | `/api/v1/notifications` | `VIEW_REPORTS` / `ADMIN` | Xem thông báo quản trị |
| Noti | `PUT` | `/api/v1/notifications/read` | Authenticated | Đánh dấu đã đọc thông báo |
| Chat | `POST/GET` | `/api/v1/chat/start`, `/my-conversations`, `/{id}/messages`, `/{id}/read`, `/presence`, `/{id}/bot-reply` | Authenticated | Nghiệp vụ hội thoại & tin nhắn khách hàng |
| Chat | `GET` | `/api/v1/chat/conversations` | `VIEW_INBOX` / `ADMIN` | Xem toàn bộ hộp thư hỗ trợ |
| Chat | `STOMP` | `/ws-chat` (`/app/chat.send`, `/app/chat.typing`) | Authenticated (WS Token) | Nhắn tin & trạng thái đang gõ thời gian thực |
| Media | `POST` | `/api/v1/media/upload` | Authenticated | Tải ảnh/file lên Cloudinary |

### 5.3. Sự kiện Kafka (Event Contracts)
| Topic | Producer | Consumer | Mục đích |
| :--- | :--- | :--- | :--- |
| `order-created-topic` | `order-service` (Outbox) | `promotion-service`, `notification-service`... | Thông báo đơn hàng mới được khởi tạo |
| `order-cancelled-topic` | `order-service` (Outbox) | `product-service`, `promotion-service`, `notification-service` | Hoàn kho / hoàn voucher khi đơn bị hủy |
| `order-status-updated-topic` | `order-service` (Outbox) | `notification-service` | Thông báo thay đổi trạng thái đơn |
| `stock-reservation-failed-topic` | `product-service` | `order-service` (`OrderSagaOrchestrator`) | Kích hoạt Saga bù trừ hủy đơn |
| `voucher-failed-topic` | `promotion-service` | `order-service` (`OrderSagaOrchestrator`) | Kích hoạt Saga bù trừ hủy đơn |
| `payment-success-topic` | `payment-service` | `order-service` (`PaymentEventListener`), `notification-service` | Gạch nợ đơn hàng sang `PAID` & thông báo |
| `product-catalog-sync-topic` | `product-service` | `product-service` (Mongo Read Side) | Đồng bộ CQRS từ MySQL sang `products_catalog` |

---

## 6. Ma trận phân quyền (RBAC & Permissions)

Khởi tạo tự động bởi [IdentityDataSeeder.java](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/core/config/IdentityDataSeeder.java).

| Phân nhóm | Danh sách Permissions (28 quyền) | `ADMIN` | `STAFF` | `CUSTOMER` | `AGENT` |
| :--- | :--- | :-: | :-: | :-: | :-: |
| **Sản phẩm** | `VIEW_PRODUCTS`, `CREATE_PRODUCTS`, `UPDATE_PRODUCTS`, `DELETE_PRODUCTS` | ✔ | Tùy gán | — | — |
| **Tồn kho** | `VIEW_INVENTORY`, `CREATE_INVENTORY`, `UPDATE_INVENTORY` | ✔ | Tùy gán | — | — |
| **Đơn hàng** | `VIEW_ORDERS`, `CREATE_ORDERS`, `UPDATE_ORDERS`, `DELETE_ORDERS` | ✔ | Tùy gán | Đơn cá nhân | Đơn cá nhân |
| **Đại lý & Công nợ** | `VIEW_AGENTS`, `CREATE_AGENTS`, `UPDATE_AGENTS`, `DELETE_AGENTS`, `VIEW_DEBTS`, `UPDATE_DEBTS` | ✔ | Tùy gán | — | — |
| **Khuyến mãi** | `VIEW_PROMOTIONS`, `CREATE_PROMOTIONS`, `UPDATE_PROMOTIONS`, `DELETE_PROMOTIONS` | ✔ | Tùy gán | Ví cá nhân | Ví cá nhân |
| **Báo cáo & Chat** | `VIEW_REPORTS`, `VIEW_INBOX`, `CREATE_INBOX` | ✔ | Tùy gán | Chat cá nhân | Chat cá nhân |
| **Người dùng** | `VIEW_USERS`, `CREATE_USERS`, `UPDATE_USERS`, `DELETE_USERS` | ✔ | — | Hồ sơ cá nhân | Hồ sơ cá nhân |

---

## 7. Yêu cầu phi chức năng (NFR)

### 7.1. Bảo mật (`NFR-SEC`)
- **NFR-SEC-01:** Mật khẩu băm bằng BCrypt; không lưu hoặc ghi log mật khẩu thô. OTP chỉ ghi log ở dev khi chưa cấu hình `MAIL_PASSWORD`.
- **NFR-SEC-02:** Access Token JWT sống 5 phút, chỉ lưu trong RAM phía client; Refresh Token nằm trong cookie `HttpOnly`, `SameSite=Strict`, `Secure` bật ở `prod`, không xuất hiện trong JSON response.
- **NFR-SEC-03:** `JWT_SECRET_KEY` bắt buộc cấu hình qua biến môi trường ở profile `prod`, không sử dụng khóa fallback.
- **NFR-SEC-04:** Không tin header `X-Forwarded-For` / `X-Real-IP` trừ khi bật `app.security.trust-proxy-headers=true`.
- **NFR-SEC-05:** Các service downstream (`DownstreamJwtSecurityAutoConfiguration`) mặc định chặn mọi request trừ public GET catalog và `/api/v1/payment/webhook`; chấp nhận đánh đổi không kiểm tra Redis blacklist ở downstream do Access Token chỉ sống 5 phút.
- **NFR-SEC-06:** Webhook PayOS bắt buộc kiểm tra chữ ký HMAC-SHA256 thông qua PayOS SDK.

### 7.2. Hiệu năng (`NFR-PERF`)
- **NFR-PERF-01:** Bật Java 21 Virtual Threads, HikariCP pool, Hibernate batching và HTTP Client 5 keep-alive cho Feign.
- **NFR-PERF-02:** Đọc danh mục sản phẩm phục vụ khách hàng truy vấn trực tiếp MongoDB Read Model (`products_catalog`) kết hợp Redis Cache thay vì join nhiều bảng MySQL.
- **NFR-PERF-03:** Truy vấn dashboard dùng `GROUP BY` ở tầng SQL; tải đơn hàng và danh sách người dùng theo batch (`/batch`) để triệt tiêu N+1 queries.
- **NFR-PERF-04:** Thời gian phản hồi p95 cho API đọc danh mục sản phẩm mục tiêu ≤ 300 ms ở tải 200 người dùng đồng thời **[Cần xác nhận chỉ tiêu nghiệm thu]**.

### 7.3. Độ tin cậy & Tính nhất quán (`NFR-REL`)
- **NFR-REL-01:** Giao dịch đặt hàng không giữ DB connection khi gọi HTTP ngoại vi; sự kiện liên service phát qua Transactional Outbox (`FOR UPDATE SKIP LOCKED`, chờ Kafka ACK).
- **NFR-REL-02:** Consumer Kafka đảm bảo idempotent qua bảng `processed_events` (`INSERT IGNORE`), retry 3 lần với exponential backoff và đẩy bản tin lỗi sang Dead Letter Topic (DLT).
- **NFR-REL-03:** Trừ tồn kho đa dòng sắp xếp theo `(productId, variant)` và cập nhật có điều kiện (`quantity >= qty`) để tránh deadlock và bán vượt tồn kho.
- **NFR-REL-04:** Gọi OpenFeign giữa các service được bảo vệ bởi Resilience4j Circuit Breaker và timeout 5 giây.

### 7.4. Vận hành & Giám sát (`NFR-OPS`)
- **NFR-OPS-01:** Tất cả 11 microservices + `config-server` có đầy đủ `application-dev.yml` và `application-prod.yml` (`ddl-auto: validate` ở `prod`).
- **NFR-OPS-02:** Tắt health check mail (`management.health.mail.enabled: false`) để lỗi SMTP tạm thời không làm `/actuator/health` chuyển `503`.
- **NFR-OPS-03:** Hỗ trợ distributed tracing qua Zipkin và MDC logging (`traceId`, `username`).

---

## 8. Ma trận truy vết & Tiêu chí chấp nhận

| Mã AC | Liên kết FR | Kịch bản kiểm thử | Kết quả mong đợi |
| :-: | :--- | :--- | :--- |
| `AC-01` | `FR-AUTH-01..03` | Đăng ký B2C với email hợp lệ rồi xác minh OTP đúng | Bảng `users` chỉ có bản ghi sau bước `/verify-email`; trước đó chỉ có key Redis `PENDING_REG`. |
| `AC-02` | `FR-AUTH-04..06` | Đăng nhập Google lần đầu rồi dùng Quên mật khẩu đặt MK | Tài khoản tạo bởi Google đặt được mật khẩu qua OTP email và đăng nhập được bằng cả 2 cách. |
| `AC-03` | `FR-AUTH-05` | Nhập sai mật khẩu 3 lần từ cùng 1 IP | IP đó bị khóa 15 phút, Frontend bật Modal dẫn sang Quên mật khẩu; IP khác chưa bị khóa (tới ngưỡng 20 lần/giờ). |
| `AC-04` | `FR-AUTH-11..13` | Mở 2 tab, F5 đồng thời đúng lúc Access Token hết hạn | Nhờ Grace Period 15s, cả 2 tab đều làm mới thành công, không bị đá phiên. |
| `AC-05` | `FR-AUTH-13` | Gọi `/logout` rồi dùng lại Refresh Token cũ gọi `/refresh` | Bị từ chối 401 do Refresh Token đã bị xóa khỏi Redis. |
| `AC-06` | `FR-ORD-02` | Gửi 2 request `POST /orders` cùng `Idempotency-Key` | Chỉ 1 đơn được tạo, tồn kho chỉ trừ 1 lần. |
| `AC-07` | `FR-PROD-06` | 2 người mua đồng thời biến thể chỉ còn 1 sản phẩm | Chỉ 1 đơn giữ hàng thành công; đơn còn lại báo lỗi hết hàng, tồn kho cuối = 0 (không âm). |
| `AC-08` | `FR-PAY-02..05` | PayOS gửi webhook trùng 3 lần liên tiếp cho cùng `orderCode` | Chỉ tạo đúng 1 `Invoice` (nhờ `existsByOrderId` + `unique(order_id)`), đơn chuyển `PAID` một lần. |
| `AC-09` | `FR-ORD-08` | Khách hủy đơn đã `PAID` | Hệ thống từ chối hủy vì chỉ cho hủy khi `PENDING` hoặc `PENDING_PAYMENT`. |
| `AC-10` | `FR-CHAT-03..04` | Khách gửi tin nhắn qua STOMP và Admin mở hội thoại | Tin nhắn lưu DB (`SENT`), broadcast real-time; khi Admin đọc chuyển trạng thái `READ` (✓✓). |

---

## 9. Các vấn đề tồn đọng & Điểm cần xác nhận

### 9.1. Lỗi / Khoảng trống kỹ thuật phát hiện từ mã nguồn (`[Gap kỹ thuật]`)
1. **Lệch route quản lý khuyến mãi:** `AdminPromotionController` sử dụng `/api/v1/staff/promotions`, nhưng `api-gateway` (`application.yml`) chỉ khai báo `/api/v1/promotions/**`, `/api/v1/admin/promotions/**`, `/api/v1/user/promotions/**`. Cần bổ sung `/api/v1/staff/promotions/**` vào `api-gateway` hoặc đổi prefix controller cho khớp.
2. **Bảo mật tại `chat-service`:** File `chat-service/.../SecurityConfig.java` hiện cấu hình `.anyRequest().permitAll()`, dựa vào resolve user ở controller và `WebSocketAuthInterceptor`. Cần rà soát lại nếu triển khai lộ cổng service trực tiếp ngoài Gateway.
3. **Nâng cấp chữ ký JWT dài hạn:** Toàn bộ service đang chia sẻ chung khóa đối xứng HMAC (`jwt.secret-key`). Định hướng dài hạn là chuyển sang `RS256`/`ES256` (chỉ `identity-service` giữ private key).

### 9.2. Điểm nghiệp vụ cần chủ dự án xác nhận (`[Cần xác nhận]`)
1. **Nghiệp vụ B2B / Đại lý:** Cơ chế tính giá sỉ (chiết khấu % theo cấp đại lý) và việc kiểm tra/trừ hạn mức công nợ (`usedCredit <= creditLimit`) khi đại lý đặt hàng chưa được cài đặt trong `OrderServiceImpl`.
2. **Tự động hủy đơn PayOS quá hạn:** Chưa có scheduled job tự động hủy đơn `PENDING_PAYMENT` và hoàn tồn kho/voucher sau một khoảng thời gian (ví dụ 15–30 phút) nếu khách không quét QR.
3. **Hoàn tiền khi Admin hủy đơn `PAID`:** Khi Admin chuyển đơn `PAID` sang `CANCELLED`, hệ thống mới hoàn tồn kho, chưa có quy trình ghi nhận hoàn tiền / đối soát hóa đơn.
4. **Lưu trữ giỏ hàng:** Giỏ hàng hiện quản lý phía Frontend; cần xác nhận có yêu cầu đồng bộ giỏ hàng đa thiết bị ở Backend không.
5. **Chi phí vận chuyển & Đánh giá sản phẩm:** Hiện tổng tiền đơn hàng bằng tổng tiền hàng trừ voucher (chưa có phí ship) và chưa có module đánh giá/bình luận sản phẩm từ người mua.
