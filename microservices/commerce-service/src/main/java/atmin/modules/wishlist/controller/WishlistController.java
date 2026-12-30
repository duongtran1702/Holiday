package atmin.modules.wishlist.controller;

import atmin.common.response.ApiResponse;
import atmin.modules.wishlist.dto.WishlistAlertToggleRequest;
import atmin.modules.wishlist.dto.WishlistItemResponse;
import atmin.modules.wishlist.dto.WishlistUpsertRequest;
import atmin.modules.wishlist.service.WishlistService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/wishlist")
@RequiredArgsConstructor
public class WishlistController {

    private final WishlistService wishlistService;

    @GetMapping
    public ResponseEntity<ApiResponse<List<WishlistItemResponse>>> getMyWishlist(Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách yêu thích thành công",
                wishlistService.getMyWishlist(authentication.getName())));
    }

    @GetMapping("/count")
    public ResponseEntity<ApiResponse<Map<String, Long>>> getWishlistCount(Authentication authentication) {
        long count = wishlistService.getMyWishlistCount(authentication.getName());
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy số lượng yêu thích thành công",
                Map.of("count", count)));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<WishlistItemResponse>> upsertItem(
            @Valid @RequestBody WishlistUpsertRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.success(
                "Đã lưu vào danh sách yêu thích",
                wishlistService.upsertItem(authentication.getName(), request)));
    }

    @PatchMapping("/{id}/alerts")
    public ResponseEntity<ApiResponse<WishlistItemResponse>> updateAlerts(
            @PathVariable String id,
            @RequestBody WishlistAlertToggleRequest request,
            Authentication authentication) {
        return ResponseEntity.ok(ApiResponse.success(
                "Đã cập nhật cài đặt thông báo",
                wishlistService.updateAlerts(authentication.getName(), id, request)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> removeItem(
            @PathVariable String id,
            Authentication authentication) {
        wishlistService.removeItem(authentication.getName(), id);
        return ResponseEntity.ok(ApiResponse.success("Đã xóa khỏi danh sách yêu thích", null));
    }
}
