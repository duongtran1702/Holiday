package atmin.modules.returns.service;

import atmin.aftersales.client.CommerceClient;
import atmin.aftersales.infrastructure.AesGcmCryptoService;
import atmin.aftersales.infrastructure.AftersalesOutboxPublisher;
import atmin.modules.aftersales.api.ReturnBasisDto;
import atmin.modules.aftersales.api.ReturnBasisDto.OrderLineBasis;
import atmin.modules.order.entity.OrderStatus;
import atmin.modules.order.entity.ShippingStatus;
import atmin.modules.payment.entity.PaymentMethod;
import atmin.modules.returns.dto.CreateReturnRequest;
import atmin.modules.returns.dto.CreateReturnRequest.ReturnLineDto;
import atmin.modules.returns.dto.ReturnResponse;
import atmin.modules.returns.entity.ReturnItem;
import atmin.modules.returns.entity.ReturnReasonCode;
import atmin.modules.returns.entity.ReturnRequest;
import atmin.modules.returns.entity.ReturnStatus;
import atmin.modules.returns.repository.ReturnItemQuotaRepository;
import atmin.modules.returns.repository.ReturnItemRepository;
import atmin.modules.returns.repository.ReturnRequestRepository;
import atmin.common.exception.ResourceNotFoundException;
import feign.FeignException;
import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ReturnServiceTest {

    @Test
    void createReturnEncryptsBankInfoCalculatesProportionalDiscountAndShipping() {
        ReturnRequestRepository reqRepo = mock(ReturnRequestRepository.class);
        ReturnItemRepository itemRepo = mock(ReturnItemRepository.class);
        ReturnItemQuotaRepository quotaRepo = mock(ReturnItemQuotaRepository.class);
        CommerceClient commerceClient = mock(CommerceClient.class);
        AftersalesOutboxPublisher outbox = mock(AftersalesOutboxPublisher.class);
        AesGcmCryptoService crypto = new AesGcmCryptoService("test-aes-gcm-key-value");

        ReturnService service = new ReturnService(reqRepo, itemRepo, quotaRepo, commerceClient, outbox, crypto);

        // Đơn 500k (2 áo x 250k), giảm voucher 100k, phí ship 30k -> tổng trả 430k.
        // Trả 1 áo (250k gross) vì lỗi DEFECTIVE -> discount share = 50k, shipping share = 15k -> hoàn 215k.
        ReturnBasisDto basis = ReturnBasisDto.builder()
                .orderId("ord-1")
                .orderCode(1001L)
                .userId("u-1")
                .orderStatus(OrderStatus.DELIVERED)
                .paymentMethod(PaymentMethod.PAYOS)
                .subtotal(BigDecimal.valueOf(500_000))
                .discountAmount(BigDecimal.valueOf(100_000))
                .shippingFee(BigDecimal.valueOf(30_000))
                .totalAmount(BigDecimal.valueOf(430_000))
                .deliveredAt(LocalDateTime.now().minusDays(2))
                .items(List.of(OrderLineBasis.builder()
                        .orderItemId("oi-1")
                        .productId("p-1")
                        .productName("Polo")
                        .selectedSize("M")
                        .selectedColor("Đen")
                        .unitPrice(BigDecimal.valueOf(250_000))
                        .purchasedQuantity(2)
                        .build()))
                .build();

        when(commerceClient.getReturnBasis("ord-1", "u-1")).thenReturn(basis);
        when(quotaRepo.existsById("oi-1")).thenReturn(true);
        when(quotaRepo.tryReserveReturnQuota("oi-1", 1)).thenReturn(1);
        when(reqRepo.save(any(ReturnRequest.class))).thenAnswer(inv -> {
            ReturnRequest r = inv.getArgument(0);
            r.setId("ret-1");
            return r;
        });
        when(itemRepo.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));

        CreateReturnRequest req = new CreateReturnRequest();
        req.setOrderId("ord-1");
        req.setReasonCode(ReturnReasonCode.DEFECTIVE);
        req.setRefundBankInfo("Techcombank 1900123456");
        ReturnLineDto line = new ReturnLineDto();
        line.setOrderItemId("oi-1");
        line.setQuantity(1);
        req.setItems(List.of(line));

        ReturnResponse res = service.createReturn("u-1", req);

        assertEquals(BigDecimal.valueOf(215_000), res.getRefundAmount());
        assertEquals(BigDecimal.valueOf(50_000), res.getItems().getFirst().getDiscountShare());
        verify(reqRepo).save(argThat(saved ->
                saved.getRefundBankInfo().startsWith("v1:")
                        && !saved.getRefundBankInfo().contains("1900123456")));
        verify(outbox).recordAftersalesEvent(eq("ret-1"), eq("RETURN_REQUESTED"), any());
    }

    @Test
    void createReturnRejectsAfter7DaysWindow() {
        CommerceClient client = mock(CommerceClient.class);
        ReturnService service = new ReturnService(
                mock(ReturnRequestRepository.class), mock(ReturnItemRepository.class),
                mock(ReturnItemQuotaRepository.class), client,
                mock(AftersalesOutboxPublisher.class), new AesGcmCryptoService("k"));

        when(client.getReturnBasis("ord-old", "u-1")).thenReturn(ReturnBasisDto.builder()
                .orderId("ord-old")
                .orderStatus(OrderStatus.DELIVERED)
                .deliveredAt(LocalDateTime.now().minusDays(8))
                .items(List.of())
                .build());

        CreateReturnRequest req = new CreateReturnRequest();
        req.setOrderId("ord-old");
        req.setReasonCode(ReturnReasonCode.SIZE_TOO_SMALL);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.createReturn("u-1", req));
        assertTrue(ex.getMessage().contains("RETURN_WINDOW_EXPIRED"));
    }

    @Test
    void approveEmitsStatusEventAndAuditRecorded() {
        ReturnRequestRepository reqRepo = mock(ReturnRequestRepository.class);
        ReturnItemRepository itemRepo = mock(ReturnItemRepository.class);
        AftersalesOutboxPublisher outbox = mock(AftersalesOutboxPublisher.class);
        ReturnService service = new ReturnService(
                reqRepo, itemRepo, mock(ReturnItemQuotaRepository.class),
                mock(CommerceClient.class), outbox, new AesGcmCryptoService("k"));

        ReturnRequest existing = ReturnRequest.builder()
                .id("ret-99").orderId("ord-9").orderCode(99L).userId("u-9")
                .status(ReturnStatus.REQUESTED).reasonCode(ReturnReasonCode.SIZE_TOO_LARGE)
                .build();
        when(reqRepo.findById("ret-99")).thenReturn(Optional.of(existing));
        when(itemRepo.findByReturnRequestId("ret-99")).thenReturn(List.of());

        ReturnResponse res = service.approve("ret-99", "staff-1");
        assertEquals(ReturnStatus.APPROVED, res.getStatus());
        verify(outbox).recordAftersalesEvent(eq("ret-99"), eq("RETURN_STATUS_CHANGED"), any());
        verify(outbox).recordAuditEvent(eq("staff-1"), eq("RETURN_APPROVED"), eq("RETURN_REQUEST"), eq("ret-99"), anyString());
    }

    @Test
    void createReturnMapsFeignClientErrorsInsteadOfThrowing500() {
        CommerceClient commerceClient = mock(CommerceClient.class);
        ReturnService service = new ReturnService(
                mock(ReturnRequestRepository.class),
                mock(ReturnItemRepository.class),
                mock(ReturnItemQuotaRepository.class),
                commerceClient,
                mock(AftersalesOutboxPublisher.class),
                new AesGcmCryptoService("k"));

        Request dummyReq = Request.create(Request.HttpMethod.GET, "/internal/orders/o1/return-basis", Map.of(), null, StandardCharsets.UTF_8, null);

        Response notFoundResp = Response.builder().status(400).request(dummyReq)
                .body("{\"message\":\"Không tìm thấy đơn hàng: o1\"}", StandardCharsets.UTF_8).build();
        when(commerceClient.getReturnBasis("o1", "u-1")).thenThrow(FeignException.errorStatus("CommerceClient#getReturnBasis", notFoundResp));

        CreateReturnRequest req = new CreateReturnRequest();
        req.setOrderId("o1");
        req.setReasonCode(ReturnReasonCode.SIZE_TOO_SMALL);
        assertThrows(ResourceNotFoundException.class, () -> service.createReturn("u-1", req));

        Response idorResp = Response.builder().status(400).request(dummyReq)
                .body("{\"message\":\"Bạn không có quyền truy cập đơn hàng này\"}", StandardCharsets.UTF_8).build();
        when(commerceClient.getReturnBasis("o2", "u-2")).thenThrow(FeignException.errorStatus("CommerceClient#getReturnBasis", idorResp));

        req.setOrderId("o2");
        assertThrows(AccessDeniedException.class, () -> service.createReturn("u-2", req));

        when(commerceClient.getReturnBasis("o3", "u-3")).thenThrow(
                new RuntimeException("No fallback available.", FeignException.errorStatus("CommerceClient#getReturnBasis", notFoundResp)));
        req.setOrderId("o3");
        assertThrows(ResourceNotFoundException.class, () -> service.createReturn("u-3", req));
    }

    @Test
    void createReturnRejectsUnshippedPaidOrderAndGetMyReturnsAvoidsNPlusOne() {
        ReturnRequestRepository reqRepo = mock(ReturnRequestRepository.class);
        ReturnItemRepository itemRepo = mock(ReturnItemRepository.class);
        CommerceClient commerceClient = mock(CommerceClient.class);
        ReturnService service = new ReturnService(
                reqRepo, itemRepo, mock(ReturnItemQuotaRepository.class),
                commerceClient, mock(AftersalesOutboxPublisher.class), new AesGcmCryptoService("k"));

        when(commerceClient.getReturnBasis("ord-paid", "u-1")).thenReturn(ReturnBasisDto.builder()
                .orderId("ord-paid")
                .orderStatus(OrderStatus.PAID)
                .shippingStatus(ShippingStatus.NOT_SHIPPED)
                .items(List.of())
                .build());

        CreateReturnRequest req = new CreateReturnRequest();
        req.setOrderId("ord-paid");
        req.setReasonCode(ReturnReasonCode.SIZE_TOO_SMALL);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.createReturn("u-1", req));
        assertTrue(ex.getMessage().contains("chưa giao thành công"));

        ReturnRequest r1 = ReturnRequest.builder().id("ret-1").orderCode(101L).userId("u-1")
                .status(ReturnStatus.REQUESTED).reasonCode(ReturnReasonCode.SIZE_TOO_SMALL).build();
        ReturnRequest r2 = ReturnRequest.builder().id("ret-2").orderCode(102L).userId("u-1")
                .status(ReturnStatus.APPROVED).reasonCode(ReturnReasonCode.DEFECTIVE).build();
        org.springframework.data.domain.Pageable pageable = org.springframework.data.domain.PageRequest.of(0, 12);
        when(reqRepo.findByUserIdOrderByCreatedAtDesc("u-1", pageable))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(r1, r2)));
        when(itemRepo.findByReturnRequestIdIn(List.of("ret-1", "ret-2")))
                .thenReturn(List.of(
                        ReturnItem.builder().id("ri-1").returnRequestId("ret-1").productName("Polo").quantity(1).build(),
                        ReturnItem.builder().id("ri-2").returnRequestId("ret-2").productName("Shirt").quantity(2).build()));

        var page = service.getMyReturns("u-1", pageable);
        assertEquals(2, page.getTotalElements());
        assertEquals(1, page.getContent().get(0).getItems().size());
        assertEquals(2, page.getContent().get(1).getItems().getFirst().getQuantity());
        verify(itemRepo, times(1)).findByReturnRequestIdIn(List.of("ret-1", "ret-2"));
        verify(itemRepo, never()).findByReturnRequestId(anyString());
    }
}
