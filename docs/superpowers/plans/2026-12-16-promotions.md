# Kế Hoạch Hoàn Thiện Chức Năng Khuyến Mãi & Ví Voucher (`promotions`)

> **For agentic workers:** REQUIRED SUB-SKILL: Use `superpowers:subagent-driven-development` (recommended) hoặc `superpowers:executing-plans` để triển khai từng task theo đúng quy trình TDD (`test-driven-development`) và kiểm tra cuối (`verification-before-completion`). Đánh dấu checkbox (`- [ ]`) theo tiến độ.

**Goal:** Hoàn thiện đồng bộ nghiệp vụ Khuyến mãi & Ví Voucher giữa `commerce-service` và `client` — sửa các lỗi tính giảm giá `%` ở Checkout, gỡ mã giả `"ATMIN10"` ở Giỏ hàng, hỗ trợ tài khoản mới nhận/áp voucher công khai, đồng bộ đầy đủ `maxDiscountAmount` / `startDate` / `perUserLimit`, vá lỗ hổng IDOR `X-User-Id` và N+1 query.

**Architecture:**
- **Backend (`commerce-service` — `atmin.modules.promotion`):** Giữ schema MySQL hiện có trong `V1__init_commerce.sql` (`promotion_promotions`, `promotion_wallets`, `promotion_usages`), tuân thủ biên Spring Modulith (giao tiếp qua `UserInternalApi`, `NotificationInternalApi`, `OutboxService`, `PromotionInternalApi`). Bổ sung API khám phá & lưu voucher công khai (`/available`, `/{id}/claim`), sửa logic `perUserLimit > 1` trên ví, tách remote call khỏi `@Transactional`.
- **Frontend (`client/`):** Dùng một hàm tính chiết khấu thuần duy nhất `calculateVoucherDiscount` trong `promotionService.ts` cho `CheckoutModal`, đồng bộ trường `maxDiscountAmount` / `startDate` / `perUserLimit` trên `PromotionFormModal` & `AdminPromotions`, hỗ trợ chọn/lưu voucher trực tiếp trong `OffersModal`, `MyPromotions` và `CheckoutModal`.

**Tech Stack:** Java 21, Spring Boot 4.2, Spring Modulith, Bean Validation, JUnit 5 + Mockito, React 18, TypeScript, Tailwind CSS.

## Global Constraints
- Không phá vỡ schema MySQL hiện tại (`V1__init_commerce.sql`, `spring.jpa.hibernate.ddl-auto: validate`); không tạo migration mới nếu không thật sự cần.
- Không gọi HTTP/Feign (`UserInternalApi`, `NotificationInternalApi`) lặp trong vòng lặp hoặc giữ DB transaction mở khi gửi thông báo hàng loạt (`AGENTS.md` §4).
- Không tin header `X-User-Id` từ client/gateway (`GatewayAuthFilter` forward JWT nguyên vẹn, không strip `X-User-Id`); luôn xác định user từ `Authentication.getName()`.
- Không trùng lặp công thức tính giảm giá voucher giữa các component Frontend; `CartDrawer` không chứa mã giảm giá hardcoded (`ATMIN10`).
- Mọi thay đổi trong `atmin.modules.promotion` phải qua `ModulithVerificationTest`.

