package atmin.modules.returns.controller;

import atmin.common.response.ApiResponse;
import atmin.modules.returns.dto.CreateReturnRequest;
import atmin.modules.returns.dto.ReturnResponse;
import atmin.modules.returns.service.ReturnService;
import atmin.modules.user.api.UserDto;
import atmin.shared.client.user.UserClient;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/returns")
@RequiredArgsConstructor
public class ReturnController {

    private final ReturnService returnService;
    private final UserClient userClient;

    @PostMapping
    public ResponseEntity<ApiResponse<ReturnResponse>> createReturn(
            @Valid @RequestBody CreateReturnRequest request,
            Authentication authentication) {
        String userId = resolveUserId(authentication);
        return ResponseEntity.ok(ApiResponse.created("Tạo yêu cầu đổi trả thành công",
                returnService.createReturn(userId, request)));
    }

    @GetMapping("/my")
    public ResponseEntity<ApiResponse<Page<ReturnResponse>>> getMyReturns(
            Pageable pageable,
            Authentication authentication) {
        String userId = resolveUserId(authentication);
        return ResponseEntity.ok(ApiResponse.success("Lấy danh sách đổi trả thành công",
                returnService.getMyReturns(userId, pageable)));
    }

    private String resolveUserId(Authentication authentication) {
        UserDto user = userClient.getUserByEmail(authentication.getName());
        return user.getId();
    }
}
