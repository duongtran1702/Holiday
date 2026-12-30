package atmin.modules.promotion.controller;

import atmin.common.response.ApiResponse;
import atmin.modules.promotion.dto.PromotionDTO;
import atmin.modules.promotion.dto.UserVoucherDTO;
import atmin.modules.promotion.service.PromotionService;
import atmin.modules.user.api.UserDto;
import atmin.modules.user.api.UserInternalApi;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/v1/promotions")
@RequiredArgsConstructor
public class UserPromotionController {

    private final PromotionService promotionService;
    private final UserInternalApi userInternalApi;

    @GetMapping("/available")
    public ResponseEntity<List<PromotionDTO>> getAvailablePromotions(Authentication authentication) {
        UserDto user = resolveAuthenticatedUser(authentication);
        return ResponseEntity.ok(promotionService.getAvailablePublicPromotions(user.getId(), user.getRoles()));
    }

    @PostMapping("/{id}/claim")
    public ResponseEntity<UserVoucherDTO> claimPromotion(
            @PathVariable String id,
            Authentication authentication) {
        UserDto user = resolveAuthenticatedUser(authentication);
        return ResponseEntity.ok(promotionService.claimPromotion(id, user.getId(), user.getRoles()));
    }

    @GetMapping("/my-vouchers")
    public ResponseEntity<List<UserVoucherDTO>> getMyVouchers(Authentication authentication) {
        UserDto user = resolveAuthenticatedUser(authentication);
        return ResponseEntity.ok(promotionService.getMyVouchers(user.getId()));
    }

    @DeleteMapping("/my-vouchers/{id}")
    public ResponseEntity<Void> deleteMyVoucher(
            @PathVariable String id,
            Authentication authentication) {
        UserDto user = resolveAuthenticatedUser(authentication);
        promotionService.deleteMyVoucher(user.getId(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/validate")
    public ResponseEntity<ApiResponse<PromotionDTO>> validateCode(
            @RequestParam String code,
            @RequestParam BigDecimal totalAmount,
            Authentication authentication) {
        UserDto user = resolveAuthenticatedUser(authentication);
        return ResponseEntity.ok(ApiResponse.success(
                "Mã giảm giá hợp lệ",
                promotionService.validateVoucher(code, totalAmount, user.getId())
        ));
    }

    private UserDto resolveAuthenticatedUser(Authentication authentication) {
        if (authentication == null || authentication.getName() == null || authentication.getName().isBlank()) {
            throw new AccessDeniedException("Vui lòng đăng nhập để sử dụng chức năng voucher");
        }
        UserDto user = userInternalApi.getUserByEmail(authentication.getName());
        if (user == null || user.getId() == null) {
            throw new AccessDeniedException("Không tìm thấy thông tin người dùng đang đăng nhập");
        }
        return user;
    }
}
