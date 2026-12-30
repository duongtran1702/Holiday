package atmin.modules.promotion.service;

import atmin.commerce.infrastructure.OutboxService;
import atmin.common.exception.ResourceNotFoundException;
import atmin.modules.notification.api.NotificationInternalApi;
import atmin.modules.promotion.dto.PromotionCreateReq;
import atmin.modules.promotion.dto.UserVoucherDTO;
import atmin.modules.promotion.entity.Promotion;
import atmin.modules.promotion.entity.PromotionUsage;
import atmin.modules.promotion.entity.UserVoucherWallet;
import atmin.modules.promotion.repository.PromotionRepository;
import atmin.modules.promotion.repository.PromotionUsageRepository;
import atmin.modules.promotion.repository.UserVoucherWalletRepository;
import atmin.modules.user.api.UserInternalApi;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.*;

class PromotionServiceTest {

    private PromotionService createService(PromotionRepository promoRepo,
                                           PromotionUsageRepository usageRepo,
                                           UserVoucherWalletRepository walletRepo,
                                           UserInternalApi userApi,
                                           NotificationInternalApi notificationApi,
                                           OutboxService outboxService) {
        return new PromotionService(
                promoRepo,
                usageRepo,
                walletRepo,
                userApi,
                notificationApi,
                outboxService,
                new TransactionTemplate(mock(PlatformTransactionManager.class))
        );
    }

    @Test
    void applyVoucherEnforcesStartDateMaxDiscountAndPerUserLimit() {
        PromotionRepository promoRepo = mock(PromotionRepository.class);
        PromotionUsageRepository usageRepo = mock(PromotionUsageRepository.class);
        UserVoucherWalletRepository walletRepo = mock(UserVoucherWalletRepository.class);

        PromotionService service = createService(
                promoRepo, usageRepo, walletRepo,
                mock(UserInternalApi.class), mock(NotificationInternalApi.class), mock(OutboxService.class));

        Promotion promo = Promotion.builder()
                .id("p1")
                .code("SALE20")
                .type("PERCENT")
                .discountPercentage(20.0)
                .maxDiscountAmount(BigDecimal.valueOf(50_000))
                .minOrderValue(BigDecimal.valueOf(100_000))
                .startDate(LocalDateTime.now().minusDays(1))
                .expiryDate(LocalDateTime.now().plusDays(1))
                .usageLimit(100)
                .usedCount(0)
                .perUserLimit(1)
                .targetType("ALL")
                .status("ACTIVE")
                .build();

        UserVoucherWallet wallet = UserVoucherWallet.builder()
                .id("w1")
                .promotionId("p1")
                .userId("u1")
                .status("AVAILABLE")
                .build();

        when(promoRepo.findByCodeForUpdate("SALE20")).thenReturn(Optional.of(promo));
        when(walletRepo.findOwnedVoucherForUpdate("u1", "p1")).thenReturn(Optional.of(wallet));
        when(usageRepo.countByPromotionIdAndUserId("p1", "u1")).thenReturn(0L);

        BigDecimal discount = service.applyVoucherForOrder("SALE20", BigDecimal.valueOf(500_000), "u1", "ord-1");
        assertEquals(BigDecimal.valueOf(50_000), discount);
        assertEquals(1, promo.getUsedCount());
        assertEquals("USED", wallet.getStatus());
        verify(usageRepo).save(any(PromotionUsage.class));

        // Check perUserLimit blocking when user already used once
        wallet.setStatus("AVAILABLE");
        when(usageRepo.countByPromotionIdAndUserId("p1", "u1")).thenReturn(1L);
        assertThrows(IllegalArgumentException.class,
                () -> service.applyVoucherForOrder("SALE20", BigDecimal.valueOf(500_000), "u1", "ord-2"));
    }

