package atmin.modules.promotion.controller;

import atmin.modules.promotion.service.PromotionService;
import atmin.modules.user.api.UserDto;
import atmin.modules.user.api.UserInternalApi;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class UserPromotionControllerTest {

    @Test
    void usesAuthenticatedEmailInsteadOfClientHeader() {
        PromotionService promotionService = mock(PromotionService.class);
        UserInternalApi userApi = mock(UserInternalApi.class);
        UserPromotionController controller = new UserPromotionController(promotionService, userApi);

        UserDto realUser = UserDto.builder().id("real-u1").email("real@holiday.com").roles(List.of("CUSTOMER")).build();
        when(userApi.getUserByEmail("real@holiday.com")).thenReturn(realUser);
        when(promotionService.getMyVouchers("real-u1")).thenReturn(List.of());

        Authentication auth = new UsernamePasswordAuthenticationToken("real@holiday.com", null, List.of());
        controller.getMyVouchers(auth);

        verify(userApi).getUserByEmail("real@holiday.com");
        verify(promotionService).getMyVouchers("real-u1");
    }

    @Test
    void rejectsUnauthenticatedRequest() {
        UserPromotionController controller = new UserPromotionController(
                mock(PromotionService.class), mock(UserInternalApi.class));
        assertThrows(AccessDeniedException.class, () -> controller.getMyVouchers(null));
    }

    @Test
    void delegatesAvailableAndClaimUsingAuthenticatedUser() {
        PromotionService promotionService = mock(PromotionService.class);
        UserInternalApi userApi = mock(UserInternalApi.class);
        UserPromotionController controller = new UserPromotionController(promotionService, userApi);

        UserDto realUser = UserDto.builder().id("u-new").email("new@holiday.com").roles(List.of("CUSTOMER")).build();
        when(userApi.getUserByEmail("new@holiday.com")).thenReturn(realUser);
        Authentication auth = new UsernamePasswordAuthenticationToken("new@holiday.com", null, List.of());

        controller.getAvailablePromotions(auth);
        verify(promotionService).getAvailablePublicPromotions("u-new", List.of("CUSTOMER"));

        controller.claimPromotion("p1", auth);
        verify(promotionService).claimPromotion("p1", "u-new", List.of("CUSTOMER"));
    }
}
