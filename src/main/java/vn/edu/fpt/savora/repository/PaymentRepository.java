package vn.edu.fpt.savora.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import vn.edu.fpt.savora.entity.Payment;
import vn.edu.fpt.savora.enums.PaymentPurpose;

import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, Integer> {

    Optional<Payment> findFirstByOrder_OrderIdAndPaymentPurposeOrderByPaidAtDesc(Integer orderId, PaymentPurpose paymentPurpose);

    List<Payment> findAllByOrder_OrderIdOrderByPaidAtDesc(Integer orderId);

    List<Payment> findByReservation_ReservationIdOrderByPaidAtDesc(Integer reservationId);
}