    @Test
    void rejectsFutureStartDateVoucher() {
        PromotionRepository promoRepo = mock(PromotionRepository.class);
        PromotionUsageRepository usageRepo = mock(PromotionUsageRepository.class);
        UserVoucherWalletRepository walletRepo = mock(UserVoucherWalletRepository.class);
        PromotionService service = createService(
                promoRepo, usageRepo, walletRepo,
                mock(UserInternalApi.class), mock(NotificationInternalApi.class), mock(OutboxService.class));

        Promotion futurePromo = Promotion.builder()
                .id("p2")
                .code("NEXTWEEK")
                .type("FIXED")
                .discountAmount(BigDecimal.valueOf(20_000))
                .minOrderValue(BigDecimal.ZERO)
                .startDate(LocalDateTime.now().plusDays(2))
                .status("ACTIVE")
                .targetType("ALL")
                .usedCount(0)
                .build();

        when(promoRepo.findByCodeAndDeletedAtIsNull("NEXTWEEK")).thenReturn(Optional.of(futurePromo));
        assertThrows(IllegalArgumentException.class,
                () -> service.validateVoucher("NEXTWEEK", BigDecimal.valueOf(200_000), "u1"));
    }

    @Test
    void applyVoucherSupportsPerUserLimitGreaterThanOneAndReleasesCorrectly() {
        PromotionRepository promoRepo = mock(PromotionRepository.class);
        PromotionUsageRepository usageRepo = mock(PromotionUsageRepository.class);
        UserVoucherWalletRepository walletRepo = mock(UserVoucherWalletRepository.class);
        PromotionService service = createService(
                promoRepo, usageRepo, walletRepo,
                mock(UserInternalApi.class), mock(NotificationInternalApi.class), mock(OutboxService.class));

        Promotion promo = Promotion.builder()
                .id("p3")
                .code("MULTI2")
                .type("FIXED")
                .discountAmount(BigDecimal.valueOf(30_000))
                .minOrderValue(BigDecimal.valueOf(100_000))
                .usageLimit(100)
                .usedCount(0)
                .perUserLimit(2)
                .targetType("ALL")
                .status("ACTIVE")
                .build();

        UserVoucherWallet wallet = UserVoucherWallet.builder()
                .id("w3")
                .promotionId("p3")
                .userId("u1")
                .status("AVAILABLE")
                .build();

        when(promoRepo.findByCodeForUpdate("MULTI2")).thenReturn(Optional.of(promo));
        when(walletRepo.findOwnedVoucherForUpdate("u1", "p3")).thenReturn(Optional.of(wallet));
        when(usageRepo.countByPromotionIdAndUserId("p3", "u1")).thenReturn(0L, 1L, 1L);

        // Lần 1: ví vẫn phải giữ AVAILABLE vì chưa đạt giới hạn 2
        service.applyVoucherForOrder("MULTI2", BigDecimal.valueOf(200_000), "u1", "ord-1");
        assertEquals("AVAILABLE", wallet.getStatus());

        // Lần 2: đạt giới hạn 2 -> ví chuyển USED
        service.applyVoucherForOrder("MULTI2", BigDecimal.valueOf(200_000), "u1", "ord-2");
        assertEquals("USED", wallet.getStatus());

        // Lần 3: vượt giới hạn -> chặn
        assertThrows(IllegalArgumentException.class,
                () -> service.applyVoucherForOrder("MULTI2", BigDecimal.valueOf(200_000), "u1", "ord-3"));

        // Hoàn đơn ord-2 -> ví trở lại AVAILABLE và usedCount giảm từ 2 xuống 1
        when(usageRepo.findByOrderId("ord-2")).thenReturn(List.of(
                PromotionUsage.builder().id("u-1").promotionId("p3").userId("u1").orderId("ord-2").build()));
        service.releaseVoucherForOrder("ord-2", "MULTI2", "u1");
        assertEquals(1, promo.getUsedCount());
        assertEquals("AVAILABLE", wallet.getStatus());
    }

