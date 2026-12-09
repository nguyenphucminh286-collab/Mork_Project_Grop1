package vn.edu.fpt.savora.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import vn.edu.fpt.savora.entity.BankWebhookLog;

import java.util.List;
import java.util.Optional;

@Repository
public interface BankWebhookLogRepository extends JpaRepository<BankWebhookLog, Integer> {

    Optional<BankWebhookLog> findFirstBySepayTxId(Long sepayTxId);

    boolean existsBySepayTxId(Long sepayTxId);

    List<BankWebhookLog> findTop30ByOrderByCreatedAtDescLogIdDesc();
}