## Review Focus
1. **Checkout với voucher `PERCENT` có `maxDiscountAmount`:** Trước đây `CheckoutModal.tsx` đọc `appliedVoucher.discountAmount || 0` nên voucher `SALE10`/`VIP20` hiển thị giảm `0 đ` trên UI trong khi Backend trừ tiền thật — cần test khớp 100% giữa `calculateVoucherDiscount` (FE) và `PromotionService.calculateDiscount` (BE).
2. **Tài khoản mới đăng ký không có voucher khả dụng:** Trước đây `distributeToWallets` chỉ chạy 1 lần lúc tạo promotion — cần test tài khoản mới gọi `/available`, bấm `/claim` idempotent và áp dụng mã `ALL`/`CUSTOMER` lúc checkout không bị chặn `"Bạn không sở hữu mã giảm giá này"`.
3. **Voucher có `perUserLimit > 1` hoặc `null` (không giới hạn):** Trước đây `applyVoucherForOrder` set `wallet.status = "USED"` ngay lần 1 làm lần 2 bị từ chối — cần test dùng đủ `perUserLimit` lần, chặn ở lần `perUserLimit + 1`, và hủy đơn khôi phục đúng trạng thái ví.
4. **Promotion bị xóa mềm (`deleted_at != null`) nhưng vẫn còn bản ghi trong `promotion_wallets`:** Trước đây `getMyVouchers` gọi `findById` từng dòng và ném exception làm sập toàn bộ API `/my-vouchers` — cần test batch query bỏ qua promotion đã xóa.
5. **Giả mạo `X-User-Id` & múi giờ `datetime-local`:** Chặn tuyệt đối dùng `X-User-Id` trên `UserPromotionController`; form sửa voucher trên Admin giữ đúng giờ địa phương khi mở lại `startDate` / `expiryDate`.

---

### Task 1: Vá Bảo Mật Controller, Bean Validation & Sửa Lỗi Core Logic Backend

**Files:**
- Modify: `microservices/commerce-service/src/main/java/atmin/modules/promotion/dto/PromotionCreateReq.java`
- Modify: `microservices/commerce-service/src/main/java/atmin/modules/promotion/controller/AdminPromotionController.java`
- Modify: `microservices/commerce-service/src/main/java/atmin/modules/promotion/controller/UserPromotionController.java`
- Modify: `microservices/commerce-service/src/main/java/atmin/modules/promotion/service/PromotionService.java`
- Modify: `microservices/commerce-service/src/main/java/atmin/commerce/config/PromotionDataSeeder.java`
- Test: `microservices/commerce-service/src/test/java/atmin/modules/promotion/service/PromotionServiceTest.java`

**Interfaces:**
- Consumes: `UserInternalApi.getUserByEmail(String)`, `UserInternalApi.getAllUsers()`, `NotificationInternalApi.createNotification(...)`, `OutboxService.recordAuditEvent(...)`
- Produces:
  - `PromotionService.createPromotion(PromotionCreateReq, String actorId) -> PromotionDTO`
  - `PromotionService.updatePromotion(String id, PromotionCreateReq, String actorId) -> PromotionDTO`
  - `PromotionService.deletePromotion(String id, String actorId) -> void`
  - `PromotionService.togglePromotionStatus(String id, String actorId) -> void`
  - `PromotionService.getMyVouchers(String userId) -> List<UserVoucherDTO>`
  - `PromotionService.applyVoucherForOrder(String code, BigDecimal subtotal, String userId, String orderId) -> BigDecimal`

- [ ] **Step 1: Viết các test thất bại trong `PromotionServiceTest.java`**

Bổ sung các test case:
- `applyVoucherSupportsPerUserLimitGreaterThanOneAndReleasesCorrectly()`: tạo promotion `perUserLimit = 2`, gọi `applyVoucherForOrder` lần 1 (`wallet.status` vẫn là `"AVAILABLE"`), lần 2 (`wallet.status` chuyển `"USED"`), lần 3 ném `IllegalArgumentException`; sau đó gọi `releaseVoucherForOrder` cho `ord-2` thì `wallet.status` quay lại `"AVAILABLE"` và `usedCount` về `1`.
- `getMyVouchersBatchesPromotionsAndSkipsSoftDeleted()`: ví có 2 bản ghi `w1` (promo `p1` tồn tại), `w2` (promo `p2` đã bị soft-delete nên `findAllById` chỉ trả `[p1]`) → `getMyVouchers` trả về 1 phần tử không ném lỗi và chỉ gọi `promoRepo.findAllById(...)` đúng 1 lần.
- `createPromotionRejectsInvalidTypeOrDateRange()`: `startDate` sau `expiryDate`, hoặc `type = "PERCENT"` thiếu `discountPercentage` → ném `IllegalArgumentException`.

- [ ] **Step 2: Chạy test để xác nhận thất bại**

