package vn.edu.fpt.savora.dto.response;

import java.math.BigDecimal;

/**
 * Result of matching an inbound bank transfer against a pending wallet top-up,
 * booking deposit, or dine-in table bill.
 */
public record SepayReconcileOutcome(
        String status,
        String paymentCode,
        BigDecimal expectedAmount,
        String message
) {
}
