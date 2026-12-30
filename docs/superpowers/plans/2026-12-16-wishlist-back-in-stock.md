# Kế hoạch triển khai: Danh sách yêu thích & Báo khi có hàng lại / giảm giá

**Mục tiêu:** Cho phép khách hàng lưu sản phẩm theo đúng biến thể (size/màu), đăng ký nhận thông báo khi biến thể hết hàng có hàng lại hoặc khi sản phẩm giảm giá, và mở thẳng đúng biến thể từ thông báo/email để thêm vào giỏ trong 1 chạm.

**Kiến trúc:**
- **Dữ liệu (`commerce-service`):** Bảng `wishlist_items` (Flyway `V3__add_wishlist_items.sql`) khóa duy nhất `(user_id, product_id, size, color)`, đánh index `idx_wishlist_stock_watch` và `idx_wishlist_price_watch` để truy vấn theo lô không N+1.
- **Sự kiện & Idempotency:** Dùng Transactional Outbox (`commerce.events`) với `VariantRestockedEvent` và `ProductPriceDroppedEvent`. Consumer `WishlistNotificationConsumer` dùng `ProcessedEventRepository.tryAcquire("wishlist:" + eventId)` để chống trùng lặp, ưu tiên FIFO (`createdAt ASC`) theo số lượng nhập về, batch lấy thông tin user qua `UserInternalApi.getUsersByIds`, đẩy SSE qua `NotificationInternalApi` và gửi email `@Async`.
- **Ranh giới Modulith:** Module `atmin.modules.wishlist` chỉ dùng `atmin.modules.product.api.*`, `atmin.modules.user.api.*`, `atmin.modules.notification.api.*`, `atmin.commerce.infrastructure.*`.
- **Frontend (`client`):** `features/wishlist` (`/b2c/wishlist`), nút ♡ trên `ProductCard` & `ProductDetailModal`, nút **"Báo tôi khi có hàng"** khi biến thể hết hàng, gắn `NotificationMenu` lên header `B2CPortal` và hỗ trợ mở thẳng `ProductDetailModal` theo query `?productId=...&size=...&color=...`.

## Các tác vụ
1. **Migration & Contracts:** Tạo `V3__add_wishlist_items.sql`, thêm `VariantRestockedEvent` & `ProductPriceDroppedEvent` vào `CommerceEvents.java`, mở route `/api/v1/wishlist/**` tại `api-gateway`.
2. **Product & Inventory Triggers (TDD):** Phát `VARIANT_RESTOCKED` khi tồn kho chuyển `<= 0` → `> 0` (`InventoryService`, `ProductInternalApiImpl`, `ProductService.updateProduct`) và `PRODUCT_PRICE_DROPPED` khi giá hiệu lực giảm (`ProductService.updateProduct`).
3. **Module Wishlist & Notifications (TDD):** Tạo `WishlistItem`, `WishlistItemRepository`, DTOs, `WishlistService`, `WishlistEmailService`, `WishlistNotificationService`, `WishlistNotificationConsumer`, `WishlistController`, template `email/wishlist-alert.html`, và khai báo trong `CommerceServiceApplication`.
4. **Frontend B2C:** Tạo `wishlist.api.ts`, `useWishlist.ts`, `WishlistPage.tsx`, cập nhật `ProductCard.tsx`, `ProductDetailModal.tsx`, `B2CPortal.tsx`, `core/routes/index.tsx`.
5. **Kiểm thử & Gate:** Chạy `:common-library`, `:commerce-service:test` (bao gồm `ModulithVerificationTest`), `npx tsc --noEmit`, `npm run build`, kiểm tra 0-caller/duplication/imports và cập nhật `update.md`.
