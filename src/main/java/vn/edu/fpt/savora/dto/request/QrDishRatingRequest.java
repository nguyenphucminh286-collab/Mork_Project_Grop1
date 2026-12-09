package vn.edu.fpt.savora.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

@Data
public class QrDishRatingRequest {

    @NotBlank(message = "Table code is required.")
    private String tableCode;

    private String qrToken;

    @NotNull(message = "Order item ID is required.")
    private Integer orderItemId;

    @NotNull(message = "Star rating is required.")
    @Min(value = 1, message = "Rating must be between 1 and 5 stars.")
    @Max(value = 5, message = "Rating must be between 1 and 5 stars.")
    private Integer rating;
}
