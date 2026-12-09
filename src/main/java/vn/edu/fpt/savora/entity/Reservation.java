package vn.edu.fpt.savora.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import vn.edu.fpt.savora.enums.DepositStatus;
import vn.edu.fpt.savora.enums.ReservationStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Entity
@Table(
        name = "reservations",
        indexes = {
                @Index(name = "idx_reservations_conflict", columnList = "table_id, reservation_date, status, reservation_time, end_time"),
                @Index(name = "idx_reservations_date_time", columnList = "reservation_date, reservation_time"),
                @Index(name = "idx_reservations_customer", columnList = "customer_id, reservation_date"),
                @Index(name = "idx_reservations_pending_exp", columnList = "status, pending_expires_at")
        }
)
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Reservation {

    public static final int DEFAULT_DURATION_MINUTES = 120;
    public static final int DEFAULT_PENDING_EXPIRATION_MINUTES = 15;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "reservation_id")
    private Integer reservationId;

    @Column(name = "reservation_code", nullable = false, unique = true, length = 50)
    private String reservationCode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id")
    private User customer;

    @Column(name = "customer_name", nullable = false, length = 150)
    private String customerName;

    @Column(name = "customer_phone", nullable = false, length = 20)
    private String customerPhone;

    @Column(name = "customer_email", length = 150)
    private String customerEmail;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "table_id")
    private DiningTable diningTable;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "voucher_id")
    private Voucher voucher;

    @Column(name = "preferred_area", length = 100)
    private String preferredArea;

    @Column(name = "occasion", length = 100)
    private String occasion;

    @Column(name = "reservation_date", nullable = false)
    private LocalDate reservationDate;

    @Column(name = "reservation_time", nullable = false)
    private LocalTime reservationTime;

    @Column(name = "duration_minutes", nullable = false)
    @Builder.Default
    private Integer durationMinutes = DEFAULT_DURATION_MINUTES;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    @Column(name = "adult_count", nullable = false)
    @Builder.Default
    private Integer adultCount = 2;

    @Column(name = "child_count", nullable = false)
    @Builder.Default
    private Integer childCount = 0;

    @Column(name = "guest_count", nullable = false)
    @Builder.Default
    private Integer guestCount = 2;

    @Column(name = "special_request", length = 500)
    private String specialRequest;

    @Column(name = "cancel_reason", length = 255)
    private String cancelReason;

    // Thông tin tiền cọc giữ bàn VIP / nhóm đông / đặt món trước (P1-DEPOSIT)
    @Column(name = "deposit_amount", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal depositAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "deposit_status", nullable = false, length = 30)
    @Builder.Default
    private DepositStatus depositStatus = DepositStatus.NOT_REQUIRED;

    @Column(name = "pre_order_total", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal preOrderTotal = BigDecimal.ZERO;

    @Column(name = "pre_order_summary", length = 1000)
    private String preOrderSummary;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    @Builder.Default
    private ReservationStatus status = ReservationStatus.PENDING;

    @Column(name = "pending_expires_at")
    private LocalDateTime pendingExpiresAt;

    @Column(name = "customer_notified", nullable = false)
    @Builder.Default
    private Boolean customerNotified = false;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * Calculate expected reservation end time
     */
    public LocalTime calculateEndTime() {
        int duration = (this.durationMinutes != null && this.durationMinutes > 0)
                ? this.durationMinutes
                : DEFAULT_DURATION_MINUTES;
        return this.reservationTime != null ? this.reservationTime.plusMinutes(duration) : null;
    }

    /**
     * Check if two reservations on the same date overlap:
     * [startA, endA) overlaps with [startB, endB) <=> startA < endB && endA > startB
     */
    public boolean overlapsWith(LocalTime requestedStart, int requestedDurationMinutes) {
        LocalTime existingEnd = this.endTime != null ? this.endTime : calculateEndTime();
        LocalTime requestedEnd = requestedStart.plusMinutes(
                requestedDurationMinutes > 0 ? requestedDurationMinutes : DEFAULT_DURATION_MINUTES
        );
        return this.reservationTime.isBefore(requestedEnd) && existingEnd.isAfter(requestedStart);
    }

    @PrePersist
    protected void onCreate() {
        if (this.adultCount == null || this.adultCount <= 0) {
            this.adultCount = 2;
        }
        if (this.childCount == null || this.childCount < 0) {
            this.childCount = 0;
        }
        this.guestCount = this.adultCount + this.childCount;
        if (this.durationMinutes == null || this.durationMinutes <= 0) {
            this.durationMinutes = DEFAULT_DURATION_MINUTES;
        }
        this.endTime = calculateEndTime();
        if (this.status == ReservationStatus.PENDING && this.pendingExpiresAt == null) {
            this.pendingExpiresAt = LocalDateTime.now().plusMinutes(DEFAULT_PENDING_EXPIRATION_MINUTES);
        }
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        if (this.adultCount == null || this.adultCount <= 0) {
            this.adultCount = 2;
        }
        if (this.childCount == null || this.childCount < 0) {
            this.childCount = 0;
        }
        this.guestCount = this.adultCount + this.childCount;
        if (this.durationMinutes == null || this.durationMinutes <= 0) {
            this.durationMinutes = DEFAULT_DURATION_MINUTES;
        }
        this.endTime = calculateEndTime();
        this.updatedAt = LocalDateTime.now();
    }
}
