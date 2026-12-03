package vn.edu.fpt.savora.repository;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import vn.edu.fpt.savora.entity.WalletTransaction;
import vn.edu.fpt.savora.enums.WalletTransactionStatus;
import vn.edu.fpt.savora.enums.WalletTransactionType;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface WalletTransactionRepository extends JpaRepository<WalletTransaction, Integer> {

    List<WalletTransaction> findByUser_UserIdOrderByCreatedAtDesc(Integer userId);

    List<WalletTransaction> findAllByOrderByCreatedAtDesc();

    List<WalletTransaction> findByTxTypeAndStatusAndExpiresAtBefore(
            WalletTransactionType txType,
            WalletTransactionStatus status,
            LocalDateTime cutoff
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM WalletTransaction w WHERE w.txId = :txId")
    Optional<WalletTransaction> findByIdForUpdate(@Param("txId") Integer txId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT w FROM WalletTransaction w WHERE UPPER(w.txCode) = UPPER(:txCode)")
    Optional<WalletTransaction> findFirstByTxCodeForUpdate(@Param("txCode") String txCode);
}
