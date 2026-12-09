# Identity Service — Nghiệp vụ Xác thực, Phiên đăng nhập & Bảo mật

Tài liệu mô tả toàn bộ nghiệp vụ, luồng xử lý, cơ chế bảo mật và cấu hình hiện hành của `identity-service`.

---

## 1. Tổng quan kiến trúc xác thực

Hệ thống tách bạch rõ vai trò giữa `identity-service` và các microservice còn lại:

- **`identity-service`** ([AuthController.java](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/modules/auth/controller/AuthController.java), [SecurityConfig.java](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/core/security/SecurityConfig.java)):
  - Cấp phát Access Token (JWT) và Refresh Token (UUID lưu Redis).
  - Quản lý đăng ký, xác minh email, đăng nhập (Email/Mật khẩu + Google OAuth2 thống nhất), 2FA cho quản trị viên, quên/đặt lại mật khẩu, đổi mật khẩu, làm mới token, đăng xuất (blacklist access token + xóa refresh token).
  - Kiểm tra Redis Blacklist và `passwordChangedAt` tại [JwtAuthenticationFilter.java](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/core/security/jwt/JwtAuthenticationFilter.java).
- **Các microservice downstream** ([DownstreamJwtSecurityAutoConfiguration.java](file:///D:/Holiday/microservices/common-library/src/main/java/atmin/core/security/jwt/DownstreamJwtSecurityAutoConfiguration.java)):
  - Tự xác thực chữ ký và thời hạn JWT Access Token bằng `JwtTokenVerifier` (dùng chung `jwt.secret-key`) theo cơ chế stateless.
  - **Đánh đổi có chủ đích**: các service downstream không kiểm tra Redis blacklist hay `passwordChangedAt`. Với `access-expiration` là **5 phút**, rủi ro token đã logout/đổi mật khẩu còn hiệu lực ở downstream được giới hạn tối đa 5 phút để đổi lấy hiệu năng stateless.
  - **Hướng nâng cấp dài hạn**: chuyển thuật toán ký JWT từ HMAC (`HS256`) dùng chung secret sang bất đối xứng (`RS256` / `ES256`), chỉ `identity-service` giữ private key để ký và các service khác chỉ dùng public key để verify.

---

## 2. Nghiệp vụ chi tiết từng luồng

### 2.1. Đăng ký khách hàng (B2C) & Xác minh Email

**Nguyên tắc:** Tài khoản chưa xác minh email **không được ghi vào MySQL** (`users`), mà chỉ lưu tạm trên Redis.

1. **Đăng ký (`POST /api/v1/auth/register`)** — `AuthenticationServiceImpl.register()`:
   - Kiểm tra dữ liệu đầu vào ([RegisterRequest.java](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/modules/auth/dto/RegisterRequest.java)): email hợp lệ, mật khẩu tối thiểu 8 ký tự, họ tên tối đa 100 ký tự, SĐT Việt Nam (`^(0|\+84)[0-9]{9}$`).
   - Kiểm tra email và SĐT không trùng với tài khoản đã tồn tại trong bảng `users` **trước** khi tính rate limit hay gửi email (tránh tốn quota Resend cho request không hợp lệ).
   - Áp dụng giới hạn **10 yêu cầu/giờ theo IP** (`IP_RATE:register:<ip>`) và **tối đa 5 mã/giờ theo email** (`OTP_HOURLY_SEND:VERIFY_EMAIL:<email>`).
   - Mã hóa mật khẩu bằng `BCryptPasswordEncoder` và lưu tạm vào Redis key `PENDING_REG:<email>` ([PendingRegistrationRedis.java](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/modules/auth/redis/PendingRegistrationRedis.java), TTL **10 phút**).
   - Sinh mã OTP 6 chữ số bằng `SecureRandom`, lưu Redis `VERIFY_EMAIL:<email>` (TTL **10 phút**, cooldown gửi lại **60 giây**) và gửi email bất đồng bộ (`@Async`) kèm retry backoff qua [AuthEmailServiceImpl.java](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/modules/auth/service/AuthEmailServiceImpl.java). Nếu gửi lỗi, hệ thống tự hoàn tác cooldown và bộ đếm lượt gửi để không phạt oan người dùng.
2. **Xác minh Email (`POST /api/v1/auth/verify-email`)** — `AuthenticationServiceImpl.verifyEmail()`:
   - Kiểm tra `PENDING_REG:<email>` còn tồn tại trên Redis.
   - Kiểm tra OTP dùng `INCR` nguyên tử trên Redis:
     - Sai OTP: tăng `VERIFY_EMAIL_ATTEMPTS:<email>` (tối đa **5 lần** cho 1 mã -> xóa OTP yêu cầu mã mới) và `OTP_HOURLY_ATTEMPTS:VERIFY_EMAIL:<email>` (tối đa **15 lần/giờ** qua các mã).
     - Đúng OTP: kiểm tra trùng email/SĐT lần cuối, tạo `User` trong MySQL với role `CUSTOMER`, `status = "active"`, `isEnabled = true`, xóa `PENDING_REG:<email>` và cấp phiên đăng nhập.
3. **Gửi lại mã (`POST /api/v1/auth/resend-verification`)**:
   - Kiểm tra `PENDING_REG:<email>` còn tồn tại, áp dụng rate limit IP (`IP_RATE:resend:<ip>`), cooldown 60 giây và trần 5 mã/giờ.

---

### 2.2. Đăng ký đối tác / đại lý (B2B)

- **Endpoint:** `POST /api/v1/auth/register/agent` — `AuthenticationServiceImpl.registerAgent()`.
- Tạo `User` với role `AGENT`, `status = "pending"`, `isEnabled = false`, đồng thời tạo bản ghi `AgentProfile` với `AgentStatus.PENDING`.
- Không cấp token; tài khoản chỉ đăng nhập được sau khi Admin/Staff xét duyệt kích hoạt.

---

### 2.3. Đăng nhập thống nhất (Email/Mật khẩu + Google OAuth2) & 2FA

**Nguyên tắc:** Một địa chỉ email tương ứng với **1 tài khoản duy nhất**. Không tách cứng tài khoản Google với tài khoản mật khẩu.

#### A. Đăng nhập bằng Email & Mật khẩu (`POST /api/v1/auth/login`)
1. **Xác định IP an toàn & Chống dò mật khẩu**:
   - `AuthController.extractClientIp()`: chỉ đọc `X-Forwarded-For` / `X-Real-IP` khi `app.security.trust-proxy-headers=true` (mặc định `false`, dùng `request.getRemoteAddr()` để chống giả mạo header).
   - **Khóa theo `email + IP`** (`LOGIN_ATTEMPTS:<email>:<ip>`, TTL **15 phút**): sai **3 lần** trên cùng thiết bị/IP sẽ khóa đăng nhập bằng mật khẩu trên IP đó và trả `ACCOUNT_LOCKED_3_ATTEMPTS` để Client bật Modal dẫn sang Quên mật khẩu.
   - **Khóa tổng theo `email`** (`LOGIN_GLOBAL_ATTEMPTS:<email>`, TTL **1 giờ**): sai quá **20 lần/giờ** trên mọi IP (chống botnet phân tán) sẽ khóa đăng nhập password cho email đó, ép đi qua Quên mật khẩu.
2. **Xác thực & Phân tách Portal**:
   - Gọi `AuthenticationManager` + [UserDetailServiceCustom.java](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/core/security/principal/UserDetailServiceCustom.java). Đăng nhập thành công sẽ xóa bộ đếm sai.
   - Kiểm tra `portal`: chặn role quản trị (`ADMIN`, `STAFF`, `MANAGER`...) đăng nhập vào portal `customer` và ngược lại.
3. **2FA cho quản trị viên**:
   - Nếu user có role quản trị (`isAdministrativeRole`): [TwoFactorAuthServiceImpl.java](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/modules/auth/service/TwoFactorAuthServiceImpl.java) sinh `challengeId` (UUID, TTL **3 phút**) gắn với email và OTP 6 số, gửi email `@Async` (cooldown 60 giây), trả về `{ require2fa: true, challengeId }` chưa cấp token.
   - Khi gọi `POST /api/v1/auth/verify-2fa`, bắt buộc gửi kèm `email`, `otpCode` và `challengeId` hợp lệ; sai 5 lần sẽ xóa OTP, `challengeId` và buộc đăng nhập lại.

#### B. Đăng nhập bằng Google (`POST /api/v1/auth/google`)
- Xử lý tại [OAuth2ServiceImpl.java](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/modules/auth/service/OAuth2ServiceImpl.java).
- Gọi `https://oauth2.googleapis.com/tokeninfo` để xác minh `aud` / `azp` của token khớp với `google.client-id` (chống dùng token từ ứng dụng khác), sau đó gọi `userinfo` và bắt buộc `email_verified == true`.
- Nếu email chưa có trong MySQL: tạo `User` role `CUSTOMER`, `authProvider = "GOOGLE"`, `isEnabled = true`, `status = "active"`.
- Nếu email đã có trong MySQL: cho phép đăng nhập vào chính tài khoản đó nếu không bị khóa và không phải role quản trị.

---

### 2.4. Quên mật khẩu & Đặt lại mật khẩu

Cho phép mọi tài khoản hợp lệ (bao gồm tài khoản tạo bằng Google muốn đặt mật khẩu để đăng nhập bằng Email/Mật khẩu).

1. **Yêu cầu mã khôi phục (`POST /api/v1/auth/forgot-password`)**:
   - Tìm `User` theo `email`.
   - Áp dụng rate limit IP (`IP_RATE:forgot:<ip>`, tối đa 10 lần/giờ), cooldown 60 giây và trần **5 mã/giờ** theo email (`OTP_HOURLY_SEND:RESET_OTP:<email>`).
   - Sinh OTP 6 số (`SecureRandom`), lưu Redis `RESET_OTP:<email>` (TTL **10 phút**) và gửi email `@Async` với retry backoff.
2. **Đặt lại mật khẩu (`POST /api/v1/auth/reset-password`)**:
   - Validate [ResetPasswordRequest.java](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/modules/auth/dto/ResetPasswordRequest.java): bắt buộc có `email`, `token` (OTP), `newPassword` (tối thiểu **8 ký tự**), `confirmPassword`.
   - Kiểm tra OTP qua `RESET_OTP:<email>`, `RESET_OTP_ATTEMPTS:<email>` (5 lần/mã) và `OTP_HOURLY_ATTEMPTS:RESET_OTP:<email>` (15 lần/giờ).
   - Cập nhật `password`, `passwordChangedAt = LocalDateTime.now()`, xóa toàn bộ khóa đăng nhập (`LOGIN_ATTEMPTS:<email>:*` và `LOGIN_GLOBAL_ATTEMPTS:<email>`) và thu hồi toàn bộ Refresh Token của user.

---

### 2.5. Quản lý phiên đăng nhập (Kiểu Facebook), Đổi mật khẩu & Đăng xuất

#### Cơ chế `AccessToken` + `RefreshToken` (Silent Refresh đa thiết bị)
- **Access Token (JWT)**: TTL **5 phút** (`300000 ms`), ký HMAC-SHA qua [JwtProvider.java](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/core/security/jwt/JwtProvider.java). Trên Client, `accessToken` **chỉ lưu trong RAM** (Redux `authSlice`), không lưu `localStorage`.
- **Refresh Token (UUID)**: TTL **7 ngày** (`604800000 ms`), lưu trên Redis tại [RefreshTokenRepository.java](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/modules/auth/repository/RefreshTokenRepository.java).
  - Trả về trình duyệt qua cookie **`HttpOnly`**, `SameSite=Strict`, `path=/api/v1/auth`, thuộc tính `Secure` đọc từ `app.cookie.secure`, đồng thời **xóa khỏi JSON response body** trước khi trả về Client.
- **Đa thiết bị**: Khi `login` hoặc `verifyEmail` thành công (`skipRevokeAll = true`), hệ thống giữ nguyên các phiên hợp lệ trên thiết bị khác.
- **Làm mới token (`POST /api/v1/auth/refresh`)** — `TokenManagementServiceImpl.refresh()`:
  - Áp dụng **Refresh Token Rotation** kèm **Grace Period 15 giây** (`refresh_grace:<oldToken>`): nếu nhiều tab/F5 đồng thời gửi cùng một token trong vòng 15 giây đầu, request sau nhận lại cặp token vừa cấp thay vì bị hiểu nhầm là Reuse Attack.
  - Sau 15 giây, nếu token đã `revoked` bị dùng lại, hệ thống coi là **Reuse Attack** và thu hồi toàn bộ phiên của user đó.

#### Đăng xuất (`POST /api/v1/auth/logout`)
- Đưa `accessToken` hiện tại vào Redis blacklist ([TokenBlacklistRepository.java](file:///D:/Holiday/microservices/identity-service/src/main/java/atmin/modules/auth/repository/TokenBlacklistRepository.java), key `blacklist:token:<token>`).
- Xóa hoàn toàn `refresh_token:<token>` khỏi Redis và gỡ khỏi `user_refresh_tokens:<email>`, đồng thời xóa cookie `refreshToken` trên trình duyệt hiện tại.

#### Đổi mật khẩu (`POST /api/v1/auth/change-password`)
- Kiểm tra mật khẩu cũ, mật khẩu mới khác mật khẩu cũ và khớp xác nhận.
- Cập nhật `passwordChangedAt` và thu hồi toàn bộ Refresh Token trên mọi thiết bị (`revokeAllUserTokens`).

---

## 3. Bảng tổng hợp API Endpoints

| Endpoint | Method | Xác thực | Mô tả |
| :--- | :--- | :--- | :--- |
| `/api/v1/auth/register` | `POST` | Public | Validate DB trước, lưu tạm Redis & gửi OTP xác minh email |
| `/api/v1/auth/verify-email` | `POST` | Public | Xác minh OTP, tạo user trong MySQL & cấp phiên đăng nhập |
| `/api/v1/auth/resend-verification` | `POST` | Public | Gửi lại OTP xác minh email (cooldown 60s, max 5/giờ) |
| `/api/v1/auth/register/agent` | `POST` | Public | Đăng ký tài khoản đại lý (trạng thái `PENDING` chờ duyệt) |
| `/api/v1/auth/login` | `POST` | Public | Đăng nhập Email/Mật khẩu (khóa IP+email & tổng email, 2FA admin) |
| `/api/v1/auth/google` | `POST` | Public | Đăng nhập Google OAuth2 (verify `aud`, gộp tài khoản theo email) |
| `/api/v1/auth/verify-2fa` | `POST` | Public | Xác minh OTP 2FA kèm `challengeId` cho quản trị viên |
| `/api/v1/auth/refresh` | `POST` | Cookie / Body | Làm mới Access Token & xoay vòng Refresh Token (grace 15s) |
| `/api/v1/auth/logout` | `POST` | Bearer JWT | Blacklist Access Token + xóa Refresh Token trên Redis & cookie |
| `/api/v1/auth/change-password` | `POST` | Bearer JWT | Đổi mật khẩu & thu hồi phiên trên toàn bộ thiết bị |
| `/api/v1/auth/forgot-password` | `POST` | Public | Gửi OTP khôi phục mật khẩu qua email (rate limit IP & 5/giờ) |
| `/api/v1/auth/reset-password` | `POST` | Public | Xác minh OTP + email, đặt lại mật khẩu & mở khóa đăng nhập |

---

## 4. Danh sách Redis Keys & Cấu hình chính

### Redis Keys sử dụng trong module
| Key Pattern | TTL | Mục đích |
| :--- | :--- | :--- |
| `PENDING_REG:<email>` | 10 phút | Dữ liệu đăng ký tạm trước khi verify email |
| `VERIFY_EMAIL:<email>` | 10 phút | OTP xác minh email khi đăng ký |
| `VERIFY_EMAIL_ATTEMPTS:<email>` | 10 phút | Số lần nhập sai OTP xác minh email (tối đa 5/mã) |
| `RESET_OTP:<email>` | 10 phút | OTP đặt lại mật khẩu |
| `RESET_OTP_ATTEMPTS:<email>` | 10 phút | Số lần nhập sai OTP đặt lại mật khẩu (tối đa 5/mã) |
| `OTP_HOURLY_SEND:<prefix><email>` | 1 giờ | Trần gửi OTP theo email (tối đa 5 mã/giờ) |
| `OTP_HOURLY_ATTEMPTS:<prefix><email>` | 1 giờ | Bộ đếm sai OTP gộp theo giờ (tối đa 15 lần/giờ) |
| `IP_RATE:<action>:<ip>` | 1 giờ | Giới hạn request theo IP cho `register`, `resend`, `forgot` (10/giờ) |
| `LOGIN_ATTEMPTS:<email>:<ip>` | 15 phút | Số lần nhập sai mật khẩu theo thiết bị/IP (tối đa 3) |
| `LOGIN_GLOBAL_ATTEMPTS:<email>` | 1 giờ | Số lần nhập sai mật khẩu tổng theo email (tối đa 20/giờ) |
| `OTP:<email>` | 3 phút | OTP 2FA cho tài khoản quản trị |
| `OTP_ATTEMPTS:<email>` | 3 phút | Số lần nhập sai OTP 2FA (tối đa 5) |
| `OTP_CHALLENGE:<challengeId>` | 3 phút | Phiên thử thách 2FA gắn với email admin |
| `refresh_token:<token>` | 7 ngày | Metadata Refresh Token |
| `user_refresh_tokens:<email>` | 7 ngày | Tập Refresh Token đang hoạt động của user |
| `refresh_grace:<oldToken>` | 15 giây | Cache cặp token mới trong khoảng ân hạn chống lỗi multi-tab |
| `blacklist:token:<token>` | Còn lại của JWT | Access Token đã đăng xuất |

### Cấu hình chính ([config-server](file:///D:/Holiday/microservices/config-server/src/main/resources/configurations/application.yml), [application-dev.yml](file:///D:/Holiday/microservices/identity-service/src/main/resources/application-dev.yml), [application-prod.yml](file:///D:/Holiday/microservices/identity-service/src/main/resources/application-prod.yml))
- `jwt.access-expiration`: `300000` (5 phút)
- `jwt.refresh-expiration`: `604800000` (7 ngày)
- `jwt.secret-key`: `${JWT_SECRET_KEY}` (bắt buộc qua biến môi trường ở profile `prod`)
- `app.cookie.secure`: `false` ở `dev`, `${COOKIE_SECURE:true}` ở `prod`
- `app.security.trust-proxy-headers`: mặc định `false` (chỉ bật `true` khi chạy sau reverse proxy/gateway tin cậy)
- `spring.mail.*`: Cấu hình SMTP Resend (`smtp.resend.com:587`, `MAIL_FROM`, `MAIL_PASSWORD`)
- `google.client-id`: `${GOOGLE_CLIENT_ID}` (dùng để kiểm tra `aud`/`azp` khi đăng nhập Google)
