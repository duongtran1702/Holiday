package atmin.modules.returns.dto;

import atmin.modules.returns.entity.ReturnReasonCode;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.Data;

import java.util.List;

@Data
public class CreateReturnRequest {

    @NotBlank(message = "Mã đơn hàng không được để trống")
    private String orderId;

    @NotNull(message = "Lý do đổi trả không được để trống")
    private ReturnReasonCode reasonCode;

    private String resolution;

    @Size(max = 500, message = "Ghi chú tối đa 500 ký tự")
    private String note;

    private String refundBankInfo;

    @Size(max = 5, message = "Tối đa 5 ảnh minh chứng")
    private List<String> photoUrls;

    @NotEmpty(message = "Phải chọn ít nhất 1 sản phẩm để đổi trả")
    @Valid
    private List<ReturnLineDto> items;

    @Data
    public static class ReturnLineDto {
        @NotBlank(message = "orderItemId là bắt buộc")
        private String orderItemId;

        @NotNull
        @Positive(message = "Số lượng trả phải lớn hơn 0")
        private Integer quantity;
    }
}
