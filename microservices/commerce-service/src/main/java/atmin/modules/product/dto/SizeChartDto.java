package atmin.modules.product.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SizeChartDto {
    private String id;
    @NotBlank(message = "Size là bắt buộc")
    private String size;
    private Integer chestMin;
    private Integer chestMax;
    private Integer waistMin;
    private Integer waistMax;
    private Integer hipMin;
    private Integer hipMax;
    private Integer heightMin;
    private Integer heightMax;
    private Integer weightMin;
    private Integer weightMax;
}
