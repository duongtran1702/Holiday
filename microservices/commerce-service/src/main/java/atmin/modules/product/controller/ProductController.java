package atmin.modules.product.controller;

import atmin.common.response.ApiResponse;
import atmin.modules.product.dto.CreateProductDto;
import atmin.modules.product.dto.CursorPageResponse;
import atmin.modules.product.dto.ProductDto;
import atmin.modules.product.dto.SizeChartDto;
import atmin.modules.product.service.ProductService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;

    @GetMapping
    public ResponseEntity<ApiResponse<Page<ProductDto>>> getProducts(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        Pageable pageable = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 48));
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách sản phẩm thành công",
                productService.getProducts(search, category, sort, pageable)));
    }

    @GetMapping("/cursor")
    public ResponseEntity<ApiResponse<CursorPageResponse<ProductDto>>> getProductsCursor(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "12") int limit) {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách sản phẩm theo cursor thành công",
                productService.getProductsCursor(search, category, sort, cursor, limit)));
    }

    @GetMapping("/all")
    @PreAuthorize("hasAuthority('VIEW_PRODUCTS') or hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<List<ProductDto>>> getAllProducts() {
        return ResponseEntity.ok(ApiResponse.success("Lấy tất cả sản phẩm thành công", productService.getAllProducts()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ProductDto>> getProductById(@PathVariable String id) {
        return ResponseEntity.ok(ApiResponse.success("Lấy chi tiết sản phẩm thành công", productService.getProductById(id)));
    }

    @GetMapping("/{id}/size-chart")
    public ResponseEntity<ApiResponse<List<SizeChartDto>>> getSizeChart(@PathVariable String id) {
        return ResponseEntity.ok(ApiResponse.success("Lấy bảng kích thước thành công", productService.getSizeCharts(id)));
    }

    @PutMapping("/{id}/size-chart")
    @PreAuthorize("hasAuthority('UPDATE_PRODUCTS') or hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<List<SizeChartDto>>> upsertSizeChart(
            @PathVariable String id,
            @Valid @RequestBody List<SizeChartDto> rows) {
        return ResponseEntity.ok(ApiResponse.success("Cập nhật bảng kích thước thành công", productService.upsertSizeCharts(id, rows)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('CREATE_PRODUCTS') or hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<ProductDto>> createProduct(@RequestBody CreateProductDto dto) {
        return ResponseEntity.ok(ApiResponse.success("Thêm sản phẩm thành công", productService.createProduct(dto)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('UPDATE_PRODUCTS') or hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<ProductDto>> updateProduct(@PathVariable String id, @RequestBody CreateProductDto dto) {
        return ResponseEntity.ok(ApiResponse.success("Cập nhật sản phẩm thành công", productService.updateProduct(id, dto)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('DELETE_PRODUCTS') or hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Void>> deleteProduct(@PathVariable String id) {
        productService.deleteProduct(id);
        return ResponseEntity.ok(ApiResponse.success("Xóa sản phẩm thành công", null));
    }
}
