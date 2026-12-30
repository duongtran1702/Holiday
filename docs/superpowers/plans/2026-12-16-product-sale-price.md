# Kế Hoạch Triển Khai Giá Sale & Tỷ Lệ Giảm Giá Sản Phẩm

> **For agentic workers:** Thực hiện theo quy trình Superpowers TDD (`test-driven-development`) và kiểm tra cuối (`verification-before-completion`).

**Goal:** Cho phép Admin thêm/sửa/xóa giá sale cho sản phẩm (giữ nguyên giá gốc `price` khi sale nhiều lần), tự động tính `% giảm giá`, hiển thị giá gốc gạch ngang + giá sale + nhãn `-XX%` ở Client, và tính tiền đơn hàng theo giá sale thực tế.

**Architecture:**
- `catalog_products.price` luôn là giá gốc; thêm cột nullable `sale_price` (`V2__add_product_sale_price.sql`) đồng bộ qua MongoDB CQRS (`ProductCatalogDocument`) và API DTO (`ProductDto`, `CreateProductDto`, `atmin.modules.product.api.ProductDto`).
- Tính giá hiệu lực tập trung qua helper `Product.resolveEffectivePrice()` và tỷ lệ giảm `Product.calculateDiscountPercent()` ở Backend (`OrderServiceImpl` dùng giá hiệu lực khi tạo đơn), đồng thời dùng helper `getProductPricing` dùng chung ở Frontend.

**Tech Stack:** Java 21, Spring Boot 4.2, Flyway, MySQL, MongoDB, React 18, TypeScript, Tailwind CSS.

## Global Constraints
- `price` luôn là giá gốc bất biến khi Admin chỉ thay đổi `salePrice` ở lần sale thứ 2, 3.
- Nếu `salePrice != null`: bắt buộc `salePrice > 0` và `salePrice < price` (nếu sai trả `400 Bad Request`).
- Nếu Admin xóa trống `salePrice` (`null` hoặc rỗng), sản phẩm bán lại theo `price`.
- Không trùng lặp logic hiển thị/tính giá giữa các component Frontend.

## Review Focus
- Sale lần 2, 3 chỉ thay `salePrice`, `price` giữ nguyên.
- Nhập `salePrice >= price` hoặc `salePrice <= 0` bị chặn với thông báo rõ ràng.
- Xóa trắng ô Giá sale trên Admin form gửi `salePrice: null` để hủy sale thay vì giữ giá sale cũ hoặc gửi `NaN`.
- Thanh toán / Đặt hàng (`OrderServiceImpl` + `CartDrawer` + `CheckoutModal`) tính đúng theo `salePrice` khi đang sale.
- Tỷ lệ `% giảm` làm tròn hợp lý và chỉ hiển thị khi `0 < salePrice < price`.

---

### Task 1: Backend Schema, Domain Helper, Mapper, Order Pricing (TDD)
**Files:**
- Create: `microservices/commerce-service/src/main/resources/db/migration/V2__add_product_sale_price.sql`
- Modify: `microservices/common-library/src/main/java/atmin/modules/product/api/ProductDto.java`
- Modify: `microservices/commerce-service/src/main/java/atmin/modules/product/entity/Product.java`
- Modify: `microservices/commerce-service/src/main/java/atmin/modules/product/catalog/document/ProductCatalogDocument.java`
- Modify: `microservices/commerce-service/src/main/java/atmin/modules/product/dto/CreateProductDto.java`
- Modify: `microservices/commerce-service/src/main/java/atmin/modules/product/dto/ProductDto.java`
- Modify: `microservices/commerce-service/src/main/java/atmin/modules/product/mapper/ProductMapper.java`
- Modify: `microservices/commerce-service/src/main/java/atmin/modules/order/service/OrderServiceImpl.java`
- Test: `microservices/commerce-service/src/test/java/atmin/modules/product/service/ProductServiceTest.java`
- Test: `microservices/commerce-service/src/test/java/atmin/modules/order/service/OrderServiceBoundaryTest.java`

### Task 2: Frontend Admin Form, Product List, Client Cards & Detail Modal
**Files:**
- Modify: `client/src/features/products/services/productService.ts`
- Modify: `client/src/features/products/components/ProductFormModal.tsx`
- Modify: `client/src/features/products/pages/AdminProducts.tsx`
- Modify: `client/src/core/components/common/ProductCard.tsx`
- Modify: `client/src/core/components/common/ProductDetailModal.tsx`

### Task 3: Verification Before Completion
- Chạy `.\gradlew.bat :common-library:jar :commerce-service:test`
- Chạy `npm run build` trong `client/`
