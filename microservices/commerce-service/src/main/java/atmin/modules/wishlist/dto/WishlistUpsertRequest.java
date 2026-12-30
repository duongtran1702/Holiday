package atmin.modules.wishlist.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WishlistUpsertRequest {

    @NotBlank(message = "productId không được để trống")
    private String productId;

    private String size;
    private String color;
    private Boolean notifyStock;
    private Boolean notifyPrice;
}
