package vn.edu.fpt.savora.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DishReviewDetailResponse {
    private Integer dishId;
    private String dishName;
    private Double averageRating;
    private Long reviewCount;
    private Map<Integer, Long> distribution;
    private List<DishReviewItemDto> reviews;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DishReviewItemDto {
        private Integer reviewId;
        private Integer rating;
        private String authorName;
        private String tableCode;
        private String comment;
        private String createdAt;
    }
}