Run: `.\gradlew.bat :commerce-service:test --tests "atmin.modules.promotion.service.PromotionServiceTest" --no-daemon`
Expected: FAIL vì `getMyVouchers` vẫn gọi `findById` trong loop và `applyVoucherForOrder` set `USED` ngay ở lần 1.

- [ ] **Step 3: Thêm Bean Validation cho `PromotionCreateReq` và `@Valid` trên `AdminPromotionController`**

- Trong `PromotionCreateReq.java`: thêm `@NotBlank` cho `code`, `type`, `targetType`; `@NotNull @DecimalMin("0")` cho `minOrderValue`; `@DecimalMin("0.01") @DecimalMax("100")` cho `discountPercentage` (nullable); `@DecimalMin("1")` cho `discountAmount` và `maxDiscountAmount`; `@Min(1)` cho `usageLimit` và `perUserLimit`.
- Trong `AdminPromotionController.java`: thêm `@Valid` vào `createPromotion` và `updatePromotion`, nhận `Authentication authentication` để truyền `actorId` (`authentication != null ? authentication.getName() : "SYSTEM"`) phục vụ audit log.

- [ ] **Step 4: Vá IDOR trong `UserPromotionController.java`**

- Gỡ bỏ hoàn toàn `@RequestHeader("X-User-Id")` khỏi tất cả endpoint (`getMyVouchers`, `deleteMyVoucher`, `validateCode`).
- Đổi `UserClient` sang `UserInternalApi` (đúng ranh giới interface); phương thức `resolveUser(Authentication authentication)` chỉ đọc `authentication.getName()` và tra `userInternalApi.getUserByEmail(email)` (ném `AccessDeniedException` nếu chưa xác thực).

- [ ] **Step 5: Sửa `PromotionService.java` và `PromotionDataSeeder.java`**

- Chuyển dependency `UserClient`/`NotificationClient` sang `UserInternalApi`/`NotificationInternalApi` và thêm `OutboxService` + `TransactionTemplate` (hoặc tách `@Async` / non-transactional helper cho bước gọi `UserInternalApi` + `NotificationInternalApi`).
- Chuẩn hóa `code = req.getCode().trim().toUpperCase()` khi tạo/sửa/validate/apply.
- Thêm `validatePromotionPayload(PromotionCreateReq req)`: kiểm tra `type` ∈ `{PERCENT, FIXED}`, `targetType` ∈ `{ALL, CUSTOMER, SPECIFIC_EMAILS}`, giá trị giảm tương ứng `> 0`, và nếu cả `startDate != null && expiryDate != null` thì `!startDate.isAfter(expiryDate)`.
- Dùng `ResourceNotFoundException` khi không tìm thấy `Promotion` hoặc `UserVoucherWallet`; dùng `AccessDeniedException` khi user xóa ví không thuộc về mình.
- Sửa `getMyVouchers(userId)`: thu thập `promotionIds`, gọi `promotionRepository.findAllById(promotionIds)` 1 lần thành `Map<String, Promotion>`, lọc bỏ ví có promotion `null` (đã soft-delete).
- Sửa `applyVoucherForOrder`: tính `long usedByUser = promotionUsageRepository.countByPromotionIdAndUserId(...)`; chỉ set `wallet.setStatus("USED")` khi `promotion.getPerUserLimit() != null && (usedByUser + 1) >= promotion.getPerUserLimit()`.
- Sửa `releaseVoucherForOrder`: sau khi xóa `PromotionUsage` của `orderId`, đếm lại `remaining = countByPromotionIdAndUserId(...)`; nếu `promotion.getPerUserLimit() == null || remaining < promotion.getPerUserLimit()` thì đặt lại `wallet.setStatus("AVAILABLE")`.
- Tách việc lưu DB và phân phối thông báo: trong `createPromotion`, gọi `userInternalApi.getAllUsers()` **trước** hoặc ngoài DB transaction (hoặc dùng `TransactionTemplate` cho phần lưu `Promotion` + batch `UserVoucherWallet` + `OutboxService.recordAuditEvent`), rồi đẩy notification ra ngoài transaction (`try/catch` từng lô không giữ connection DB). Ghi `outboxService.recordAuditEvent(...)` cho create/update/delete/toggle.
- Trong `PromotionDataSeeder.java`: cập nhật text log sang `commerce-service`, lọc user role `CUSTOMER` cho promotion có `targetType = "CUSTOMER"`, bổ sung `maxDiscountAmount` cho `SALE10` (`50_000`) và `VIP20` (`150_000`).

