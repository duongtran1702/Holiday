package atmin.modules.returns.service;

import atmin.aftersales.client.CommerceClient;
import atmin.aftersales.infrastructure.AesGcmCryptoService;
import atmin.aftersales.infrastructure.AftersalesOutboxPublisher;
import atmin.common.exception.ResourceNotFoundException;
import atmin.common.event.AftersalesEvents.ReturnReceivedEvent;
import atmin.common.event.AftersalesEvents.ReturnRequestedEvent;
import atmin.common.event.AftersalesEvents.ReturnStatusChangedEvent;
import atmin.common.event.AftersalesEvents.ReturnedLineItem;
import atmin.modules.aftersales.api.ReturnBasisDto;
import atmin.modules.aftersales.api.ReturnBasisDto.OrderLineBasis;
import atmin.modules.order.entity.OrderStatus;
import atmin.modules.order.entity.ShippingStatus;
import atmin.modules.returns.dto.CreateReturnRequest;
import atmin.modules.returns.dto.ReturnResponse;
import atmin.modules.returns.entity.ItemCondition;
import atmin.modules.returns.entity.ReturnItem;
import atmin.modules.returns.entity.ReturnItemQuota;
import atmin.modules.returns.entity.ReturnReasonCode;
import atmin.modules.returns.entity.ReturnRequest;
import atmin.modules.returns.entity.ReturnStatus;
import atmin.modules.returns.repository.ReturnItemQuotaRepository;
import atmin.modules.returns.repository.ReturnItemRepository;
import atmin.modules.returns.repository.ReturnRequestRepository;
import atmin.shared.client.aftersales.ReturnStatsDto;
import feign.FeignException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class ReturnService {

    private static final int RETURN_WINDOW_DAYS = 7;
    private static final Set<ReturnReasonCode> SELLER_FAULT_REASONS = EnumSet.of(
            ReturnReasonCode.DEFECTIVE, ReturnReasonCode.WRONG_ITEM, ReturnReasonCode.NOT_AS_DESCRIBED);

    private final ReturnRequestRepository returnRequestRepository;
    private final ReturnItemRepository returnItemRepository;
    private final ReturnItemQuotaRepository quotaRepository;
    private final CommerceClient commerceClient;
    private final AftersalesOutboxPublisher outboxPublisher;
    private final AesGcmCryptoService cryptoService;

    @Transactional
    public ReturnResponse createReturn(String userId, CreateReturnRequest request) {
        ReturnBasisDto basis = fetchReturnBasis(request.getOrderId(), userId);
        if (basis == null) {
            throw new IllegalStateException("SERVICE_UNAVAILABLE: Không thể kết nối dịch vụ đơn hàng");
        }
        boolean delivered = basis.getOrderStatus() == OrderStatus.DELIVERED
                || basis.getOrderStatus() == OrderStatus.COMPLETED
                || basis.getShippingStatus() == ShippingStatus.DELIVERED;
        if (!delivered) {
            throw new IllegalArgumentException(
                    basis.getOrderStatus() == OrderStatus.PAID
                            ? "Đơn hàng đã thanh toán nhưng chưa giao thành công; vui lòng hủy đơn hoặc liên hệ hỗ trợ hoàn tiền"
                            : "Chỉ hỗ trợ đổi trả với đơn hàng đã giao hoặc đã hoàn tất");
        }
        if (basis.getDeliveredAt() != null
                && basis.getDeliveredAt().plusDays(RETURN_WINDOW_DAYS).isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException("RETURN_WINDOW_EXPIRED: Đã quá thời hạn đổi trả " + RETURN_WINDOW_DAYS + " ngày");
        }

        Map<String, OrderLineBasis> basisMap = basis.getItems().stream()
                .collect(Collectors.toMap(OrderLineBasis::getOrderItemId, i -> i));

        // Gộp trùng orderItemId nếu client gửi nhiều dòng cùng sản phẩm trong đơn
        Map<String, Integer> requestedQuantities = new LinkedHashMap<>();
        if (request.getItems() != null) {
            for (CreateReturnRequest.ReturnLineDto line : request.getItems()) {
                if (line.getOrderItemId() == null || line.getQuantity() == null || line.getQuantity() <= 0) {
                    throw new IllegalArgumentException("Số lượng sản phẩm đổi trả phải lớn hơn 0");
                }
                requestedQuantities.merge(line.getOrderItemId(), line.getQuantity(), Integer::sum);
            }
        }
        if (requestedQuantities.isEmpty()) {
            throw new IllegalArgumentException("Vui lòng chọn ít nhất 1 sản phẩm để đổi trả");
        }

        BigDecimal orderSubtotal = resolveOrderSubtotal(basis);
        BigDecimal orderDiscount = basis.getDiscountAmount() != null
                ? basis.getDiscountAmount().max(BigDecimal.ZERO)
                : BigDecimal.ZERO;
        BigDecimal orderShipping = basis.getShippingFee() != null
                ? basis.getShippingFee().max(BigDecimal.ZERO)
                : BigDecimal.ZERO;

        BigDecimal returnedGross = BigDecimal.ZERO;
        BigDecimal totalRefund = BigDecimal.ZERO;
        List<ReturnItem> itemsToSave = new ArrayList<>();

        for (Map.Entry<String, Integer> entry : requestedQuantities.entrySet()) {
            String orderItemId = entry.getKey();
            int qty = entry.getValue();
            OrderLineBasis orig = basisMap.get(orderItemId);
            if (orig == null) {
                throw new IllegalArgumentException("Sản phẩm không thuộc đơn hàng này: " + orderItemId);
            }
            if (!quotaRepository.existsById(orig.getOrderItemId())) {
                quotaRepository.saveAndFlush(ReturnItemQuota.builder()
                        .orderItemId(orig.getOrderItemId())
                        .purchasedQuantity(orig.getPurchasedQuantity())
                        .returnedQuantity(0)
                        .build());
            }
            int updated = quotaRepository.tryReserveReturnQuota(orig.getOrderItemId(), qty);
            if (updated == 0) {
                throw new IllegalArgumentException("RETURN_QUANTITY_EXCEEDED: Số lượng trả vượt quá số lượng đã mua");
            }

            BigDecimal unitPrice = orig.getUnitPrice() != null ? orig.getUnitPrice() : BigDecimal.ZERO;
            BigDecimal lineGross = unitPrice.multiply(BigDecimal.valueOf(qty));
            BigDecimal discountShare = calculateProportionalShare(lineGross, orderSubtotal, orderDiscount);
            BigDecimal lineNet = lineGross.subtract(discountShare).max(BigDecimal.ZERO);

            returnedGross = returnedGross.add(lineGross);
            totalRefund = totalRefund.add(lineNet);

            itemsToSave.add(ReturnItem.builder()
                    .orderItemId(orig.getOrderItemId())
                    .productId(orig.getProductId())
                    .productName(orig.getProductName())
                    .imageUrl(orig.getImageUrl())
                    .selectedSize(orig.getSelectedSize())
                    .selectedColor(orig.getSelectedColor())
                    .unitPrice(unitPrice)
                    .discountShare(discountShare)
                    .quantity(qty)
                    .build());
        }

        if (SELLER_FAULT_REASONS.contains(request.getReasonCode()) && orderShipping.compareTo(BigDecimal.ZERO) > 0) {
            totalRefund = totalRefund.add(calculateProportionalShare(returnedGross, orderSubtotal, orderShipping));
        }
        if (basis.getTotalAmount() != null
                && basis.getTotalAmount().compareTo(BigDecimal.ZERO) > 0
                && totalRefund.compareTo(basis.getTotalAmount()) > 0) {
            totalRefund = basis.getTotalAmount();
        }
        totalRefund = totalRefund.max(BigDecimal.ZERO);

        String encryptedBankInfo = cryptoService.encrypt(request.getRefundBankInfo());
        ReturnRequest savedReq = returnRequestRepository.save(ReturnRequest.builder()
                .orderId(basis.getOrderId())
                .orderCode(basis.getOrderCode())
                .userId(userId)
                .status(ReturnStatus.REQUESTED)
                .resolution(request.getResolution() != null && !request.getResolution().isBlank()
                        ? request.getResolution().trim().toUpperCase()
                        : "REFUND")
                .reasonCode(request.getReasonCode())
                .note(request.getNote())
                .refundAmount(totalRefund)
                .refundBankInfo(encryptedBankInfo)
                .photoUrls(request.getPhotoUrls() != null ? request.getPhotoUrls() : new ArrayList<>())
                .build());

        for (ReturnItem item : itemsToSave) {
            item.setReturnRequestId(savedReq.getId());
        }
        List<ReturnItem> savedItems = returnItemRepository.saveAll(itemsToSave);

        outboxPublisher.recordAftersalesEvent(savedReq.getId(), "RETURN_REQUESTED",
                new ReturnRequestedEvent(savedReq.getId(), savedReq.getOrderId(), userId, savedReq.getReasonCode().name()));

        return toResponse(savedReq, savedItems);
    }

    @Transactional(readOnly = true)
    public Page<ReturnResponse> getMyReturns(String userId, Pageable pageable) {
        return buildPagedResponses(returnRequestRepository.findByUserIdOrderByCreatedAtDesc(userId, pageable));
    }

    @Transactional(readOnly = true)
    public Page<ReturnResponse> getAllReturns(Pageable pageable) {
        return buildPagedResponses(returnRequestRepository.findAllByOrderByCreatedAtDesc(pageable));
    }

    @Transactional
    public ReturnResponse approve(String id, String staffId) {
        ReturnRequest req = findOrThrow(id);
        if (req.getStatus() != ReturnStatus.REQUESTED) {
            throw new IllegalStateException("Chỉ có thể duyệt yêu cầu ở trạng thái REQUESTED");
        }
        req.setStatus(ReturnStatus.APPROVED);
        req.setHandledBy(staffId);
        returnRequestRepository.save(req);

        outboxPublisher.recordAftersalesEvent(req.getId(), "RETURN_STATUS_CHANGED",
                new ReturnStatusChangedEvent(req.getId(), req.getOrderId(), req.getUserId(), "REQUESTED", "APPROVED"));
        outboxPublisher.recordAuditEvent(staffId, "RETURN_APPROVED", "RETURN_REQUEST", req.getId(),
                "Duyệt yêu cầu đổi trả cho đơn hàng #" + req.getOrderCode());
        return toResponse(req, returnItemRepository.findByReturnRequestId(req.getId()));
    }

    @Transactional
    public ReturnResponse reject(String id, String staffId, String reason) {
        ReturnRequest req = findOrThrow(id);
        if (req.getStatus() != ReturnStatus.REQUESTED) {
            throw new IllegalStateException("Chỉ có thể từ chối yêu cầu ở trạng thái REQUESTED");
        }
        req.setStatus(ReturnStatus.REJECTED);
        req.setHandledBy(staffId);
        req.setRejectionReason(reason);
        returnRequestRepository.save(req);

        List<ReturnItem> items = returnItemRepository.findByReturnRequestId(req.getId());
        for (ReturnItem item : items) {
            quotaRepository.releaseReturnQuota(item.getOrderItemId(), item.getQuantity());
        }

        outboxPublisher.recordAftersalesEvent(req.getId(), "RETURN_STATUS_CHANGED",
                new ReturnStatusChangedEvent(req.getId(), req.getOrderId(), req.getUserId(), "REQUESTED", "REJECTED"));
        outboxPublisher.recordAuditEvent(staffId, "RETURN_REJECTED", "RETURN_REQUEST", req.getId(),
                "Từ chối yêu cầu đổi trả đơn hàng #" + req.getOrderCode() + ": " + reason);
        return toResponse(req, items);
    }

    @Transactional
    public ReturnResponse markReceived(String id, String staffId, ItemCondition condition) {
        ReturnRequest req = findOrThrow(id);
        if (req.getStatus() != ReturnStatus.APPROVED) {
            throw new IllegalStateException("Chỉ xác nhận nhận hàng khi yêu cầu đang ở trạng thái APPROVED");
        }
        req.setStatus(ReturnStatus.RECEIVED);
        req.setHandledBy(staffId);
        returnRequestRepository.save(req);

        List<ReturnItem> items = returnItemRepository.findByReturnRequestId(req.getId());
        ItemCondition finalCondition = condition != null ? condition : ItemCondition.RESELLABLE;
        for (ReturnItem item : items) {
            item.setCondition(finalCondition);
        }
        returnItemRepository.saveAll(items);

        List<ReturnedLineItem> eventItems = items.stream()
                .map(i -> new ReturnedLineItem(
                        i.getProductId(),
                        i.getSelectedSize() + "-" + i.getSelectedColor(),
                        i.getQuantity(),
                        finalCondition.name()))
                .toList();

        outboxPublisher.recordAftersalesEvent(req.getId(), "RETURN_RECEIVED",
                new ReturnReceivedEvent(req.getId(), req.getOrderId(), req.getUserId(),
                        req.getReasonCode().name(), req.getRefundAmount(), eventItems));
        outboxPublisher.recordAuditEvent(staffId, "RETURN_RECEIVED", "RETURN_REQUEST", req.getId(),
                "Xác nhận đã nhận hàng trả đơn #" + req.getOrderCode() + " (" + finalCondition + ")");

        return toResponse(req, items);
    }

    @Transactional
    public void markRefundedFromEvent(String returnRequestId) {
        returnRequestRepository.findById(returnRequestId).ifPresent(req -> {
            if (req.getStatus() == ReturnStatus.RECEIVED) {
                req.setStatus(ReturnStatus.REFUNDED);
                returnRequestRepository.save(req);
                outboxPublisher.recordAftersalesEvent(req.getId(), "RETURN_STATUS_CHANGED",
                        new ReturnStatusChangedEvent(req.getId(), req.getOrderId(), req.getUserId(), "RECEIVED", "REFUNDED"));
            }
        });
    }

    @Transactional(readOnly = true)
    public List<String> findOrderIdsWithOpenReturns(List<String> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) return List.of();
        return returnRequestRepository.findByOrderIdInAndStatusIn(
                        orderIds, List.of(ReturnStatus.REQUESTED, ReturnStatus.APPROVED, ReturnStatus.RECEIVED))
                .stream()
                .map(ReturnRequest::getOrderId)
                .distinct()
                .toList();
    }

    @Transactional(readOnly = true)
    public ReturnStatsDto getAggregateReturnStats() {
        long pending = returnRequestRepository.countByStatusIn(
                List.of(ReturnStatus.REQUESTED, ReturnStatus.APPROVED, ReturnStatus.RECEIVED));
        long total = returnRequestRepository.count();
        BigDecimal totalRefunded = returnRequestRepository.sumRefundAmountByStatus(ReturnStatus.REFUNDED);
        return ReturnStatsDto.builder()
                .pendingReturnsCount(pending)
                .totalReturnsCount(total)
                .totalRefundedAmount(totalRefunded != null ? totalRefunded : BigDecimal.ZERO)
                .degraded(false)
                .build();
    }

    @Transactional(readOnly = true)
    public Map<String, Map<String, Long>> getReturnStatsByProduct(String productId, int days) {
        List<Object[]> rows = returnItemRepository.aggregateStatsByProductSince(
                productId, LocalDateTime.now().minusDays(days));
        Map<String, Map<String, Long>> stats = new HashMap<>();
        for (Object[] row : rows) {
            String size = String.valueOf(row[0]);
            String reason = String.valueOf(row[1]);
            Long qty = ((Number) row[2]).longValue();
            stats.computeIfAbsent(size, k -> new HashMap<>()).merge(reason, qty, Long::sum);
        }
        return stats;
    }

    private ReturnBasisDto fetchReturnBasis(String orderId, String userId) {
        try {
            return commerceClient.getReturnBasis(orderId, userId);
        } catch (RuntimeException ex) {
            FeignException fe = unwrapFeignException(ex);
            if (fe == null) {
                throw ex;
            }
            String body = fe.contentUTF8();
            if (fe.status() == 404 || body.contains("Không tìm thấy")) {
                throw new ResourceNotFoundException("Không tìm thấy đơn hàng: " + orderId);
            }
            if (fe.status() == 403 || body.contains("không có quyền")) {
                throw new AccessDeniedException("Bạn không có quyền truy cập đơn hàng này");
            }
            if (fe.status() >= 400 && fe.status() < 500) {
                throw new IllegalArgumentException("Thông tin đơn hàng không hợp lệ cho yêu cầu đổi trả");
            }
            throw new IllegalStateException("SERVICE_UNAVAILABLE: Không thể kết nối dịch vụ đơn hàng");
        }
    }

    private static FeignException unwrapFeignException(Throwable ex) {
        Throwable curr = ex;
        while (curr != null) {
            if (curr instanceof FeignException fe) {
                return fe;
            }
            curr = curr.getCause();
        }
        return null;
    }

    private BigDecimal resolveOrderSubtotal(ReturnBasisDto basis) {
        if (basis.getSubtotal() != null && basis.getSubtotal().compareTo(BigDecimal.ZERO) > 0) {
            return basis.getSubtotal();
        }
        BigDecimal computed = BigDecimal.ZERO;
        if (basis.getItems() != null) {
            for (OrderLineBasis line : basis.getItems()) {
                BigDecimal unit = line.getUnitPrice() != null ? line.getUnitPrice() : BigDecimal.ZERO;
                int qty = line.getPurchasedQuantity() != null ? line.getPurchasedQuantity() : 0;
                computed = computed.add(unit.multiply(BigDecimal.valueOf(qty)));
            }
        }
        return computed;
    }

    private BigDecimal calculateProportionalShare(BigDecimal part, BigDecimal whole, BigDecimal totalPool) {
        if (part.compareTo(BigDecimal.ZERO) <= 0
                || whole.compareTo(BigDecimal.ZERO) <= 0
                || totalPool.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal share = totalPool.multiply(part).divide(whole, 0, RoundingMode.HALF_UP);
        return share.min(part).max(BigDecimal.ZERO);
    }

    private Page<ReturnResponse> buildPagedResponses(Page<ReturnRequest> page) {
        List<String> requestIds = page.getContent().stream().map(ReturnRequest::getId).toList();
        Map<String, List<ReturnItem>> itemsByRequestId = requestIds.isEmpty()
                ? Map.of()
                : returnItemRepository.findByReturnRequestIdIn(requestIds).stream()
                        .collect(Collectors.groupingBy(ReturnItem::getReturnRequestId));
        return page.map(r -> toResponse(r, itemsByRequestId.getOrDefault(r.getId(), List.of())));
    }

    private ReturnResponse toResponse(ReturnRequest req, List<ReturnItem> items) {
        return ReturnResponse.from(req, items, cryptoService.mask(req.getRefundBankInfo()));
    }

    private ReturnRequest findOrThrow(String id) {
        return returnRequestRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Không tìm thấy yêu cầu đổi trả: " + id));
    }
}
