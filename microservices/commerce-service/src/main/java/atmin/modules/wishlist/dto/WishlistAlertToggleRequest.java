package atmin.modules.wishlist.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WishlistAlertToggleRequest {
    private Boolean notifyStock;
    private Boolean notifyPrice;
}
