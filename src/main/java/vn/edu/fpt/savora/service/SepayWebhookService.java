package vn.edu.fpt.savora.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import vn.edu.fpt.savora.dto.request.SepayWebhookPayload;
import vn.edu.fpt.savora.dto.response.SepayReconcileOutcome;
import vn.edu.fpt.savora.entity.BankWebhookLog;
import vn.edu.fpt.savora.exception.AppException;
import vn.edu.fpt.savora.exception.ErrorCode;
import vn.edu.fpt.savora.repository.BankWebhookLogRepository;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Automatically verifies and reconciles inbound SePay bank transfer webhooks
 * against pending Savora Wallet top-ups (NAP-SAV-*), booking QR deposits (SAV-*),
 * and dine-in table settlement bills (ORD-SAV-*).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SepayWebhookService {

    private static final Pattern WALLET_CODE_PATTERN = Pattern.compile("(?<![A-Z0-9])NAP[-\\s_]?SAV[-\\s_]?(\\d{6})(?!\\d)");
    private static final Pattern ORDER_CODE_PATTERN = Pattern.compile("(?<![A-Z0-9])ORD[-\\s_]?SAV[-\\s_]?(\\d{6})(?!\\d)");
    private static final Pattern RESERVATION_CODE_PATTERN = Pattern.compile("(?<![A-Z0-9])SAV[-\\s_]?(\\d{6})(?!\\d)");

    private final BankWebhookLogRepository bankWebhookLogRepository;
    private final WalletService walletService;
    private final ReservationService reservationService;
    private final QrOrderService qrOrderService;

    @Value("${savora.payment.sepay.webhook-api-key:}")
    private String webhookApiKey = "";

    @Value("${savora.payment.sepay.strict-account-check:true}")
    private boolean strictAccountCheck = true;

    public Map<String, Object> processSepayWebhook(String authorizationHeader, SepayWebhookPayload payload) {
        verifyAuthorization(authorizationHeader);
        if (payload == null) {
            throw new IllegalArgumentException("Empty webhook payload.");
        }

        if (payload.getId() != null && bankWebhookLogRepository.existsBySepayTxId(payload.getId())) {
            return response("DUPLICATE_IGNORED", null, "Webhook transaction already processed.");
        }

        String transferType = trimToNull(payload.getTransferType());
        if (transferType != null && !"in".equalsIgnoreCase(transferType)) {
            return recordLogAndRespond(payload, new SepayReconcileOutcome(
                    "IGNORED_OUTGOING", null, null,
                    "Ignored non-incoming transaction type: " + transferType
            ));
        }

        String configuredAccountDigits = digitsOnly(walletService.getVietQrBankConfig().get("accountNo"));
        String inboundAccountDigits = digitsOnly(payload.getAccountNumber());
        if (strictAccountCheck
                && !configuredAccountDigits.isEmpty()
                && !inboundAccountDigits.isEmpty()
                && !configuredAccountDigits.equals(inboundAccountDigits)) {
            return recordLogAndRespond(payload, new SepayReconcileOutcome(
                    "IGNORED_WRONG_ACCOUNT", null, null,
                    "Account number " + payload.getAccountNumber() + " does not match configured " + configuredAccountDigits
            ));
        }

        String paymentCode = extractPaymentCode(payload);
        if (paymentCode == null) {
            return recordLogAndRespond(payload, new SepayReconcileOutcome(
                    "EXPIRED_OR_UNMATCHED", null, null,
                    "No NAP-SAV, ORD-SAV, or SAV payment reference code found in transfer content."
            ));
        }

        String bankRef = trimToNull(payload.getReferenceCode());
        if (bankRef == null && payload.getId() != null) {
            bankRef = "SEPAY-" + payload.getId();
        }
        BigDecimal paidAmount = payload.getTransferAmount();

        SepayReconcileOutcome outcome;
        try {
            if (paymentCode.startsWith("NAP-SAV-")) {
                outcome = walletService.reconcileSepayTopUp(paymentCode, paidAmount, bankRef);
            } else if (paymentCode.startsWith("ORD-SAV-")) {
                outcome = qrOrderService.reconcileSepayOrderBill(paymentCode, paidAmount, bankRef);
            } else {
                outcome = reservationService.reconcileSepayDeposit(paymentCode, paidAmount, bankRef);
            }
        } catch (Exception ex) {
            log.warn("[SepayWebhook] Failed to reconcile paymentCode={} sepayTxId={}: {}",
                    paymentCode, payload.getId(), ex.getMessage());
            outcome = new SepayReconcileOutcome("UNPROCESSABLE_ERROR", paymentCode, null,
                    truncate(ex.getMessage(), 450));
        }

        return recordLogAndRespond(payload, outcome);
    }

    public String extractPaymentCode(SepayWebhookPayload payload) {
        if (payload == null) return null;
        String blob = (safeUpper(payload.getCode()) + " "
                + safeUpper(payload.getContent()) + " "
                + safeUpper(payload.getDescription())).trim();
        if (blob.isEmpty()) return null;

        Matcher walletMatcher = WALLET_CODE_PATTERN.matcher(blob);
        if (walletMatcher.find()) {
            return "NAP-SAV-" + walletMatcher.group(1);
        }
        Matcher orderMatcher = ORDER_CODE_PATTERN.matcher(blob);
        if (orderMatcher.find()) {
            return "ORD-SAV-" + orderMatcher.group(1);
        }
        Matcher resMatcher = RESERVATION_CODE_PATTERN.matcher(blob);
        if (resMatcher.find()) {
            return "SAV-" + resMatcher.group(1);
        }
        return null;
    }

    private void verifyAuthorization(String authorizationHeader) {
        String expected = webhookApiKey != null ? webhookApiKey.trim() : "";
        if (expected.isEmpty()) {
            throw new AppException(ErrorCode.UNAUTHORIZED, "SePay webhook API key is not configured on the server.");
        }
        String raw = authorizationHeader != null ? authorizationHeader.trim() : "";
        String token = raw;
        if (raw.regionMatches(true, 0, "Apikey ", 0, 7)) {
            token = raw.substring(7).trim();
        } else if (raw.regionMatches(true, 0, "Bearer ", 0, 7)) {
            token = raw.substring(7).trim();
        }
        boolean matches = !token.isEmpty() && MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                token.getBytes(StandardCharsets.UTF_8)
        );
        if (!matches) {
            throw new AppException(ErrorCode.UNAUTHORIZED, "Invalid SePay webhook API key.");
        }
    }

    private Map<String, Object> recordLogAndRespond(SepayWebhookPayload payload, SepayReconcileOutcome outcome) {
        String combinedContent = trimToNull(payload.getContent());
        if (combinedContent == null) {
            combinedContent = trimToNull(payload.getDescription());
        }
        BankWebhookLog logEntry = BankWebhookLog.builder()
                .provider("SEPAY")
                .sepayTxId(payload.getId())
                .referenceCode(truncate(trimToNull(payload.getReferenceCode()), 120))
                .gateway(truncate(trimToNull(payload.getGateway()), 80))
                .accountNumber(truncate(trimToNull(payload.getAccountNumber()), 64))
                .transferType(truncate(trimToNull(payload.getTransferType()), 20))
                .transferAmount(payload.getTransferAmount())
                .paymentCode(truncate(outcome.paymentCode(), 80))
                .content(combinedContent)
                .matchStatus(truncate(outcome.status(), 40))
                .note(truncate(outcome.message(), 500))
                .build();
        try {
            bankWebhookLogRepository.saveAndFlush(logEntry);
        } catch (DataIntegrityViolationException ex) {
            return response("DUPLICATE_IGNORED", outcome.paymentCode(), "Webhook transaction already recorded.");
        }
        return response(outcome.status(), outcome.paymentCode(), outcome.message());
    }

    private Map<String, Object> response(String status, String paymentCode, String message) {
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("success", true);
        res.put("status", status);
        if (paymentCode != null) {
            res.put("paymentCode", paymentCode);
        }
        res.put("message", message);
        return res;
    }

    private String safeUpper(String s) {
        return s == null ? "" : s.trim().toUpperCase(Locale.ROOT);
    }

    private String digitsOnly(String s) {
        return s == null ? "" : s.replaceAll("\\D+", "");
    }

    private String trimToNull(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private String truncate(String s, int max) {
        if (s == null) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }
}