- [ ] **Step 6: Chạy test & Modulith check để xác nhận PASS**

Run: `.\gradlew.bat :commerce-service:test --tests "atmin.modules.promotion.service.PromotionServiceTest" --tests "atmin.commerce.ModulithVerificationTest" --no-daemon`
Expected: PASS tất cả test cases.

- [ ] **Step 7: Commit**

```bash
git add microservices/commerce-service/src/main/java/atmin/modules/promotion/ microservices/commerce-service/src/main/java/atmin/commerce/config/PromotionDataSeeder.java microservices/commerce-service/src/test/java/atmin/modules/promotion/
git commit -m "fix(promotion): harden controller auth, validation, perUserLimit and N+1 queries"
```

---

### Task 2: Hỗ Trợ Tài Khoản Mới Xem, Lưu & Dùng Voucher Công Khai (`/available`, `/claim`, Lazy-Claim)

**Files:**
- Modify: `microservices/commerce-service/src/main/java/atmin/modules/promotion/repository/PromotionRepository.java`
- Modify: `microservices/commerce-service/src/main/java/atmin/modules/promotion/dto/UserVoucherDTO.java`
- Modify: `microservices/commerce-service/src/main/java/atmin/modules/promotion/service/PromotionService.java`
- Modify: `microservices/commerce-service/src/main/java/atmin/modules/promotion/controller/UserPromotionController.java`
- Test: `microservices/commerce-service/src/test/java/atmin/modules/promotion/service/PromotionServiceTest.java`

**Interfaces:**
- Consumes: `UserDto.getRoles()`
- Produces:
  - `PromotionService.getAvailablePublicPromotions(String userId, List<String> roles) -> List<PromotionDTO>`
  - `PromotionService.claimPromotion(String promotionId, String userId, List<String> roles) -> UserVoucherDTO`
  - Endpoints: `GET /api/v1/promotions/available`, `POST /api/v1/promotions/{id}/claim`

- [ ] **Step 1: Viết test thất bại trong `PromotionServiceTest.java`**

Bổ sung các test case:
- `newUserCanClaimPublicPromotionIdempotently()`: user mới chưa có `UserVoucherWallet` gọi `claimPromotion("p1", "u-new", List.of("CUSTOMER"))` → tạo `UserVoucherWallet` trạng thái `"AVAILABLE"`; gọi lần 2 không tạo trùng bản ghi mà trả về ví hiện có.
- `claimPromotionRejectsSpecificEmailsTarget()`: promotion có `targetType = "SPECIFIC_EMAILS"` và user chưa được phân phối → ném `IllegalArgumentException`.
- `validateAndApplyAllowPublicPromotionWithoutPreExistingWallet()`: user mới nhập mã `CHAOBANMOI` (`targetType = "ALL"`) ở Checkout dù chưa bấm lưu ví trước → `validateVoucher` hợp lệ và `applyVoucherForOrder` tự tạo `UserVoucherWallet` (lazy-claim) rồi trừ lượt thành công.

- [ ] **Step 2: Chạy test để xác nhận thất bại**

Run: `.\gradlew.bat :commerce-service:test --tests "atmin.modules.promotion.service.PromotionServiceTest" --no-daemon`
Expected: FAIL với lỗi thiếu method `claimPromotion` / chưa hỗ trợ lazy-claim.

- [ ] **Step 3: Thêm query và logic public promotions + claim trong `PromotionRepository` & `PromotionService`**