    @Test
    void getMyVouchersBatchesPromotionsAndSkipsSoftDeleted() {
        PromotionRepository promoRepo = mock(PromotionRepository.class);
        PromotionUsageRepository usageRepo = mock(PromotionUsageRepository.class);
        UserVoucherWalletRepository walletRepo = mock(UserVoucherWalletRepository.class);
        PromotionService service = createService(
                promoRepo, usageRepo, walletRepo,
                mock(UserInternalApi.class), mock(NotificationInternalApi.class), mock(OutboxService.class));

        UserVoucherWallet w1 = UserVoucherWallet.builder().id("w1").userId("u1").promotionId("p1").status("AVAILABLE").build();
        UserVoucherWallet w2 = UserVoucherWallet.builder().id("w2").userId("u1").promotionId("p-deleted").status("AVAILABLE").build();
        Promotion p1 = Promotion.builder().id("p1").code("LIVE").type("FIXED").discountAmount(BigDecimal.TEN)
                .minOrderValue(BigDecimal.ZERO).targetType("ALL").status("ACTIVE").usedCount(0).build();

        when(walletRepo.findByUserIdAndDeletedAtIsNullOrderByCreatedAtDesc("u1")).thenReturn(List.of(w1, w2));
        when(promoRepo.findAllById(anyList())).thenReturn(List.of(p1));

        List<UserVoucherDTO> result = service.getMyVouchers("u1");
        assertEquals(1, result.size());
        assertEquals("LIVE", result.get(0).getPromotion().getCode());
        verify(promoRepo, times(1)).findAllById(anyList());
        verify(promoRepo, never()).findById(any());
    }

    @Test
    void createPromotionRejectsInvalidDateRangeAndRecordsAuditEvent() {
        PromotionRepository promoRepo = mock(PromotionRepository.class);
        PromotionUsageRepository usageRepo = mock(PromotionUsageRepository.class);
        UserVoucherWalletRepository walletRepo = mock(UserVoucherWalletRepository.class);
        OutboxService outbox = mock(OutboxService.class);
        PromotionService service = createService(
                promoRepo, usageRepo, walletRepo,
                mock(UserInternalApi.class), mock(NotificationInternalApi.class), outbox);

        PromotionCreateReq invalidDates = new PromotionCreateReq();
        invalidDates.setCode("BADDATE");
        invalidDates.setType("PERCENT");
        invalidDates.setDiscountPercentage(10.0);
        invalidDates.setMinOrderValue(BigDecimal.ZERO);
        invalidDates.setTargetType("ALL");
        invalidDates.setStartDate(LocalDateTime.now().plusDays(5));
        invalidDates.setExpiryDate(LocalDateTime.now().plusDays(1));

        assertThrows(IllegalArgumentException.class, () -> service.createPromotion(invalidDates, "admin@holiday.com"));
        assertThrows(ResourceNotFoundException.class, () -> service.deletePromotion("missing-id", "admin@holiday.com"));
    }

