package vn.edu.fpt.savora.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;
import vn.edu.fpt.savora.enums.OrderStatus;
import vn.edu.fpt.savora.enums.OrderType;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "restaurant_orders",
        indexes = {
                @Index(name = "idx_orders_table_status", columnList = "table_id, status, order_type"),
                @Index(name = "idx_orders_customer_created", columnList = "customer_id, created_at"),
                @Index(name = "idx_orders_reservation", columnList = "reservation_id")
        }
)
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RestaurantOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "order_id")
    private Integer orderId;

    @Column(name = "order_code", nullable = false, unique = true, length = 50)
    private String orderCode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id")
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private User customer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "staff_id")
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private User staff;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "table_id")
    private DiningTable diningTable;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reservation_id")
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private Reservation reservation;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "voucher_id")
    private Voucher voucher;

    // Đánh dấu nhân viên đã chủ động gỡ voucher khỏi đơn, tránh fallback tự gắn lại từ reservation
    @Column(name = "voucher_detached", nullable = false)
    @Builder.Default
    private Boolean voucherDetached = false;

    // Dịp sự kiện áp dụng giảm giá trên đơn (vd: Birthday, Anniversary; "NONE" nếu thu ngân đã gỡ)
    @Column(name = "event_occasion", length = 100)
    private String eventOccasion;

    @Enumerated(EnumType.STRING)
    @Column(name = "order_type", nullable = false)
    @Builder.Default
    private OrderType orderType = OrderType.DINE_IN;

    @Column(name = "subtotal_amount", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal subtotalAmount = BigDecimal.ZERO;

    @Column(name = "discount_amount", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "tax_amount", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal taxAmount = BigDecimal.ZERO;

    @Column(name = "total_amount", nullable = false, precision = 12, scale = 2)
    @Builder.Default
    private BigDecimal totalAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    @Builder.Default
    private OrderStatus status = OrderStatus.OPEN;

    @Column(name = "note", length = 500)
    private String note;

    @Column(name = "payment_qr_amount", precision = 12, scale = 2)
    private BigDecimal paymentQrAmount;

    @Column(name = "payment_qr_expires_at")
    private LocalDateTime paymentQrExpiresAt;

    @Column(name = "closed_at")
    private LocalDateTime closedAt;

    @Column(name = "created_at", updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    @PrePersist
    protected void onCreate() {
        if (this.orderType == OrderType.TAKEAWAY) {
            this.diningTable = null;
        }
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        if (this.orderType == OrderType.TAKEAWAY) {
            this.diningTable = null;
        }
        this.updatedAt = LocalDateTime.now();
    }
}