- Trong `PromotionRepository`: thêm `@Query("SELECT p FROM Promotion p WHERE p.status = 'ACTIVE' AND p.deletedAt IS NULL AND p.targetType IN :targetTypes AND (p.startDate IS NULL OR p.startDate <= :now) AND (p.expiryDate IS NULL OR p.expiryDate > :now) AND (p.usageLimit IS NULL OR p.usedCount < p.usageLimit) ORDER BY p.createdAt DESC")` trả `List<Promotion>`.
- Trong `PromotionService`:
  - `getAvailablePublicPromotions(String userId, List<String> roles)`: xác định `targetTypes` (`"ALL"`, và `"CUSTOMER"` nếu `roles` chứa `"CUSTOMER"`), loại bỏ các promotion mà user đã có trong `UserVoucherWallet` hoặc đã dùng hết `perUserLimit`.
  - `claimPromotion(String promotionId, String userId, List<String> roles)`: kiểm tra promotion `ACTIVE`, còn hạn, còn lượt, `targetType` thuộc `"ALL"` hoặc `"CUSTOMER"` (khớp role); nếu user đã có ví (`findByUserIdAndPromotionIdAndDeletedAtIsNull`) thì trả về idempotent, chưa có thì tạo mới `"AVAILABLE"`.
  - Trong `validateVoucher` và `applyVoucherForOrder`: bổ sung truyền/kiểm tra `isPublicEligible(promotion, userId)` — nếu user chưa có ví nhưng `targetType` là `"ALL"` (hoặc `"CUSTOMER"` và user là `CUSTOMER`), cho phép `validateVoucher` pass và trong `applyVoucherForOrder` tự khởi tạo `UserVoucherWallet` (chú ý bọc `DataIntegrityViolationException` hoặc khóa theo `(userId, promotionId)` nếu có race).
- Trong `UserPromotionController`: thêm `GET /api/v1/promotions/available` và `POST /api/v1/promotions/{id}/claim`.

- [ ] **Step 4: Chạy test để xác nhận PASS**

Run: `.\gradlew.bat :commerce-service:test --tests "atmin.modules.promotion.service.PromotionServiceTest" --tests "atmin.commerce.ModulithVerificationTest" --no-daemon`
Expected: PASS tất cả test cases.

- [ ] **Step 5: Commit**

```bash
git add microservices/commerce-service/src/main/java/atmin/modules/promotion/ microservices/commerce-service/src/test/java/atmin/modules/promotion/
git commit -m "feat(promotion): allow new users to browse, claim and apply public vouchers"
```

---

### Task 3: Đồng Bộ DTO, Helper Tính Chiết Khấu & Giao Diện Quản Trị (`AdminPromotions`, `PromotionFormModal`)

**Files:**
- Modify: `client/src/features/promotions/services/promotionService.ts`
- Modify: `client/src/features/promotions/components/PromotionFormModal.tsx`
- Modify: `client/src/features/promotions/pages/AdminPromotions.tsx`

**Interfaces:**
- Consumes: `GET/POST/PUT/DELETE/PATCH /api/v1/admin/promotions`, `GET /api/v1/promotions/available`, `POST /api/v1/promotions/{id}/claim`
- Produces:
  - `calculateVoucherDiscount(promo: Pick<Promotion, 'type' | 'discountAmount' | 'discountPercentage' | 'maxDiscountAmount'> | null | undefined, subtotal: number): number`
  - `toDatetimeLocalValue(iso?: string | null): string`
  - `Promotion` / `PromotionCreateReq` với `maxDiscountAmount`, `startDate`, `perUserLimit`

- [ ] **Step 1: Cập nhật `promotionService.ts` với đầy đủ kiểu dữ liệu và helper dùng chung**

- Thêm `maxDiscountAmount?: number | null`, `startDate?: string | null`, `perUserLimit?: number | null` vào `Promotion` và `PromotionCreateReq`.
- Thêm `getAvailablePromotions: () => callApi<Promotion[]>('/promotions/available', 'GET')` và `claimPromotion: (id: string) => callApi<UserVoucher>(`/promotions/${id}/claim`, 'POST')`.
- Export `calculateVoucherDiscount(promo, subtotal)`:
  - `FIXED`: lấy `promo.discountAmount ?? 0`.
  - `PERCENT`: tính `Math.round((subtotal * (promo.discountPercentage ?? 0)) / 100)`, nếu `promo.maxDiscountAmount && promo.maxDiscountAmount > 0` thì lấy `Math.min(discount, promo.maxDiscountAmount)`.
  - Cuối cùng clamp `Math.max(0, Math.min(discount, subtotal))`.
