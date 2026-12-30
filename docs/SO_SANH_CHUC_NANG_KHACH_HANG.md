# So sánh chức năng: Khách vãng lai vs Khách đã đăng nhập (B2C)

Tài liệu đối chiếu trực tiếp theo hiện trạng mã nguồn frontend (`client/`) và phân quyền API backend (`microservices/`) của hệ thống **Holiday Fashion**.

---

## 1. Tổng quan phân quyền hiện hành

| Tiêu chí | Khách vãng lai (Guest) | Khách đã đăng nhập (`CUSTOMER`) |
| :--- | :--- | :--- |
| **Trang mặc định khi vào `/` hoặc `/b2c`** | Vào thẳng cửa hàng [B2CPortal](file:///d:/Holiday/client/src/features/products/pages/B2CPortal.tsx) | Vào thẳng cửa hàng [B2CPortal](file:///d:/Holiday/client/src/features/products/pages/B2CPortal.tsx) |
| **Xác thực API** | Chỉ gọi được các endpoint `permitAll()` trong [DownstreamJwtSecurityAutoConfiguration](file:///d:/Holiday/microservices/common-library/src/main/java/atmin/core/security/jwt/DownstreamJwtSecurityAutoConfiguration.java#L86-L101) | Có JWT Access Token + HttpOnly Refresh Token cookie, truy cập toàn bộ API khách hàng |
| **Khi bấm tính năng yêu cầu đăng nhập** | Giữ nguyên giỏ hàng, thông báo và chuyển sang `/login` kèm `state.from` để quay lại đúng trang/bước cũ | Thực thi trực tiếp |

---

## 2. Bảng so sánh chi tiết chức năng theo nhóm nghiệp vụ

| Nhóm chức năng | Chức năng cụ thể | Khách vãng lai | Khách đã đăng nhập | Ghi chú triển khai |
| :--- | :--- | :---: | :---: | :--- |
| **Khám phá sản phẩm** | Xem danh sách sản phẩm, phân trang cursor ("Xem thêm") | ✅ Có | ✅ Có | `GET /api/v1/products/cursor` (`permitAll`) |
| **Khám phá sản phẩm** | Tìm kiếm từ khóa, lọc theo danh mục (`Áo`, `Quần`, `Đầm/Váy`), sắp xếp | ✅ Có | ✅ Có | Thực hiện trên [useB2CPortal](file:///d:/Holiday/client/src/features/products/hooks/useB2CPortal.ts) |
| **Khám phá sản phẩm** | Xem chi tiết sản phẩm, giá gốc / giá khuyến mãi (`-%`), tồn kho từng biến thể (màu/size) | ✅ Có | ✅ Có | [ProductCard](file:///d:/Holiday/client/src/core/components/common/ProductCard.tsx), [ProductDetailModal](file:///d:/Holiday/client/src/core/components/common/ProductDetailModal.tsx) |
| **Kích thước sản phẩm** | Xem bảng kích thước chuẩn (`SizeChart`) của từng sản phẩm | ✅ Có | ✅ Có | `GET /api/v1/products/{id}/size-chart` (`permitAll`) |
| **Giỏ hàng & Đặt hàng** | Thêm sản phẩm vào giỏ, tăng/giảm số lượng, xóa sản phẩm khỏi giỏ | ✅ Có | ✅ Có | Lưu trong `localStorage` (`holiday_b2c_cart`), giữ nguyên khi đăng nhập |
| **Giỏ hàng & Đặt hàng** | Mở ngăn kéo giỏ hàng (`CartDrawer`), xem tạm tính | ✅ Có | ✅ Có | [CartDrawer](file:///d:/Holiday/client/src/core/components/common/CartDrawer.tsx) |
| **Giỏ hàng & Đặt hàng** | Đặt hàng / Thanh toán (`COD` hoặc `PayOS`) | ❌ Yêu cầu đăng nhập | ✅ Có | Bấm **"Tiến Hành Thanh Toán"** chuyển sang `/login`, đăng nhập xong tự quay lại mở `CheckoutModal` |
| **Giỏ hàng & Đặt hàng** | Xem kết quả thanh toán PayOS (`/payment/success`, `/payment/cancel`) | ⚠️ Theo luồng redirect | ✅ Có | [PaymentResultPage](file:///d:/Holiday/client/src/features/payment/pages/PaymentResultPage.tsx) tải chi tiết đơn cần đăng nhập |
| **Ưu đãi & Voucher** | Xem danh sách voucher khả dụng / ví voucher cá nhân (`/b2c/promotions`, `OffersModal`) | ❌ Không | ✅ Có | `GET /api/v1/promotions/my-vouchers` yêu cầu đăng nhập; khách thấy lời nhắc + nút **Đăng nhập ngay** |
| **Ưu đãi & Voucher** | Lưu (claim) voucher vào ví & áp dụng mã giảm giá khi đặt hàng | ❌ Không | ✅ Có | `POST /api/v1/promotions/{id}/claim`, `POST /api/v1/promotions/validate` |
| **Đơn hàng & Đổi trả** | Xem danh sách đơn hàng gần đây (`OrderHistoryPopup`) & lịch sử đơn (`/b2c/orders`) | ❌ Không | ✅ Có | `GET /api/v1/orders/my-orders` |
| **Đơn hàng & Đổi trả** | Hủy đơn hàng đang chờ xử lý | ❌ Không | ✅ Có | `POST /api/v1/orders/{id}/cancel` |
| **Đơn hàng & Đổi trả** | Gửi yêu cầu đổi size / hoàn tiền (trong vòng 7 ngày sau giao) & theo dõi trạng thái (`/b2c/returns`) | ❌ Không | ✅ Có | [MyReturnsPage](file:///d:/Holiday/client/src/features/aftersales/pages/MyReturnsPage.tsx), `POST /api/v1/returns` |
| **Yêu thích (Wishlist)** | Lưu / bỏ lưu biến thể sản phẩm yêu thích & xem trang `/b2c/wishlist` | ❌ Không | ✅ Có | [useWishlist](file:///d:/Holiday/client/src/features/wishlist/hooks/useWishlist.ts), [WishlistPage](file:///d:/Holiday/client/src/features/wishlist/pages/WishlistPage.tsx) |
| **Yêu thích (Wishlist)** | Bật cảnh báo có hàng lại (restock) & cảnh báo giảm giá qua web/email | ❌ Không | ✅ Có | `PATCH /api/v1/wishlist/{id}/alerts` |
| **Thông báo & CSKH** | Nhận thông báo realtime (SSE: trạng thái đơn, đổi trả, restock, ưu đãi) | ❌ Không | ✅ Có | [NotificationMenu](file:///d:/Holiday/client/src/core/layout/NotificationMenu.tsx) ẩn hoàn toàn với khách |
| **Thông báo & CSKH** | Chat trực tuyến với nhân viên & bot FAQ qua WebSocket (`ChatWidget`) | ❌ Không | ✅ Có | [ChatWidget](file:///d:/Holiday/client/src/core/components/common/ChatWidget.tsx) yêu cầu đăng nhập |
| **Tài khoản & Bảo mật** | Đăng ký (xác minh OTP email), Đăng nhập (Email/Mật khẩu hoặc Google), Quên/Đặt lại mật khẩu | ✅ Có (tạo/vào phiên) | ✅ Đã xác thực | [authRoutes](file:///d:/Holiday/client/src/features/auth/routes.tsx) |
| **Tài khoản & Bảo mật** | Cập nhật hồ sơ, đổi avatar, đổi mật khẩu (tài khoản `LOCAL`), đăng xuất | ❌ Không | ✅ Có | [ProfileModal](file:///d:/Holiday/client/src/core/components/common/ProfileModal.tsx), [UserMenu](file:///d:/Holiday/client/src/core/components/common/UserMenu.tsx) |

---

## 3. Luồng chuyển đổi từ Khách vãng lai sang Đặt hàng

```text
Khách vãng lai vào / hoặc /b2c
  └─> Xem sản phẩm, lọc, xem bảng size chuẩn, thêm vào giỏ (lưu localStorage)
        └─> Bấm "Tiến Hành Thanh Toán"
              ├─> Chuyển tới /login (kèm state.from = "/b2c?openCheckout=1")
              ├─> Đăng nhập (Email hoặc Google) / Đăng ký + xác minh OTP email
              └─> Tự động quay lại /b2c?openCheckout=1 và mở CheckoutModal với giỏ hàng cũ
```
