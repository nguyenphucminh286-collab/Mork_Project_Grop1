package vn.edu.fpt.savora.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.edu.fpt.savora.entity.RestaurantOrder;
import vn.edu.fpt.savora.enums.OrderStatus;
import vn.edu.fpt.savora.enums.OrderType;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface RestaurantOrderRepository extends JpaRepository<RestaurantOrder, Integer> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM RestaurantOrder o WHERE o.orderId = :orderId")
    Optional<RestaurantOrder> findByIdForUpdate(@Param("orderId") Integer orderId);

    Optional<RestaurantOrder> findFirstByDiningTable_TableIdAndOrderTypeAndStatusInOrderByCreatedAtDesc(
            Integer tableId,
            OrderType orderType,
            Collection<OrderStatus> statuses
    );

    List<RestaurantOrder> findAllByDiningTable_TableIdAndOrderTypeAndStatusIn(
            Integer tableId,
            OrderType orderType,
            Collection<OrderStatus> statuses
    );

    Optional<RestaurantOrder> findFirstByReservation_ReservationIdAndOrderTypeAndStatusInOrderByCreatedAtDesc(
            Integer reservationId,
            OrderType orderType,
            Collection<OrderStatus> statuses
    );

    Optional<RestaurantOrder> findFirstByOrderCodeIgnoreCase(String orderCode);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT o FROM RestaurantOrder o WHERE UPPER(o.orderCode) = UPPER(:orderCode)")
    Optional<RestaurantOrder> findFirstByOrderCodeForUpdate(@Param("orderCode") String orderCode);
}