- Export `toDatetimeLocalValue(iso)` (chuyển theo giờ local `YYYY-MM-DDTHH:mm` thay vì `toISOString()` bị lệch `-7h`).

- [ ] **Step 2: Cập nhật `PromotionFormModal.tsx`**

- Thêm ô nhập:
  - `Mức giảm tối đa (VNĐ)` (tùy chọn, hiển thị khi `type === 'PERCENT'`).
  - `Ngày bắt đầu` (`startDate`, `datetime-local`, tùy chọn qua checkbox hoặc để trống = hiệu lực ngay).
  - `Giới hạn mỗi tài khoản` (`perUserLimit`, number >= 1, tùy chọn).
- Dùng `toDatetimeLocalValue` khi nạp `initialData.startDate` và `initialData.expiryDate`.
- Validate trước khi submit: nếu cả `startDate` và `expiryDate` đều có và `new Date(startDate) >= new Date(expiryDate)` thì báo `toast.error` và dừng submit; tự chuẩn hóa `code.trim().toUpperCase()`.

- [ ] **Step 3: Cập nhật `AdminPromotions.tsx`**

- Hiển thị rõ `Tối đa ${fmt(v.maxDiscountAmount)}` với mã `PERCENT` có trần.
- Hiển thị `startDate` (nếu có) và badge trạng thái chính xác (`Tạm dừng` / `Chưa bắt đầu` / `Đã hết hạn` / `Hết lượt` / `Hoạt động`).
- Hiển thị `perUserLimit` (ví dụ `Tối đa ${v.perUserLimit} lượt/người`) nếu được cấu hình.

- [ ] **Step 4: Kiểm tra TypeScript & Build**

Run: `cd client && npx tsc --noEmit && npm run build`
Expected: 0 lỗi TypeScript, build thành công.

- [ ] **Step 5: Commit**

```bash
git add client/src/features/promotions/
git commit -m "feat(client/promotions): sync maxDiscountAmount, startDate, perUserLimit in admin UI"
```

---

### Task 4: Hoàn Thiện Checkout, Ví Ưu Đãi & Gỡ Mã Giả Trên Client

**Files:**
- Modify: `client/src/core/components/common/CartDrawer.tsx`
- Modify: `client/src/core/components/common/CheckoutModal.tsx`
- Modify: `client/src/core/components/common/OffersModal.tsx`
- Modify: `client/src/features/promotions/pages/MyPromotions.tsx`

**Interfaces:**
- Consumes: `promotionService.validateCode`, `promotionService.getMyVouchers`, `promotionService.getAvailablePromotions`, `promotionService.claimPromotion`, `calculateVoucherDiscount`
- Produces: Luồng áp dụng voucher thật đồng nhất từ `OffersModal` / `MyPromotions` → `CheckoutModal` → `orderApi.createOrder`

- [ ] **Step 1: Gỡ bỏ mã giảm giá hardcoded `"ATMIN10"` trong `CartDrawer.tsx`**

- Xóa state `voucher`, `voucherOk`, công thức `Math.floor(subtotal * 0.1)` và ô nhập mã giả `"ATMIN10"` khỏi `CartDrawer.tsx`.
- Giữ dòng ghi chú nhỏ ngay trên nút `Tiến Hành Thanh Toán`: `"Mã giảm giá & ưu đãi được áp dụng ở bước Thanh toán."` để tránh lệch giá giữa Giỏ hàng và Checkout.

- [ ] **Step 2: Sửa lỗi tính giảm giá & thêm chọn nhanh voucher trong `CheckoutModal.tsx`**

