package vn.edu.fpt.savora.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.edu.fpt.savora.entity.Review;

import java.util.List;
import java.util.Optional;

@Repository
public interface ReviewRepository extends JpaRepository<Review, Integer> {

    interface DishRatingSummaryProjection {
        Integer getDishId();
        Double getAverageRating();
        Long getReviewCount();
    }

    Optional<Review> findByOrderItem_OrderItemId(Integer orderItemId);

    List<Review> findByOrder_OrderId(Integer orderId);

    @Query("SELECT r FROM Review r LEFT JOIN FETCH r.customer WHERE r.dish.dishId = :dishId ORDER BY r.createdAt DESC")
    List<Review> findRecentByDishId(@Param("dishId") Integer dishId);

    @Query("""
            SELECT r.dish.dishId AS dishId,
                   AVG(r.rating) AS averageRating,
                   COUNT(r) AS reviewCount
            FROM Review r
            WHERE r.dish IS NOT NULL
            GROUP BY r.dish.dishId
            """)
    List<DishRatingSummaryProjection> findDishRatingSummaries();

    @Query("SELECT AVG(r.rating), COUNT(r) FROM Review r")
    List<Object[]> findOverallRatingSummary();
}