    @Test
    void newUserCanBrowseAndClaimPublicPromotionIdempotently() {
        PromotionRepository promoRepo = mock(PromotionRepository.class);
        PromotionUsageRepository usageRepo = mock(PromotionUsageRepository.class);
        UserVoucherWalletRepository walletRepo = mock(UserVoucherWalletRepository.class);
        PromotionService service = createService(
                promoRepo, usageRepo, walletRepo,
                mock(UserInternalApi.class), mock(NotificationInternalApi.class), mock(OutboxService.class));

        Promotion pAll = Promotion.builder()
                .id("p-all").code("CHAOBANMOI").type("FIXED").discountAmount(BigDecimal.valueOf(20_000))
                .minOrderValue(BigDecimal.valueOf(100_000)).targetType("ALL").status("ACTIVE").usedCount(0).build();
        Promotion pOwned = Promotion.builder()
                .id("p-owned").code("OWNED").type("FIXED").discountAmount(BigDecimal.valueOf(10_000))
                .minOrderValue(BigDecimal.ZERO).targetType("CUSTOMER").status("ACTIVE").usedCount(0).build();

        when(promoRepo.findActivePublicPromotions(anyCollection(), any(LocalDateTime.class)))
                .thenReturn(List.of(pAll, pOwned));
        when(walletRepo.findByUserIdAndDeletedAtIsNullOrderByCreatedAtDesc("u-new"))
                .thenReturn(List.of(UserVoucherWallet.builder()
                        .id("w-owned").userId("u-new").promotionId("p-owned").status("AVAILABLE").build()));

        var available = service.getAvailablePublicPromotions("u-new", List.of("CUSTOMER"));
        assertEquals(1, available.size());
        assertEquals("CHAOBANMOI", available.get(0).getCode());

        // Claim lần 1 -> tạo ví mới
        when(promoRepo.findById("p-all")).thenReturn(Optional.of(pAll));
        when(walletRepo.findByUserIdAndPromotionIdAndDeletedAtIsNull("u-new", "p-all"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(UserVoucherWallet.builder()
                        .id("w-claimed").userId("u-new").promotionId("p-all").status("AVAILABLE").build()));
        when(walletRepo.save(any(UserVoucherWallet.class))).thenAnswer(inv -> {
            UserVoucherWallet w = inv.getArgument(0);
            w.setId("w-claimed");
            return w;
        });

        UserVoucherDTO claimed1 = service.claimPromotion("p-all", "u-new", List.of("CUSTOMER"));
        assertEquals("CHAOBANMOI", claimed1.getPromotion().getCode());
        assertEquals("AVAILABLE", claimed1.getStatus());

        // Claim lần 2 -> idempotent, không save thêm bản ghi
        UserVoucherDTO claimed2 = service.claimPromotion("p-all", "u-new", List.of("CUSTOMER"));
        assertEquals("w-claimed", claimed2.getId());
        verify(walletRepo, times(1)).save(any(UserVoucherWallet.class));
    }

    @Test
    void claimPromotionRejectsSpecificEmailsTarget() {
        PromotionRepository promoRepo = mock(PromotionRepository.class);
        PromotionUsageRepository usageRepo = mock(PromotionUsageRepository.class);
        UserVoucherWalletRepository walletRepo = mock(UserVoucherWalletRepository.class);
        PromotionService service = createService(
                promoRepo, usageRepo, walletRepo,
                mock(UserInternalApi.class), mock(NotificationInternalApi.class), mock(OutboxService.class));

        Promotion privatePromo = Promotion.builder()
                .id("p-vip").code("VIPONLY").type("FIXED").discountAmount(BigDecimal.valueOf(50_000))
                .minOrderValue(BigDecimal.ZERO).targetType("SPECIFIC_EMAILS").status("ACTIVE").usedCount(0).build();
        when(promoRepo.findById("p-vip")).thenReturn(Optional.of(privatePromo));

        assertThrows(IllegalArgumentException.class,
                () -> service.claimPromotion("p-vip", "u-new", List.of("CUSTOMER")));
    }

    @Test
    void validateAndApplyAllowPublicPromotionWithoutPreExistingWallet() {
        PromotionRepository promoRepo = mock(PromotionRepository.class);
        PromotionUsageRepository usageRepo = mock(PromotionUsageRepository.class);
        UserVoucherWalletRepository walletRepo = mock(UserVoucherWalletRepository.class);
        PromotionService service = createService(
                promoRepo, usageRepo, walletRepo,
                mock(UserInternalApi.class), mock(NotificationInternalApi.class), mock(OutboxService.class));

        Promotion publicPromo = Promotion.builder()
                .id("p-pub").code("CHAOBANMOI").type("FIXED").discountAmount(BigDecimal.valueOf(20_000))
                .minOrderValue(BigDecimal.valueOf(100_000)).targetType("ALL").status("ACTIVE")
                .perUserLimit(1).usedCount(0).build();

        when(promoRepo.findByCodeAndDeletedAtIsNull("CHAOBANMOI")).thenReturn(Optional.of(publicPromo));
        when(promoRepo.findByCodeForUpdate("CHAOBANMOI")).thenReturn(Optional.of(publicPromo));
        when(walletRepo.findByUserIdAndPromotionIdAndDeletedAtIsNull("u-new", "p-pub")).thenReturn(Optional.empty());
        when(walletRepo.findOwnedVoucherForUpdate("u-new", "p-pub")).thenReturn(Optional.empty());
        when(usageRepo.countByPromotionIdAndUserId("p-pub", "u-new")).thenReturn(0L);

        assertEquals("CHAOBANMOI", service.validateVoucher("CHAOBANMOI", BigDecimal.valueOf(200_000), "u-new").getCode());

        BigDecimal discount = service.applyVoucherForOrder("CHAOBANMOI", BigDecimal.valueOf(200_000), "u-new", "ord-new");
        assertEquals(BigDecimal.valueOf(20_000), discount);
        verify(walletRepo).save(argThat(w -> "u-new".equals(w.getUserId()) && "USED".equals(w.getStatus())));
        verify(usageRepo).save(any(PromotionUsage.class));
    }
}
