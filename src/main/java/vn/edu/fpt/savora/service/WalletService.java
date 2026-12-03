package vn.edu.fpt.savora.service;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.fpt.savora.dto.response.SepayReconcileOutcome;
import vn.edu.fpt.savora.entity.Reservation;
import vn.edu.fpt.savora.entity.User;
import vn.edu.fpt.savora.entity.WalletTransaction;
import vn.edu.fpt.savora.enums.DepositStatus;
import vn.edu.fpt.savora.enums.PaymentMethod;
import vn.edu.fpt.savora.enums.ReservationStatus;
import vn.edu.fpt.savora.enums.WalletTransactionStatus;
import vn.edu.fpt.savora.enums.WalletTransactionType;
import vn.edu.fpt.savora.exception.AppException;
import vn.edu.fpt.savora.exception.ErrorCode;
import vn.edu.fpt.savora.repository.ReservationRepository;
import vn.edu.fpt.savora.repository.UserRepository;
import vn.edu.fpt.savora.repository.WalletTransactionRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class WalletService {

    public static final int TOPUP_QR_EXPIRY_MINUTES = 15;
    public static final BigDecimal MIN_TOPUP_AMOUNT = BigDecimal.valueOf(50_000);
    public static final BigDecimal MAX_TOPUP_AMOUNT = BigDecimal.valueOf(50_000_000);
    public static final String VIETQR_BANK_ID = "MB";
    public static final String VIETQR_BANK_NAME = "MB Bank";
    public static final String VIETQR_ACCOUNT_NO = "68686888686888";
    public static final String VIETQR_ACCOUNT_NAME = "NGUYEN THANH LONG";

    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final UserRepository userRepository;
    private final WalletTransactionRepository walletTransactionRepository;
    private final ReservationRepository reservationRepository;

    @Value("${savora.payment.vietqr.bank-id:" + VIETQR_BANK_ID + "}")
    private String vietQrBankId = VIETQR_BANK_ID;

    @Value("${savora.payment.vietqr.bank-name:" + VIETQR_BANK_NAME + "}")
    private String vietQrBankName = VIETQR_BANK_NAME;

    @Value("${savora.payment.vietqr.account-no:" + VIETQR_ACCOUNT_NO + "}")
    private String vietQrAccountNo = VIETQR_ACCOUNT_NO;

    @Value("${savora.payment.vietqr.account-name:" + VIETQR_ACCOUNT_NAME + "}")
    private String vietQrAccountName = VIETQR_ACCOUNT_NAME;

    private Clock clock = Clock.systemDefaultZone();

    public void setClock(Clock clock) {
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
    }

    public Map<String, String> getVietQrBankConfig() {
        return Map.of(
                "bankId", vietQrBankId,
                "bankName", vietQrBankName,
                "accountNo", vietQrAccountNo,
                "accountName", vietQrAccountName
        );
    }

    public static String buildVietQrUrl(BigDecimal amount, String addInfo) {
        return buildVietQrUrl(VIETQR_BANK_ID, VIETQR_ACCOUNT_NO, VIETQR_ACCOUNT_NAME, amount, addInfo);
    }

    public static String buildVietQrUrl(String bankId, String accountNo, String accountName, BigDecimal amount, String addInfo) {
        long rawAmount = amount != null ? Math.max(0L, amount.setScale(0, RoundingMode.HALF_UP).longValue()) : 0L;
        String safeInfo = addInfo != null ? addInfo.trim() : "SAVORA";
        String safeBankId = (bankId != null && !bankId.isBlank()) ? bankId.trim() : VIETQR_BANK_ID;
        String safeAccountNo = (accountNo != null && !accountNo.isBlank()) ? accountNo.trim() : VIETQR_ACCOUNT_NO;
        String safeAccountName = (accountName != null && !accountName.isBlank()) ? accountName.trim() : VIETQR_ACCOUNT_NAME;
        return "https://img.vietqr.io/image/" + safeBankId + "-" + safeAccountNo + "-qr_only.png"
                + "?amount=" + rawAmount
                + "&addInfo=" + URLEncoder.encode(safeInfo, StandardCharsets.UTF_8).replace("+", "%20")
                + "&accountName=" + URLEncoder.encode(safeAccountName, StandardCharsets.UTF_8).replace("+", "%20");
    }

    @Transactional(readOnly = true)
    public BigDecimal getCustomerBalance(Integer userId) {
        if (userId == null) {
            return BigDecimal.ZERO;
        }
        return userRepository.findById(userId)
                .map(u -> u.getWalletBalance() != null ? u.getWalletBalance() : BigDecimal.ZERO)
                .orElse(BigDecimal.ZERO);
    }

    @Transactional
    public Map<String, Object> getCustomerWalletOverview(Integer userId) {
        User customer = requireCustomer(userId);
        LocalDateTime now = LocalDateTime.now(clock);
        expireStalePendingTopUps(now);

        List<WalletTransaction> txs = walletTransactionRepository.findByUser_UserIdOrderByCreatedAtDesc(userId);
        BigDecimal pendingTopupTotal = txs.stream()
                .filter(t -> t.getTxType() == WalletTransactionType.TOPUP && t.getStatus() == WalletTransactionStatus.PENDING)
                .map(WalletTransaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal approvedTopupTotal = txs.stream()
                .filter(t -> t.getTxType() == WalletTransactionType.TOPUP && t.getStatus() == WalletTransactionStatus.APPROVED)
                .map(WalletTransaction::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal heldDepositTotal = reservationRepository.findByCustomer_UserIdOrderByCreatedAtDesc(userId)
                .stream()
                .filter(r -> r.getDepositStatus() == DepositStatus.PAID
                        && (r.getStatus() == ReservationStatus.CONFIRMED || r.getStatus() == ReservationStatus.SEATED))
                .map(r -> r.getDepositAmount() != null ? r.getDepositAmount() : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("walletBalance", customer.getWalletBalance() != null ? customer.getWalletBalance() : BigDecimal.ZERO);
        out.put("pendingTopupTotal", pendingTopupTotal);
        out.put("approvedTopupTotal", approvedTopupTotal);
        out.put("heldDepositTotal", heldDepositTotal);
        out.put("bankId", vietQrBankId);
        out.put("bankName", vietQrBankName);
        out.put("accountNo", vietQrAccountNo);
        out.put("accountName", vietQrAccountName);
        out.put("topupExpiryMinutes", TOPUP_QR_EXPIRY_MINUTES);
        out.put("transactions", txs.stream().map(t -> toDto(t, now)).collect(Collectors.toList()));
        return out;
    }

    @Transactional
    public Map<String, Object> createTopUpRequest(Integer userId, BigDecimal rawAmount) {
        User customer = requireCustomer(userId);
        if (rawAmount == null) {
            throw new IllegalArgumentException("Please enter a top-up amount.");
        }
        BigDecimal amount = rawAmount.setScale(0, RoundingMode.HALF_UP);
        if (amount.compareTo(MIN_TOPUP_AMOUNT) < 0) {
            throw new IllegalArgumentException("Minimum wallet top-up is 50,000 VND.");
        }
        if (amount.compareTo(MAX_TOPUP_AMOUNT) > 0) {
            throw new IllegalArgumentException("Maximum single wallet top-up is 50,000,000 VND.");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        String txCode = generateUniqueTxCode("NAP-SAV-");
        LocalDateTime expiresAt = now.plusMinutes(TOPUP_QR_EXPIRY_MINUTES);

        WalletTransaction saved = walletTransactionRepository.saveAndFlush(WalletTransaction.builder()
                .txCode(txCode)
                .user(customer)
                .txType(WalletTransactionType.TOPUP)
                .paymentMethod(PaymentMethod.BANK_TRANSFER)
                .amount(amount)
                .status(WalletTransactionStatus.PENDING)
                .expiresAt(expiresAt)
                .customerNotified(false)
                .transferNote("VietQR wallet top-up (valid for 15 minutes)")
                .createdAt(now)
                .updatedAt(now)
                .build());

        return toDto(saved, now);
    }

    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public Map<String, Object> confirmTopUpTransferSent(Integer txId, Integer userId) {
        WalletTransaction tx = walletTransactionRepository.findByIdForUpdate(txId)
                .orElseThrow(() -> new IllegalArgumentException("Top-up request #" + txId + " not found."));
        if (userId == null || tx.getUser() == null || !tx.getUser().getUserId().equals(userId)) {
            throw new AppException(ErrorCode.FORBIDDEN, "You do not have permission to update this top-up request.");
        }
        if (tx.getTxType() != WalletTransactionType.TOPUP) {
            throw new IllegalArgumentException("Only wallet top-up transactions can be confirmed.");
        }
        if (tx.getStatus() != WalletTransactionStatus.PENDING) {
            throw new IllegalArgumentException("Top-up request " + tx.getTxCode() + " is already " + tx.getStatus() + ".");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        if (isExpired(tx, now)) {
            markExpired(tx, now);
            throw new IllegalArgumentException("Top-up QR code " + tx.getTxCode()
                    + " has expired after 15 minutes. Please generate a new QR code.");
        }

        tx.setCustomerNotified(true);
        tx.setTransferNote("Customer confirmed VietQR transfer — awaiting Admin verification");
        WalletTransaction saved = walletTransactionRepository.saveAndFlush(tx);
        return toDto(saved, now);
    }

    @Transactional
    public Map<String, Object> cancelTopUpRequest(Integer txId, Integer userId) {
        WalletTransaction tx = walletTransactionRepository.findByIdForUpdate(txId)
                .orElseThrow(() -> new IllegalArgumentException("Top-up request #" + txId + " not found."));
        if (userId == null || tx.getUser() == null || !tx.getUser().getUserId().equals(userId)) {
            throw new AppException(ErrorCode.FORBIDDEN, "You do not have permission to cancel this top-up request.");
        }
        if (tx.getTxType() != WalletTransactionType.TOPUP || tx.getStatus() != WalletTransactionStatus.PENDING) {
            throw new IllegalArgumentException("Only PENDING wallet top-up requests can be cancelled.");
        }
        tx.setStatus(WalletTransactionStatus.CANCELLED);
        tx.setRejectReason("Cancelled by customer");
        WalletTransaction saved = walletTransactionRepository.saveAndFlush(tx);
        return toDto(saved, LocalDateTime.now(clock));
    }

    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public Map<String, Object> approveTopUp(Integer txId, Integer adminUserId) {
        WalletTransaction tx = walletTransactionRepository.findByIdForUpdate(txId)
                .orElseThrow(() -> new IllegalArgumentException("Top-up request #" + txId + " not found."));
        if (tx.getTxType() != WalletTransactionType.TOPUP) {
            throw new IllegalArgumentException("Transaction #" + txId + " is not a top-up request.");
        }
        if (tx.getStatus() != WalletTransactionStatus.PENDING) {
            throw new IllegalArgumentException("Top-up request " + tx.getTxCode() + " is already " + tx.getStatus() + ".");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        if (isExpired(tx, now)) {
            markExpired(tx, now);
            throw new IllegalArgumentException("Top-up QR code " + tx.getTxCode()
                    + " has expired after 15 minutes and cannot be approved.");
        }

        return settleTopUp(tx, adminUserId, now, "Approved by Admin after bank statement verification");
    }

    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public SepayReconcileOutcome reconcileSepayTopUp(String txCode, BigDecimal paidAmount, String bankRef) {
        WalletTransaction tx = walletTransactionRepository.findFirstByTxCodeForUpdate(txCode).orElse(null);
        if (tx == null || tx.getTxType() != WalletTransactionType.TOPUP) {
            return new SepayReconcileOutcome("EXPIRED_OR_UNMATCHED", txCode, null,
                    "Wallet top-up request " + txCode + " was not found.");
        }
        if (tx.getStatus() == WalletTransactionStatus.APPROVED) {
            return new SepayReconcileOutcome("ALREADY_SETTLED", tx.getTxCode(), tx.getAmount(),
                    "Wallet top-up " + tx.getTxCode() + " was already approved.");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        if (tx.getStatus() == WalletTransactionStatus.PENDING && isExpired(tx, now)) {
            markExpired(tx, now);
            return new SepayReconcileOutcome("EXPIRED_OR_UNMATCHED", tx.getTxCode(), tx.getAmount(),
                    "Top-up QR code " + tx.getTxCode() + " expired after 15 minutes.");
        }
        if (tx.getStatus() != WalletTransactionStatus.PENDING) {
            return new SepayReconcileOutcome("EXPIRED_OR_UNMATCHED", tx.getTxCode(), tx.getAmount(),
                    "Top-up " + tx.getTxCode() + " is already " + tx.getStatus() + ".");
        }

        if (paidAmount == null || paidAmount.compareTo(tx.getAmount()) < 0) {
            String refSuffix = (bankRef != null && !bankRef.isBlank()) ? " (Ref: " + bankRef.trim() + ")" : "";
            tx.setTransferNote("SePay alert: received " + fmtVnd(paidAmount) + " < expected " + fmtVnd(tx.getAmount())
                    + refSuffix + " — awaiting Admin review");
            walletTransactionRepository.saveAndFlush(tx);
            return new SepayReconcileOutcome("AMOUNT_MISMATCH", tx.getTxCode(), tx.getAmount(),
                    "Transfer amount " + fmtVnd(paidAmount) + " is less than required " + fmtVnd(tx.getAmount()) + ".");
        }

        String refNote = (bankRef != null && !bankRef.isBlank())
                ? "Auto-verified via SePay " + vietQrBankName + " (Ref: " + bankRef.trim() + ")"
                : "Auto-verified via SePay " + vietQrBankName;
        settleTopUp(tx, null, now, refNote);
        return new SepayReconcileOutcome("MATCHED_WALLET_TOPUP", tx.getTxCode(), tx.getAmount(),
                "Wallet credited " + fmtVnd(tx.getAmount()) + " automatically via SePay.");
    }

    private Map<String, Object> settleTopUp(WalletTransaction tx, Integer adminUserId, LocalDateTime now, String note) {
        User customer = userRepository.findByIdForUpdate(tx.getUser().getUserId())
                .orElseThrow(() -> new IllegalArgumentException("Customer account not found."));
        User admin = adminUserId != null ? userRepository.findById(adminUserId).orElse(null) : null;

        BigDecimal before = customer.getWalletBalance() != null ? customer.getWalletBalance() : BigDecimal.ZERO;
        BigDecimal after = before.add(tx.getAmount());
        customer.setWalletBalance(after);
        userRepository.saveAndFlush(customer);

        tx.setBalanceBefore(before);
        tx.setBalanceAfter(after);
        tx.setStatus(WalletTransactionStatus.APPROVED);
        tx.setTransferNote(note);
        tx.setApprovedBy(admin);
        tx.setApprovedAt(now);
        WalletTransaction saved = walletTransactionRepository.saveAndFlush(tx);
        return toDto(saved, now);
    }

    private String fmtVnd(BigDecimal amount) {
        long val = amount != null ? Math.max(0L, amount.longValue()) : 0L;
        return String.format("%,d VND", val);
    }

    @Transactional
    public Map<String, Object> rejectTopUp(Integer txId, Integer adminUserId, String reason) {
        WalletTransaction tx = walletTransactionRepository.findByIdForUpdate(txId)
                .orElseThrow(() -> new IllegalArgumentException("Top-up request #" + txId + " not found."));
        if (tx.getTxType() != WalletTransactionType.TOPUP) {
            throw new IllegalArgumentException("Transaction #" + txId + " is not a top-up request.");
        }
        if (tx.getStatus() != WalletTransactionStatus.PENDING) {
            throw new IllegalArgumentException("Top-up request " + tx.getTxCode() + " is already " + tx.getStatus() + ".");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        User admin = adminUserId != null ? userRepository.findById(adminUserId).orElse(null) : null;
        String cleanReason = (reason != null && !reason.isBlank())
                ? reason.trim()
                : "Transfer not received on MBBank statement";

        tx.setStatus(WalletTransactionStatus.REJECTED);
        tx.setRejectReason(cleanReason);
        tx.setApprovedBy(admin);
        tx.setApprovedAt(now);
        WalletTransaction saved = walletTransactionRepository.saveAndFlush(tx);
        return toDto(saved, now);
    }

    /**
     * Trừ tiền thật từ Ví khi đặt cọc bàn / đặt món trước (khóa PESSIMISTIC_WRITE chống bấm 2 tab đồng thời).
     */
    @Transactional
    public WalletTransaction debitForBookingDeposit(Integer userId, BigDecimal amount, Reservation reservation, String note) {
        if (userId == null) {
            throw new IllegalArgumentException("Please sign in to pay booking deposit with your Savora Wallet.");
        }
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Deposit debit amount must be positive.");
        }
        User customer = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new IllegalArgumentException("Customer account not found."));
        BigDecimal before = customer.getWalletBalance() != null ? customer.getWalletBalance() : BigDecimal.ZERO;
        if (before.compareTo(amount) < 0) {
            BigDecimal missing = amount.subtract(before);
            throw new IllegalArgumentException("Insufficient wallet balance. Available: "
                    + String.format("%,d", before.longValue()) + " VND, required deposit: "
                    + String.format("%,d", amount.longValue()) + " VND (short "
                    + String.format("%,d", missing.longValue()) + " VND). Please top up via VietQR or pay deposit directly by VietQR.");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        BigDecimal after = before.subtract(amount);
        customer.setWalletBalance(after);
        userRepository.saveAndFlush(customer);

        return walletTransactionRepository.saveAndFlush(WalletTransaction.builder()
                .txCode(generateUniqueTxCode("WLT-SAV-"))
                .user(customer)
                .txType(WalletTransactionType.DEPOSIT_HOLD)
                .paymentMethod(PaymentMethod.WALLET)
                .amount(amount)
                .balanceBefore(before)
                .balanceAfter(after)
                .status(WalletTransactionStatus.APPROVED)
                .customerNotified(true)
                .transferNote(note)
                .reservation(reservation)
                .approvedAt(now)
                .createdAt(now)
                .updatedAt(now)
                .build());
    }

    /**
     * Hoàn tiền cọc về Ví khách hàng khi hủy bàn sớm >= 2 giờ.
     */
    @Transactional
    public WalletTransaction creditDepositRefund(Integer userId, BigDecimal amount, Reservation reservation, String note) {
        if (userId == null || amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        User customer = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new IllegalArgumentException("Customer account not found."));
        BigDecimal before = customer.getWalletBalance() != null ? customer.getWalletBalance() : BigDecimal.ZERO;
        BigDecimal after = before.add(amount);
        customer.setWalletBalance(after);
        userRepository.saveAndFlush(customer);

        LocalDateTime now = LocalDateTime.now(clock);
        return walletTransactionRepository.saveAndFlush(WalletTransaction.builder()
                .txCode(generateUniqueTxCode("REF-SAV-"))
                .user(customer)
                .txType(WalletTransactionType.DEPOSIT_REFUND)
                .paymentMethod(PaymentMethod.WALLET)
                .amount(amount)
                .balanceBefore(before)
                .balanceAfter(after)
                .status(WalletTransactionStatus.APPROVED)
                .customerNotified(true)
                .transferNote(note)
                .reservation(reservation)
                .approvedAt(now)
                .createdAt(now)
                .updatedAt(now)
                .build());
    }

    @Transactional
    public int expireOverdueTopUps(LocalDateTime referenceNow) {
        LocalDateTime now = referenceNow != null ? referenceNow : LocalDateTime.now(clock);
        return expireStalePendingTopUps(now);
    }

    private int expireStalePendingTopUps(LocalDateTime now) {
        List<WalletTransaction> overdue = walletTransactionRepository.findByTxTypeAndStatusAndExpiresAtBefore(
                WalletTransactionType.TOPUP,
                WalletTransactionStatus.PENDING,
                now.plusNanos(1)
        );
        int count = 0;
        for (WalletTransaction tx : overdue) {
            if (isExpired(tx, now)) {
                markExpired(tx, now);
                count++;
            }
        }
        return count;
    }

    private boolean isExpired(WalletTransaction tx, LocalDateTime now) {
        return tx.getExpiresAt() != null && !now.isBefore(tx.getExpiresAt());
    }

    private void markExpired(WalletTransaction tx, LocalDateTime now) {
        tx.setStatus(WalletTransactionStatus.EXPIRED);
        tx.setRejectReason("Expired after 15 minutes");
        tx.setApprovedAt(now);
        walletTransactionRepository.saveAndFlush(tx);
    }

    private User requireCustomer(Integer userId) {
        if (userId == null) {
            throw new AppException(ErrorCode.UNAUTHORIZED, "Please sign in to access your Savora Wallet.");
        }
        return userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User account not found."));
    }

    private String generateUniqueTxCode(String prefix) {
        return prefix + ThreadLocalRandom.current().nextInt(100000, 999999);
    }

    public Map<String, Object> toDto(WalletTransaction tx, LocalDateTime now) {
        User owner = tx.getUser();
        Long expiresInSeconds = null;
        if (tx.getStatus() == WalletTransactionStatus.PENDING && tx.getExpiresAt() != null) {
            expiresInSeconds = Math.max(0L, Duration.between(now, tx.getExpiresAt()).getSeconds());
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("txId", tx.getTxId());
        m.put("txCode", tx.getTxCode());
        m.put("txType", tx.getTxType().name());
        m.put("paymentMethod", tx.getPaymentMethod().name());
        m.put("amount", tx.getAmount());
        m.put("balanceBefore", tx.getBalanceBefore());
        m.put("balanceAfter", tx.getBalanceAfter());
        m.put("status", tx.getStatus().name());
        m.put("expiresAt", tx.getExpiresAt() != null ? tx.getExpiresAt().format(DT_FMT) : null);
        m.put("expiresInSeconds", expiresInSeconds);
        m.put("customerNotified", Boolean.TRUE.equals(tx.getCustomerNotified()));
        m.put("transferNote", tx.getTransferNote());
        m.put("rejectReason", tx.getRejectReason());
        m.put("reservationCode", tx.getReservation() != null ? tx.getReservation().getReservationCode() : null);
        m.put("userId", owner != null ? owner.getUserId() : null);
        m.put("customerName", owner != null ? (owner.getFirstName() + " " + owner.getLastName()).trim() : "");
        m.put("customerPhone", owner != null ? owner.getPhone() : null);
        m.put("customerEmail", owner != null ? owner.getEmail() : null);
        m.put("customerWalletBalance", owner != null && owner.getWalletBalance() != null ? owner.getWalletBalance() : BigDecimal.ZERO);
        m.put("vietQrUrl", tx.getTxType() == WalletTransactionType.TOPUP
                ? buildVietQrUrl(vietQrBankId, vietQrAccountNo, vietQrAccountName, tx.getAmount(), tx.getTxCode())
                : null);
        m.put("createdAt", tx.getCreatedAt() != null ? tx.getCreatedAt().format(DT_FMT) : null);
        return m;
    }
}
