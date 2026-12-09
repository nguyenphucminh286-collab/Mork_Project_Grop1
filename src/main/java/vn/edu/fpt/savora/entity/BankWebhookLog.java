package vn.edu.fpt.savora.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * Audit and idempotency log for inbound bank transfer webhooks (e.g., SePay).
 * Guarantees duplicate webhook retries never double-credit customer wallets or orders.
 */
@Entity
@Table(name = "bank_webhook_logs", indexes = {
        @Index(name = "idx_bank_webhook_created", columnList = "created_at"),
        @Index(name = "idx_bank_webhook_code", columnList = "payment_code")
})
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BankWebhookLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "log_id")
    private Integer logId;

    @Column(name = "provider", nullable = false, length = 32)
    @Builder.Default
    private String provider = "SEPAY";

    @Column(name = "sepay_tx_id", unique = true)
    private Long sepayTxId;

    @Column(name = "reference_code", length = 120)
    private String referenceCode;

    @Column(name = "gateway", length = 80)
    private String gateway;

    @Column(name = "account_number", length = 64)
    private String accountNumber;

    @Column(name = "transfer_type", length = 20)
    private String transferType;

    @Column(name = "transfer_amount", precision = 12, scale = 2)
    private BigDecimal transferAmount;

    @Column(name = "payment_code", length = 80)
    private String paymentCode;

    @Column(name = "content", columnDefinition = "TEXT")
    private String content;

    @Column(name = "match_status", nullable = false, length = 40)
    private String matchStatus;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = LocalDateTime.now();
        }
    }
}
