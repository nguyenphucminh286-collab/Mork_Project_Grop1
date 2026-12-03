package vn.edu.fpt.savora.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import vn.edu.fpt.savora.entity.Voucher;
import vn.edu.fpt.savora.enums.VoucherStatus;

import java.util.List;
import java.util.Optional;

@Repository
public interface VoucherRepository extends JpaRepository<Voucher, Integer> {

    List<Voucher> findByStatusOrderByDiscountPercentDesc(VoucherStatus status);

    List<Voucher> findByStatusAndEndDateBefore(VoucherStatus status, java.time.LocalDateTime cutoff);

    Optional<Voucher> findByVoucherCodeIgnoreCase(String voucherCode);

    // Trừ lượt sử dụng voucher nguyên tử ở DB để chống race condition khi nhiều bàn thanh toán cùng lúc
    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("UPDATE Voucher v SET v.quantity = v.quantity - 1 WHERE v.voucherId = :voucherId AND v.quantity > 0")
    int decrementQuantityIfAvailable(@org.springframework.data.repository.query.Param("voucherId") Integer voucherId);
}
