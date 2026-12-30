package atmin.modules.promotion.service;

import atmin.commerce.infrastructure.OutboxService;
import atmin.common.exception.ResourceNotFoundException;
import atmin.modules.notification.api.NotificationInternalApi;
import atmin.modules.promotion.dto.PromotionCreateReq;
import atmin.modules.promotion.dto.PromotionDTO;
import atmin.modules.promotion.dto.UserVoucherDTO;
import atmin.modules.promotion.entity.Promotion;
import atmin.modules.promotion.entity.PromotionUsage;
import atmin.modules.promotion.entity.UserVoucherWallet;
import atmin.modules.promotion.repository.PromotionRepository;
import atmin.modules.promotion.repository.PromotionUsageRepository;
import atmin.modules.promotion.repository.UserVoucherWalletRepository;
import atmin.modules.user.api.UserDto;
import atmin.modules.user.api.UserInternalApi;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class PromotionService {

    private static final Set<String> VALID_TYPES = Set.of("PERCENT", "FIXED");
    private static final Set<String> VALID_TARGET_TYPES = Set.of("ALL", "CUSTOMER", "SPECIFIC_EMAILS");

    private final PromotionRepository promotionRepository;
    private final PromotionUsageRepository promotionUsageRepository;
    private final UserVoucherWalletRepository userVoucherWalletRepository;
    private final UserInternalApi userInternalApi;
    private final NotificationInternalApi notificationInternalApi;
    private final OutboxService outboxService;
    private final TransactionTemplate transactionTemplate;

    public PromotionDTO createPromotion(PromotionCreateReq req, String actorId) {
        String normalizedCode = normalizeCode(req.getCode());
        validatePromotionPayload(req, normalizedCode);

        // Lấy danh sách user trước khi mở transaction DB để không giữ connection khi gọi Feign
        List<UserDto> targetUsers = resolveTargetUsers(req);

        Promotion saved = transactionTemplate.execute(status -> {
            if (promotionRepository.findByCodeAndDeletedAtIsNull(normalizedCode).isPresent()) {
                throw new IllegalArgumentException("Mã khuyến mãi đã tồn tại: " + normalizedCode);
            }

            boolean isPercent = "PERCENT".equalsIgnoreCase(req.getType());
            Promotion promotion = Promotion.builder()
                    .code(normalizedCode)
                    .discountPercentage(isPercent ? req.getDiscountPercentage() : null)
                    .discountAmount(isPercent ? null : req.getDiscountAmount())
                    .maxDiscountAmount(isPercent ? req.getMaxDiscountAmount() : null)
                    .minOrderValue(req.getMinOrderValue())
                    .type(req.getType().trim().toUpperCase(Locale.ROOT))
                    .startDate(req.getStartDate())
                    .expiryDate(req.getExpiryDate())
                    .usageLimit(req.getUsageLimit())
                    .perUserLimit(req.getPerUserLimit())
                    .targetType(req.getTargetType().trim().toUpperCase(Locale.ROOT))
                    .status("ACTIVE")
                    .usedCount(0)
                    .build();

            Promotion persisted = promotionRepository.save(promotion);
            saveWalletsBatch(persisted, targetUsers);
            outboxService.recordAuditEvent(
                    actorId, "CREATE_PROMOTION", "PROMOTION", persisted.getId(),
                    "Tạo mã khuyến mãi " + persisted.getCode());
            return persisted;
        });

        dispatchVoucherNotifications(saved, targetUsers);
        return mapToDto(saved);
    }

    @Transactional(readOnly = true)
    public List<PromotionDTO> getAllPromotions() {
        return promotionRepository.findAll().stream()
                .filter(p -> p.getDeletedAt() == null)
                .map(this::mapToDto)
                .collect(Collectors.toList());
    }

    @Transactional
    public PromotionDTO updatePromotion(String id, PromotionCreateReq req, String actorId) {
        Promotion promotion = promotionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Khuyến mãi không tồn tại"));

        String normalizedCode = normalizeCode(req.getCode());
        validatePromotionPayload(req, normalizedCode);

        if (!promotion.getCode().equalsIgnoreCase(normalizedCode)
                && promotionRepository.findByCodeAndDeletedAtIsNull(normalizedCode).isPresent()) {
            throw new IllegalArgumentException("Mã khuyến mãi đã tồn tại: " + normalizedCode);
        }

        boolean isPercent = "PERCENT".equalsIgnoreCase(req.getType());
        promotion.setCode(normalizedCode);
        promotion.setType(req.getType().trim().toUpperCase(Locale.ROOT));
        promotion.setDiscountPercentage(isPercent ? req.getDiscountPercentage() : null);
        promotion.setDiscountAmount(isPercent ? null : req.getDiscountAmount());
        promotion.setMaxDiscountAmount(isPercent ? req.getMaxDiscountAmount() : null);
        promotion.setMinOrderValue(req.getMinOrderValue());
        promotion.setStartDate(req.getStartDate());
        promotion.setExpiryDate(req.getExpiryDate());
        promotion.setUsageLimit(req.getUsageLimit());
        promotion.setPerUserLimit(req.getPerUserLimit());

        promotion = promotionRepository.save(promotion);
        outboxService.recordAuditEvent(
                actorId, "UPDATE_PROMOTION", "PROMOTION", promotion.getId(),
                "Cập nhật mã khuyến mãi " + promotion.getCode());
        return mapToDto(promotion);
    }

    @Transactional
    public void deletePromotion(String id, String actorId) {
        Promotion promotion = promotionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Khuyến mãi không tồn tại"));
        promotionRepository.delete(promotion);
        outboxService.recordAuditEvent(
                actorId, "DELETE_PROMOTION", "PROMOTION", promotion.getId(),
                "Xóa mã khuyến mãi " + promotion.getCode());
    }

    @Transactional
    public void togglePromotionStatus(String id, String actorId) {
        Promotion promotion = promotionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Khuyến mãi không tồn tại"));
        String nextStatus = "ACTIVE".equals(promotion.getStatus()) ? "INACTIVE" : "ACTIVE";
        promotion.setStatus(nextStatus);
        promotionRepository.save(promotion);
        outboxService.recordAuditEvent(
                actorId, "TOGGLE_PROMOTION_STATUS", "PROMOTION", promotion.getId(),
                "Đổi trạng thái mã " + promotion.getCode() + " sang " + nextStatus);
    }

    @Transactional(readOnly = true)
    public List<PromotionDTO> getAvailablePublicPromotions(String userId, List<String> roles) {
        Set<String> targetTypes = resolveEligiblePublicTargetTypes(roles);
        List<Promotion> candidates = promotionRepository.findActivePublicPromotions(targetTypes, LocalDateTime.now());
        if (candidates.isEmpty()) {
            return List.of();
        }

        Set<String> ownedIds = userVoucherWalletRepository
                .findByUserIdAndDeletedAtIsNullOrderByCreatedAtDesc(userId).stream()
                .map(UserVoucherWallet::getPromotionId)
                .collect(Collectors.toSet());

        List<Promotion> unclaimed = candidates.stream()
                .filter(p -> !ownedIds.contains(p.getId()))
                .toList();
        if (unclaimed.isEmpty()) {
            return List.of();
        }

        List<String> limitedPromoIds = unclaimed.stream()
                .filter(p -> p.getPerUserLimit() != null && p.getPerUserLimit() > 0)
                .map(Promotion::getId)
                .toList();
        Map<String, Long> usageCounts = new HashMap<>();
        if (!limitedPromoIds.isEmpty()) {
            for (Object[] row : promotionUsageRepository.countUsageByUserAndPromotionIds(userId, limitedPromoIds)) {
                usageCounts.put((String) row[0], ((Number) row[1]).longValue());
            }
        }

        return unclaimed.stream()
                .filter(p -> p.getPerUserLimit() == null || p.getPerUserLimit() <= 0
                        || usageCounts.getOrDefault(p.getId(), 0L) < p.getPerUserLimit())
                .map(this::mapToDto)
                .toList();
    }

    @Transactional
    public UserVoucherDTO claimPromotion(String promotionId, String userId, List<String> roles) {
        Promotion promotion = promotionRepository.findById(promotionId)
                .orElseThrow(() -> new ResourceNotFoundException("Khuyến mãi không tồn tại"));

        if (!isPublicTargetEligible(promotion.getTargetType(), roles)) {
            throw new IllegalArgumentException("Voucher này chỉ áp dụng cho đối tượng chỉ định");
        }
        validateEligibility(promotion, promotion.getMinOrderValue(), userId);

        UserVoucherWallet wallet = userVoucherWalletRepository
                .findByUserIdAndPromotionIdAndDeletedAtIsNull(userId, promotion.getId())
                .orElseGet(() -> userVoucherWalletRepository.save(UserVoucherWallet.builder()
                        .userId(userId)
                        .promotionId(promotion.getId())
                        .status("AVAILABLE")
                        .build()));

        return UserVoucherDTO.builder()
                .id(wallet.getId())
                .promotion(mapToDto(promotion))
                .status(wallet.getStatus())
                .createdAt(wallet.getCreatedAt())
                .build();
    }

    @Transactional(readOnly = true)
    public List<UserVoucherDTO> getMyVouchers(String userId) {
        List<UserVoucherWallet> wallets = userVoucherWalletRepository
                .findByUserIdAndDeletedAtIsNullOrderByCreatedAtDesc(userId);
        if (wallets.isEmpty()) {
            return List.of();
        }
        List<String> promoIds = wallets.stream()
                .map(UserVoucherWallet::getPromotionId)
                .distinct()
                .toList();
        Map<String, Promotion> promoMap = promotionRepository.findAllById(promoIds).stream()
                .filter(p -> p.getDeletedAt() == null)
                .collect(Collectors.toMap(Promotion::getId, Function.identity(), (a, b) -> a));

        List<UserVoucherDTO> result = new ArrayList<>();
        for (UserVoucherWallet wallet : wallets) {
            Promotion p = promoMap.get(wallet.getPromotionId());
            if (p == null) {
                continue;
            }
            result.add(UserVoucherDTO.builder()
                    .id(wallet.getId())
                    .promotion(mapToDto(p))
                    .status(wallet.getStatus())
                    .createdAt(wallet.getCreatedAt())
                    .build());
        }
        return result;
    }

    @Transactional
    public void deleteMyVoucher(String userId, String voucherId) {
        UserVoucherWallet wallet = userVoucherWalletRepository.findById(voucherId)
                .orElseThrow(() -> new ResourceNotFoundException("Không tìm thấy voucher"));
        if (!wallet.getUserId().equals(userId)) {
            throw new AccessDeniedException("Bạn không có quyền xoá voucher này");
        }
        userVoucherWalletRepository.delete(wallet);
    }

    @Transactional(readOnly = true)
    public PromotionDTO validateVoucher(String code, BigDecimal totalAmount, String userId) {
        String normalizedCode = normalizeCode(code);
        Promotion promotion = promotionRepository.findByCodeAndDeletedAtIsNull(normalizedCode)
                .orElseThrow(() -> new IllegalArgumentException("Mã giảm giá không tồn tại hoặc đã hết hạn"));

        validateEligibility(promotion, totalAmount, userId);

        UserVoucherWallet wallet = userVoucherWalletRepository
                .findByUserIdAndPromotionIdAndDeletedAtIsNull(userId, promotion.getId())
                .orElse(null);

        if (wallet == null) {
            if (!isPublicEligibleForUserId(promotion, userId)) {
                throw new IllegalArgumentException("Bạn không sở hữu mã giảm giá này");
            }
        } else if (!"AVAILABLE".equals(wallet.getStatus())) {
            throw new IllegalArgumentException("Mã giảm giá này đã được sử dụng hoặc đã hết hạn");
        }
        return mapToDto(promotion);
    }

    @Transactional
    public BigDecimal applyVoucherForOrder(String code, BigDecimal subtotal, String userId, String orderId) {
        String normalizedCode = normalizeCode(code);
        Promotion promotion = promotionRepository.findByCodeForUpdate(normalizedCode)
                .orElseThrow(() -> new IllegalArgumentException("Mã giảm giá không tồn tại"));

        UserVoucherWallet wallet = userVoucherWalletRepository
                .findOwnedVoucherForUpdate(userId, promotion.getId())
                .orElse(null);

        if (wallet == null) {
            if (!isPublicEligibleForUserId(promotion, userId)) {
                throw new IllegalArgumentException("Bạn không sở hữu mã giảm giá này");
            }
            wallet = UserVoucherWallet.builder()
                    .userId(userId)
                    .promotionId(promotion.getId())
                    .status("AVAILABLE")
                    .build();
        } else if (!"AVAILABLE".equals(wallet.getStatus())) {
            throw new IllegalArgumentException("Mã giảm giá này đã được sử dụng hoặc đã hết hạn");
        }

        long usedByUser = validateEligibility(promotion, subtotal, userId);

        BigDecimal discount = calculateDiscount(promotion, subtotal);
        boolean exhaustedForUser = promotion.getPerUserLimit() != null
                && promotion.getPerUserLimit() > 0
                && (usedByUser + 1) >= promotion.getPerUserLimit();
        wallet.setStatus(exhaustedForUser ? "USED" : "AVAILABLE");
        userVoucherWalletRepository.save(wallet);

        promotion.setUsedCount((promotion.getUsedCount() != null ? promotion.getUsedCount() : 0) + 1);
        promotionRepository.save(promotion);

        promotionUsageRepository.save(PromotionUsage.builder()
                .promotionId(promotion.getId())
                .userId(userId)
                .orderId(orderId)
                .build());
        return discount;
    }

    @Transactional
    public void releaseVoucherForOrder(String orderId, String voucherCode, String userId) {
        if (voucherCode == null || voucherCode.isBlank() || orderId == null) {
            return;
        }
        List<PromotionUsage> usages = promotionUsageRepository.findByOrderId(orderId);
        if (usages.isEmpty()) {
            return;
        }
        promotionUsageRepository.deleteByOrderId(orderId);

        String normalizedCode = normalizeCode(voucherCode);
        promotionRepository.findByCodeForUpdate(normalizedCode).ifPresent(promotion -> {
            if (promotion.getUsedCount() != null && promotion.getUsedCount() > 0) {
                promotion.setUsedCount(promotion.getUsedCount() - 1);
                promotionRepository.save(promotion);
            }
            long remaining = promotionUsageRepository.countByPromotionIdAndUserId(promotion.getId(), userId);
            boolean canStillUse = promotion.getPerUserLimit() == null
                    || promotion.getPerUserLimit() <= 0
                    || remaining < promotion.getPerUserLimit();
            if (canStillUse) {
                userVoucherWalletRepository.findOwnedVoucherForUpdate(userId, promotion.getId()).ifPresent(wallet -> {
                    if ("USED".equals(wallet.getStatus())) {
                        wallet.setStatus("AVAILABLE");
                        userVoucherWalletRepository.save(wallet);
                    }
                });
            }
        });
    }

    private void validatePromotionPayload(PromotionCreateReq req, String normalizedCode) {
        if (normalizedCode.isBlank()) {
            throw new IllegalArgumentException("Mã khuyến mãi không được để trống");
        }
        String type = req.getType() != null ? req.getType().trim().toUpperCase(Locale.ROOT) : "";
        if (!VALID_TYPES.contains(type)) {
            throw new IllegalArgumentException("Loại khuyến mãi không hợp lệ (chỉ hỗ trợ PERCENT hoặc FIXED)");
        }
        String targetType = req.getTargetType() != null ? req.getTargetType().trim().toUpperCase(Locale.ROOT) : "";
        if (!VALID_TARGET_TYPES.contains(targetType)) {
            throw new IllegalArgumentException("Đối tượng áp dụng không hợp lệ");
        }
        if (req.getMinOrderValue() == null || req.getMinOrderValue().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Giá trị đơn tối thiểu không được âm");
        }
        if ("PERCENT".equals(type)) {
            if (req.getDiscountPercentage() == null || req.getDiscountPercentage() <= 0 || req.getDiscountPercentage() > 100) {
                throw new IllegalArgumentException("Phần trăm giảm phải trong khoảng 0 - 100%");
            }
            if (req.getMaxDiscountAmount() != null && req.getMaxDiscountAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Mức giảm tối đa phải lớn hơn 0");
            }
        } else if (req.getDiscountAmount() == null || req.getDiscountAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Số tiền giảm phải lớn hơn 0");
        }
        if (req.getStartDate() != null && req.getExpiryDate() != null
                && !req.getStartDate().isBefore(req.getExpiryDate())) {
            throw new IllegalArgumentException("Ngày bắt đầu phải trước ngày hết hạn");
        }
    }

    private long validateEligibility(Promotion promotion, BigDecimal subtotal, String userId) {
        LocalDateTime now = LocalDateTime.now();
        if (!"ACTIVE".equals(promotion.getStatus())) {
            throw new IllegalArgumentException("Mã giảm giá không còn hoạt động");
        }
        if (promotion.getStartDate() != null && promotion.getStartDate().isAfter(now)) {
            throw new IllegalArgumentException("Mã giảm giá chưa đến thời gian áp dụng");
        }
        if (promotion.getExpiryDate() != null && promotion.getExpiryDate().isBefore(now)) {
            throw new IllegalArgumentException("Mã giảm giá đã hết hạn");
        }
        if (promotion.getUsageLimit() != null && promotion.getUsedCount() >= promotion.getUsageLimit()) {
            throw new IllegalArgumentException("Mã giảm giá đã hết lượt sử dụng");
        }
        if (subtotal.compareTo(promotion.getMinOrderValue()) < 0) {
            throw new IllegalArgumentException("Đơn hàng chưa đạt giá trị tối thiểu để áp dụng mã này");
        }
        long usedByUser = 0L;
        if (promotion.getPerUserLimit() != null && promotion.getPerUserLimit() > 0) {
            usedByUser = promotionUsageRepository.countByPromotionIdAndUserId(promotion.getId(), userId);
            if (usedByUser >= promotion.getPerUserLimit()) {
                throw new IllegalArgumentException("Bạn đã đạt giới hạn số lần sử dụng mã giảm giá này");
            }
        }
        return usedByUser;
    }

    private BigDecimal calculateDiscount(Promotion promotion, BigDecimal subtotal) {
        BigDecimal discount = BigDecimal.ZERO;
        if (promotion.getDiscountAmount() != null && promotion.getDiscountAmount().compareTo(BigDecimal.ZERO) > 0) {
            discount = promotion.getDiscountAmount();
        } else if (promotion.getDiscountPercentage() != null && promotion.getDiscountPercentage() > 0) {
            discount = subtotal.multiply(BigDecimal.valueOf(promotion.getDiscountPercentage()))
                    .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
            if (promotion.getMaxDiscountAmount() != null
                    && promotion.getMaxDiscountAmount().compareTo(BigDecimal.ZERO) > 0
                    && discount.compareTo(promotion.getMaxDiscountAmount()) > 0) {
                discount = promotion.getMaxDiscountAmount();
            }
        }
        if (discount.compareTo(subtotal) > 0) {
            discount = subtotal;
        }
        return discount.max(BigDecimal.ZERO);
    }

    private List<UserDto> resolveTargetUsers(PromotionCreateReq req) {
        String targetType = req.getTargetType() != null ? req.getTargetType().trim().toUpperCase(Locale.ROOT) : "ALL";
        try {
            List<UserDto> allUsers = userInternalApi.getAllUsers();
            if (allUsers == null || allUsers.isEmpty()) {
                return List.of();
            }
            if ("SPECIFIC_EMAILS".equals(targetType) && req.getSpecificEmails() != null) {
                Set<String> emailSet = Arrays.stream(req.getSpecificEmails().split(","))
                        .map(s -> s.trim().toLowerCase(Locale.ROOT))
                        .filter(s -> !s.isEmpty())
                        .collect(Collectors.toSet());
                return allUsers.stream()
                        .filter(u -> u.getEmail() != null && emailSet.contains(u.getEmail().toLowerCase(Locale.ROOT)))
                        .toList();
            }
            if ("CUSTOMER".equals(targetType)) {
                return allUsers.stream()
                        .filter(u -> u.getRoles() != null && u.getRoles().contains("CUSTOMER"))
                        .toList();
            }
            return allUsers;
        } catch (Exception e) {
            log.warn("Không thể lấy danh sách người dùng từ identity-service: {}", e.getMessage());
            return List.of();
        }
    }

    private void saveWalletsBatch(Promotion promotion, List<UserDto> targetUsers) {
        if (targetUsers == null || targetUsers.isEmpty()) {
            return;
        }
        List<String> targetUserIds = targetUsers.stream().map(UserDto::getId).toList();
        Set<String> existingSet = new HashSet<>(
                userVoucherWalletRepository.findExistingUserIdsByPromotionIdAndUserIds(promotion.getId(), targetUserIds));
        List<UserVoucherWallet> walletsToSave = targetUsers.stream()
                .filter(u -> !existingSet.contains(u.getId()))
                .map(u -> UserVoucherWallet.builder()
                        .userId(u.getId())
                        .promotionId(promotion.getId())
                        .status("AVAILABLE")
                        .build())
                .toList();
        if (!walletsToSave.isEmpty()) {
            userVoucherWalletRepository.saveAll(walletsToSave);
        }
    }

    private void dispatchVoucherNotifications(Promotion promotion, List<UserDto> targetUsers) {
        if (promotion == null || targetUsers == null || targetUsers.isEmpty()) {
            return;
        }
        for (UserDto user : targetUsers) {
            String role = (user.getRoles() != null && !user.getRoles().isEmpty()) ? user.getRoles().get(0) : "CUSTOMER";
            try {
                notificationInternalApi.createNotification(
                        "promotion",
                        "Promotion",
                        promotion.getId(),
                        "\uD83C\uDF89 Bạn nhận được Voucher mới: " + promotion.getCode(),
                        "Voucher giảm giá vừa được thêm vào ví của bạn. Kiểm tra ngay!",
                        "INFO",
                        role,
                        user.getId(),
                        "/promotions",
                        null
                );
            } catch (Exception ex) {
                log.warn("Không thể gửi thông báo cho user {}: {}", user.getId(), ex.getMessage());
            }
        }
    }

    private Set<String> resolveEligiblePublicTargetTypes(List<String> roles) {
        Set<String> targetTypes = new HashSet<>();
        targetTypes.add("ALL");
        if (roles != null && roles.contains("CUSTOMER")) {
            targetTypes.add("CUSTOMER");
        }
        return targetTypes;
    }

    private boolean isPublicTargetEligible(String targetType, List<String> roles) {
        if ("ALL".equalsIgnoreCase(targetType)) {
            return true;
        }
        return "CUSTOMER".equalsIgnoreCase(targetType) && roles != null && roles.contains("CUSTOMER");
    }

    private boolean isPublicEligibleForUserId(Promotion promotion, String userId) {
        if ("ALL".equalsIgnoreCase(promotion.getTargetType())) {
            return true;
        }
        if ("CUSTOMER".equalsIgnoreCase(promotion.getTargetType())) {
            try {
                UserDto user = userInternalApi.getUserById(userId);
                return user != null && user.getRoles() != null && user.getRoles().contains("CUSTOMER");
            } catch (Exception e) {
                log.warn("Không thể kiểm tra role khách hàng {}: {}", userId, e.getMessage());
                return false;
            }
        }
        return false;
    }

    private String normalizeCode(String code) {
        return code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
    }

    private PromotionDTO mapToDto(Promotion promotion) {
        return PromotionDTO.builder()
                .id(promotion.getId())
                .code(promotion.getCode())
                .discountPercentage(promotion.getDiscountPercentage())
                .discountAmount(promotion.getDiscountAmount())
                .maxDiscountAmount(promotion.getMaxDiscountAmount())
                .minOrderValue(promotion.getMinOrderValue())
                .type(promotion.getType())
                .startDate(promotion.getStartDate())
                .expiryDate(promotion.getExpiryDate())
                .usageLimit(promotion.getUsageLimit())
                .usedCount(promotion.getUsedCount())
                .perUserLimit(promotion.getPerUserLimit())
                .targetType(promotion.getTargetType())
                .status(promotion.getStatus())
                .build();
    }
}