- Dùng `calculateVoucherDiscount(appliedVoucher, itemsAmount)` cho cả dòng hiển thị `"Đã áp dụng mã ... (Giảm ... đ)"`, dòng `"Giảm giá:"` và `totalAmount`.
- Khi mở `CheckoutModal` (và `user` đã đăng nhập), tải song song `getMyVouchers()` + `getAvailablePromotions()` để hiển thị danh sách voucher khả dụng bấm **Chọn** 1 chạm (tự điền `voucherCode` và gọi `validateCode`).
- Hỗ trợ tự động đọc mã từ query `?voucher=...` hoặc `sessionStorage.getItem('selected_voucher_code')` (do `MyPromotions` / `OffersModal` lưu khi user bấm `"Dùng ngay"`), đồng thời thêm nút **Gỡ mã** khi đang áp voucher.
- Nếu `itemsAmount` giảm xuống dưới `appliedVoucher.minOrderValue`, tự gỡ `appliedVoucher` hoặc hiển thị `voucherError` rõ ràng.

- [ ] **Step 3: Nâng cấp `MyPromotions.tsx` và `OffersModal.tsx`**

- Đồng bộ logic hiển thị điều kiện: `INACTIVE`, `startDate > now` (`Chưa bắt đầu`), `expiryDate < now` (`Hết hạn`), `usedCount >= usageLimit` (`Hết lượt`), `status === 'USED'` (`Đã dùng`).
- Hiển thị `maxDiscountAmount` (`Tối đa Xđ`) và `perUserLimit` (`Tối đa N lượt/người`).
- Bổ sung mục **"Ưu đãi công khai có thể lưu"** từ `getAvailablePromotions()` với nút **"Lưu vào ví"** (`claimPromotion`) để tài khoản mới thấy và nhận voucher ngay.
- Thêm nút **"Sao chép mã"** (`navigator.clipboard.writeText`) và nút **"Dùng ngay"** lưu mã vào `sessionStorage('selected_voucher_code')` trước khi điều hướng `/b2c`.

- [ ] **Step 4: Kiểm tra TypeScript & Build**

Run: `cd client && npx tsc --noEmit && npm run build`
Expected: 0 lỗi TypeScript, build thành công, không còn chuỗi `"ATMIN10"` trong `client/src/`.

- [ ] **Step 5: Commit**

```bash
git add client/src/core/components/common/CartDrawer.tsx client/src/core/components/common/CheckoutModal.tsx client/src/core/components/common/OffersModal.tsx client/src/features/promotions/pages/MyPromotions.tsx
git commit -m "fix(client/promotions): fix percent discount calculation, remove fake cart voucher, add wallet picker"
```

---

### Task 5: Verification Before Completion & Cập Nhật `update.md`

**Files:**
- Modify: `update.md`

- [ ] **Step 1: Chạy toàn bộ test suite Backend liên quan & Modulith check**

Run: `.\gradlew.bat :common-library:jar :commerce-service:test :commerce-service:compileJava --no-daemon`
Expected: Toàn bộ test (`PromotionServiceTest`, `ModulithVerificationTest`, `OrderServiceBoundaryTest`, `OrderPaymentAndDashboardTest`, v.v.) PASS 100%, 0 skipped/failed.

- [ ] **Step 2: Chạy kiểm tra Frontend typecheck & production build**

Run: `cd client && npx tsc --noEmit && npm run build`
Expected: Exit code `0`, không có cảnh báo hoặc lỗi biên dịch.

- [ ] **Step 3: Post-Task Gate (theo `AGENTS.md` §5.5)**

- Kiểm tra 0-caller: mọi method mới trong `PromotionService`, `UserPromotionController`, `promotionService.ts` đều có caller thật.
- Kiểm tra không trùng lặp: chỉ có 1 helper `calculateVoucherDiscount` ở FE và 1 `calculateDiscount` ở BE.
- Kiểm tra không còn tham chiếu `ATMIN10` hoặc `@RequestHeader("X-User-Id")` trong `promotion`.

- [ ] **Step 4: Cập nhật `update.md` (nếu tổng thay đổi mang tính hoàn thiện phân hệ theo chuẩn dự án)**

Bổ sung mục tổng kết ngắn bằng tiếng Việt kèm `git diff --stat` và kết quả kiểm chứng thực tế.
