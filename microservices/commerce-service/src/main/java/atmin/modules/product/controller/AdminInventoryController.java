package atmin.modules.product.controller;

import atmin.common.response.ApiResponse;
import atmin.modules.product.api.LowStockVariantDto;
import atmin.modules.product.dto.StockAdjustmentRequest;
import atmin.modules.product.entity.CatalogStockMovement;
import atmin.modules.product.service.InventoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminInventoryController {

    private final InventoryService inventoryService;

    @PatchMapping("/variants/{id}/stock")
    @PreAuthorize("hasAuthority('UPDATE_PRODUCTS') or hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<LowStockVariantDto>> adjustVariantStock(
            @PathVariable String id,
            @RequestBody StockAdjustmentRequest request,
            Authentication authentication) {
        String actor = authentication != null ? authentication.getName() : "ADMIN";
        return ResponseEntity.ok(ApiResponse.success(
                "Cập nhật tồn kho thành công",
                inventoryService.adjustVariantStock(id, request, actor)));
    }

    @GetMapping("/inventory/low-stock")
    @PreAuthorize("hasAuthority('VIEW_PRODUCTS') or hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<List<LowStockVariantDto>>> getLowStockVariants() {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách biến thể sắp hết hàng thành công",
                inventoryService.getLowStockVariants()));
    }

    @GetMapping("/inventory/movements")
    @PreAuthorize("hasAuthority('VIEW_PRODUCTS') or hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Page<CatalogStockMovement>>> getStockMovements(
            @RequestParam(required = false) String variantId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy lịch sử biến động tồn kho thành công",
                inventoryService.getMovements(variantId, page, size)));
    }
}
