package atmin.modules.returns.controller;

import atmin.common.response.ApiResponse;
import atmin.modules.returns.dto.ReturnResponse;
import atmin.modules.returns.entity.ItemCondition;
import atmin.modules.returns.service.ReturnService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/returns")
@RequiredArgsConstructor
public class AdminReturnController {

    private final ReturnService returnService;

    @GetMapping
    @PreAuthorize("hasAuthority('VIEW_RETURNS') or hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Page<ReturnResponse>>> getAllReturns(Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách đổi trả thành công",
                returnService.getAllReturns(pageable)));
    }

    @PatchMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('UPDATE_RETURNS') or hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<ReturnResponse>> approve(@PathVariable String id, Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Đã duyệt yêu cầu đổi trả",
                returnService.approve(id, auth.getName())));
    }

    @PatchMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('UPDATE_RETURNS') or hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<ReturnResponse>> reject(
            @PathVariable String id,
            @RequestParam(defaultValue = "Không đạt điều kiện đổi trả") String reason,
            Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Đã từ chối yêu cầu đổi trả",
                returnService.reject(id, auth.getName(), reason)));
    }

    @PatchMapping("/{id}/receive")
    @PreAuthorize("hasAuthority('UPDATE_RETURNS') or hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<ReturnResponse>> receive(
            @PathVariable String id,
            @RequestParam(defaultValue = "RESELLABLE") ItemCondition condition,
            Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Đã xác nhận nhận hàng trả",
                returnService.markReceived(id, auth.getName(), condition)));
    }
}
