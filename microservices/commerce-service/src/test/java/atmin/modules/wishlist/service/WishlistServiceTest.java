package atmin.modules.wishlist.service;

import atmin.modules.product.api.ProductDto;
import atmin.modules.product.api.ProductInternalApi;
import atmin.modules.user.api.UserDto;
import atmin.modules.user.api.UserInternalApi;
import atmin.modules.wishlist.dto.WishlistAlertToggleRequest;
import atmin.modules.wishlist.dto.WishlistItemResponse;
import atmin.modules.wishlist.dto.WishlistUpsertRequest;
import atmin.modules.wishlist.entity.WishlistItem;
import atmin.modules.wishlist.repository.WishlistItemRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class WishlistServiceTest {

    @Test
    void upsertItemDefaultsNotifyStockTrueWhenOutOfStockAndFalseWhenInStock() {
        WishlistItemRepository repo = mock(WishlistItemRepository.class);
        ProductInternalApi productApi = mock(ProductInternalApi.class);
        UserInternalApi userApi = mock(UserInternalApi.class);
        WishlistService service = new WishlistService(repo, productApi, userApi);

        when(userApi.getUserByEmail("khach@holiday.com"))
                .thenReturn(UserDto.builder().id("user-1").email("khach@holiday.com").build());

        ProductDto product = ProductDto.builder()
                .id("prod-1").name("Áo Khoác Tweed").category("Áo").status("ACTIVE")
                .price(BigDecimal.valueOf(800_000)).salePrice(BigDecimal.valueOf(650_000))
                .colors(Set.of("Kem")).sizes(Set.of("M", "L"))
                .stock(Map.of("M-Kem", 0, "L-Kem", 3))
                .build();
        when(productApi.getProductById("prod-1")).thenReturn(product);
        when(repo.findByUserIdAndProductIdAndSizeAndColor("user-1", "prod-1", "M", "Kem"))
                .thenReturn(Optional.empty());
        when(repo.findByUserIdAndProductIdAndSizeAndColor("user-1", "prod-1", "L", "Kem"))
                .thenReturn(Optional.empty());
        when(repo.save(any(WishlistItem.class))).thenAnswer(inv -> {
            WishlistItem w = inv.getArgument(0);
            if (w.getId() == null) w.setId("wl-" + w.getSize());
            return w;
        });

        WishlistItemResponse outOfStockSaved = service.upsertItem(
                "khach@holiday.com",
                WishlistUpsertRequest.builder().productId("prod-1").size("M").color("Kem").build());
        assertTrue(outOfStockSaved.isNotifyStock());
        assertTrue(outOfStockSaved.isNotifyPrice());
        assertFalse(outOfStockSaved.isInStock());
        assertEquals(BigDecimal.valueOf(650_000), outOfStockSaved.getPriceAtSave());

        WishlistItemResponse inStockSaved = service.upsertItem(
                "khach@holiday.com",
                WishlistUpsertRequest.builder().productId("prod-1").size("L").color("Kem").build());
        assertFalse(inStockSaved.isNotifyStock());
        assertTrue(inStockSaved.isInStock());
        assertEquals(3, inStockSaved.getAvailableStock());
    }

    @Test
    void getMyWishlistBatchFetchesProductsAndDetectsPriceDrop() {
        WishlistItemRepository repo = mock(WishlistItemRepository.class);
        ProductInternalApi productApi = mock(ProductInternalApi.class);
        UserInternalApi userApi = mock(UserInternalApi.class);
        WishlistService service = new WishlistService(repo, productApi, userApi);

        when(userApi.getUserByEmail("khach@holiday.com"))
                .thenReturn(UserDto.builder().id("user-1").email("khach@holiday.com").build());

        WishlistItem w1 = WishlistItem.builder()
                .id("wl-1").userId("user-1").productId("prod-1").size("M").color("Đen")
                .notifyStock(true).notifyPrice(true)
                .priceAtSave(BigDecimal.valueOf(500_000))
                .createdAt(LocalDateTime.now())
                .build();
        WishlistItem w2 = WishlistItem.builder()
                .id("wl-2").userId("user-1").productId("prod-2").size("S").color("Be")
                .notifyStock(false).notifyPrice(true)
                .priceAtSave(BigDecimal.valueOf(400_000))
                .createdAt(LocalDateTime.now())
                .build();
        when(repo.findByUserIdOrderByCreatedAtDesc("user-1")).thenReturn(List.of(w1, w2));

        ProductDto p1 = ProductDto.builder()
                .id("prod-1").name("Váy Lụa").status("ACTIVE")
                .price(BigDecimal.valueOf(500_000)).salePrice(BigDecimal.valueOf(350_000))
                .stock(Map.of("M-Đen", 2))
                .build();
        ProductDto p2 = ProductDto.builder()
                .id("prod-2").name("Quần Âu").status("ACTIVE")
                .price(BigDecimal.valueOf(400_000))
                .stock(Map.of("S-Be", 5))
                .build();
        when(productApi.getProductsByIds(List.of("prod-1", "prod-2"))).thenReturn(List.of(p1, p2));

        List<WishlistItemResponse> list = service.getMyWishlist("khach@holiday.com");

        assertEquals(2, list.size());
        verify(productApi, times(1)).getProductsByIds(List.of("prod-1", "prod-2"));
        verify(productApi, never()).getProductById(any());

        WishlistItemResponse first = list.getFirst();
        assertTrue(first.isPriceDropped());
        assertEquals(BigDecimal.valueOf(150_000), first.getPriceDropAmount());
        assertTrue(first.isInStock());
        assertEquals(30, first.getDiscountPercent());
    }

    @Test
    void updateAlertsAndRemoveRejectNonOwnerWithAccessDenied() {
        WishlistItemRepository repo = mock(WishlistItemRepository.class);
        ProductInternalApi productApi = mock(ProductInternalApi.class);
        UserInternalApi userApi = mock(UserInternalApi.class);
        WishlistService service = new WishlistService(repo, productApi, userApi);

        when(userApi.getUserByEmail("attacker@holiday.com"))
                .thenReturn(UserDto.builder().id("user-2").email("attacker@holiday.com").build());
        WishlistItem item = WishlistItem.builder()
                .id("wl-1").userId("user-1").productId("prod-1").size("M").color("Đen")
                .priceAtSave(BigDecimal.valueOf(300_000))
                .build();
        when(repo.findById("wl-1")).thenReturn(Optional.of(item));

        assertThrows(AccessDeniedException.class, () ->
                service.updateAlerts("attacker@holiday.com", "wl-1",
                        WishlistAlertToggleRequest.builder().notifyStock(false).build()));
        assertThrows(AccessDeniedException.class, () ->
                service.removeItem("attacker@holiday.com", "wl-1"));
        verify(repo, never()).delete(any());
    }
}
