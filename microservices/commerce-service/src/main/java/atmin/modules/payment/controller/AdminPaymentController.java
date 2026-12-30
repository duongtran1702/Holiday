package atmin.modules.payment.controller;

import atmin.common.response.ApiResponse;
import atmin.modules.payment.dto.CompleteRefundRequest;
import atmin.modules.payment.entity.Invoice;
import atmin.modules.payment.entity.PaymentAnomaly;
import atmin.modules.payment.entity.PaymentRefund;
import atmin.modules.payment.service.PaymentService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/payments")
@RequiredArgsConstructor
public class AdminPaymentController {

    private final PaymentService paymentService;

    @GetMapping("/invoices")
    @PreAuthorize("hasAuthority('VIEW_PAYMENTS') or hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Page<Invoice>>> getInvoices(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách hóa đơn thành công",
                paymentService.getInvoices(page, size)));
    }

    @GetMapping("/refunds")
    @PreAuthorize("hasAuthority('VIEW_PAYMENTS') or hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Page<PaymentRefund>>> getRefunds(
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách hoàn tiền thành công",
                paymentService.getRefunds(status, page, size)));
    }

    @GetMapping("/anomalies")
    @PreAuthorize("hasAuthority('VIEW_PAYMENTS') or hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Page<PaymentAnomaly>>> getAnomalies(
            @RequestParam(required = false) Boolean resolved,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(ApiResponse.success(
                "Lấy danh sách bất thường thanh toán thành công",
                paymentService.getAnomalies(resolved, page, size)));
    }

    @PatchMapping("/refunds/{id}/complete")
    @PreAuthorize("hasAuthority('UPDATE_PAYMENTS') or hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<PaymentRefund>> completeRefund(
            @PathVariable String id,
            @RequestBody(required = false) CompleteRefundRequest request,
            Authentication authentication) {
        String adminId = authentication != null ? authentication.getName() : "ADMIN";
        String bankRef = request != null ? request.getBankReference() : null;
        return ResponseEntity.ok(ApiResponse.success(
                "Hoàn tất hoàn tiền thành công",
                paymentService.completeRefund(id, bankRef, adminId)));
    }

    @PatchMapping("/anomalies/{id}/resolve")
    @PreAuthorize("hasAuthority('UPDATE_PAYMENTS') or hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<PaymentAnomaly>> resolveAnomaly(
            @PathVariable String id,
            Authentication authentication) {
        String adminId = authentication != null ? authentication.getName() : "ADMIN";
        return ResponseEntity.ok(ApiResponse.success(
                "Đã đánh dấu xử lý bất thường thanh toán",
                paymentService.resolveAnomaly(id, adminId)));
    }
}
