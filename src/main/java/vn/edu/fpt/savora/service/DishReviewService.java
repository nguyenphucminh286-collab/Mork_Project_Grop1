package vn.edu.fpt.savora.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.fpt.savora.dto.request.QrDishRatingRequest;
import vn.edu.fpt.savora.dto.response.DishReviewDetailResponse;
import vn.edu.fpt.savora.entity.DiningTable;
import vn.edu.fpt.savora.entity.Dish;
import vn.edu.fpt.savora.entity.OrderItem;
import vn.edu.fpt.savora.entity.RestaurantOrder;
import vn.edu.fpt.savora.entity.Review;
import vn.edu.fpt.savora.entity.User;
import vn.edu.fpt.savora.enums.OrderItemStatus;
import vn.edu.fpt.savora.enums.OrderStatus;
import vn.edu.fpt.savora.enums.OrderType;
import vn.edu.fpt.savora.repository.DiningTableRepository;
import vn.edu.fpt.savora.repository.DishRepository;
import vn.edu.fpt.savora.repository.OrderItemRepository;
import vn.edu.fpt.savora.repository.RestaurantOrderRepository;
import vn.edu.fpt.savora.repository.ReviewRepository;
import vn.edu.fpt.savora.repository.UserRepository;

import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DishReviewService {

    private static final List<OrderStatus> ACTIVE_ORDER_STATUSES = List.of(
            OrderStatus.OPEN,
            OrderStatus.PREPARING,
            OrderStatus.SERVED
    );

    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final ReviewRepository reviewRepository;
    private final DiningTableRepository diningTableRepository;
    private final RestaurantOrderRepository restaurantOrderRepository;
    private final OrderItemRepository orderItemRepository;
    private final DishRepository dishRepository;
    private final UserRepository userRepository;

    public record DishRatingStats(Double averageRating, Long reviewCount) {
    }

    @Transactional(readOnly = true)
    public Map<Integer, DishRatingStats> getDishRatingMap() {
        Map<Integer, DishRatingStats> result = new LinkedHashMap<>();
        for (ReviewRepository.DishRatingSummaryProjection row : reviewRepository.findDishRatingSummaries()) {
            if (row.getDishId() != null) {
                double avg = roundOneDecimal(row.getAverageRating());
                long count = row.getReviewCount() != null ? row.getReviewCount() : 0L;
                result.put(row.getDishId(), new DishRatingStats(avg, count));
            }
        }
        return result;
    }

    @Transactional(readOnly = true)
    public DishRatingStats getOverallRatingSummary() {
        List<Object[]> rows = reviewRepository.findOverallRatingSummary();
        if (rows == null || rows.isEmpty() || rows.get(0) == null) {
            return new DishRatingStats(0.0, 0L);
        }
        Object[] row = rows.get(0);
        Double rawAvg = row[0] instanceof Number n ? n.doubleValue() : null;
        long count = row[1] instanceof Number n ? n.longValue() : 0L;
        return new DishRatingStats(count > 0 ? roundOneDecimal(rawAvg) : 0.0, count);
    }

    @Transactional(readOnly = true)
    public DishReviewDetailResponse getDishReviewDetails(Integer dishId) {
        Dish dish = dishRepository.findById(dishId)
                .orElseThrow(() -> new IllegalArgumentException("Dish #" + dishId + " not found."));

        List<Review> list = reviewRepository.findRecentByDishId(dishId);
        Map<Integer, Long> dist = new LinkedHashMap<>();
        for (int star = 5; star >= 1; star--) {
            dist.put(star, 0L);
        }

        double sum = 0.0;
        for (Review r : list) {
            int star = r.getRating() != null ? Math.max(1, Math.min(5, r.getRating())) : 5;
            dist.put(star, dist.get(star) + 1L);
            sum += star;
        }
        long total = list.size();
        double avg = total > 0 ? roundOneDecimal(sum / total) : 0.0;

        List<DishReviewDetailResponse.DishReviewItemDto> itemDtos = list.stream()
                .limit(30)
                .map(r -> DishReviewDetailResponse.DishReviewItemDto.builder()
                        .reviewId(r.getReviewId())
                        .rating(r.getRating())
                        .authorName(resolvePublicReviewerName(r))
                        .tableCode(r.getTableCode())
                        .comment(r.getComment())
                        .createdAt(r.getCreatedAt() != null ? r.getCreatedAt().format(DT_FMT) : "")
                        .build())
                .collect(Collectors.toList());

        return DishReviewDetailResponse.builder()
                .dishId(dish.getDishId())
                .dishName(dish.getDishName())
                .averageRating(avg)
                .reviewCount(total)
                .distribution(dist)
                .reviews(itemDtos)
                .build();
    }

    /**
     * Khách tại bàn QR đánh giá 1–5 sao ngay cho món ăn đã ở trạng thái SERVED (tự động lưu/cập nhật theo orderItemId).
     */
    @Transactional
    public Map<String, Object> rateServedDish(QrDishRatingRequest req, Integer sessionUserId) {
        String code = req.getTableCode() != null ? req.getTableCode().trim() : "";
        DiningTable table = diningTableRepository.findByTableCodeForUpdate(code)
                .orElseThrow(() -> new IllegalArgumentException("Dining table " + code + " not found."));

        RestaurantOrder activeOrder = restaurantOrderRepository
                .findFirstByDiningTable_TableIdAndOrderTypeAndStatusInOrderByCreatedAtDesc(
                        table.getTableId(), OrderType.DINE_IN, ACTIVE_ORDER_STATUSES
                )
                .orElseThrow(() -> new IllegalArgumentException(
                        "No active dine-in order found for Table " + table.getTableCode() + "."
                ));

        OrderItem item = orderItemRepository.findById(req.getOrderItemId())
                .orElseThrow(() -> new IllegalArgumentException("Ordered dish item #" + req.getOrderItemId() + " not found."));

        if (item.getOrder() == null || !activeOrder.getOrderId().equals(item.getOrder().getOrderId())) {
            throw new IllegalArgumentException("This dish item does not belong to Table " + table.getTableCode() + "'s active order.");
        }

        if (item.getItemStatus() != OrderItemStatus.SERVED) {
            throw new IllegalArgumentException("You can rate '" + item.getDish().getDishName()
                    + "' once it has been SERVED to your table (current status: " + item.getItemStatus() + ").");
        }

        User customer = null;
        if (sessionUserId != null) {
            customer = userRepository.findById(sessionUserId).orElse(null);
        }
        if (customer == null && activeOrder.getCustomer() != null) {
            customer = activeOrder.getCustomer();
        }

        Review review = reviewRepository.findByOrderItem_OrderItemId(item.getOrderItemId())
                .orElseGet(Review::new);

        review.setOrderItem(item);
        review.setOrder(activeOrder);
        review.setDish(item.getDish());
        review.setTableCode(table.getTableCode());
        if (review.getCustomer() == null && customer != null) {
            review.setCustomer(customer);
        }
        review.setRating(req.getRating());

        Review saved = reviewRepository.saveAndFlush(review);

        Dish dish = item.getDish();
        DishRatingStats dishStats = dish != null && dish.getDishId() != null
                ? getDishRatingMap().getOrDefault(dish.getDishId(), new DishRatingStats(roundOneDecimal(req.getRating().doubleValue()), 1L))
                : new DishRatingStats(roundOneDecimal(req.getRating().doubleValue()), 1L);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("reviewId", saved.getReviewId());
        result.put("orderItemId", item.getOrderItemId());
        result.put("dishId", dish != null ? dish.getDishId() : null);
        result.put("dishName", dish != null ? dish.getDishName() : "Dish");
        result.put("myRating", saved.getRating());
        result.put("averageRating", dishStats.averageRating());
        result.put("reviewCount", dishStats.reviewCount());
        return result;
    }

    private String resolvePublicReviewerName(Review r) {
        if (r.getCustomer() != null) {
            String first = r.getCustomer().getFirstName() != null ? r.getCustomer().getFirstName().trim() : "";
            String last = r.getCustomer().getLastName() != null ? r.getCustomer().getLastName().trim() : "";
            String full = (first + " " + last).trim();
            if (!full.isEmpty()) {
                return full;
            }
        }
        if (r.getTableCode() != null && !r.getTableCode().isBlank()) {
            return "Table " + r.getTableCode() + " Guest";
        }
        return "Savora Diner";
    }

    private double roundOneDecimal(Double value) {
        if (value == null || value.isNaN() || value.isInfinite()) {
            return 0.0;
        }
        return Math.round(value * 10.0) / 10.0;
    }
}
