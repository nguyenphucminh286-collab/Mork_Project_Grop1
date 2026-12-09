package vn.edu.fpt.savora.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class QrTableSessionResponse {

    // 1. Dining Table Details
    private Integer tableId;
    private String tableCode;
    private String qrToken;
    private String tableName;
    private String area;
    private Integer capacity;
    private String tableStatus;
    private String tableNote;

    // 2. Active Serving Mode & Walk-in (>=60m buffer rule) State
    private String servingMode; // "WALK_IN" | "BOOKING" | "IDLE"
    private boolean walkInAllowed;
    private String walkInStatusReason;
    private Long minutesUntilNextBooking;
    private String nextBookingCode;
    private String nextBookingTimeSlot;
    private String nextBookingCustomerName;

    // 3. Linked Booking Details (only populated when servingMode == "BOOKING")
    private Integer reservationId;
    private String reservationCode;
    private String reservedCustomerName;
    private String reservedCustomerPhone;
    private String reservedTimeSlot;
    private Integer reservedGuestCount;
    private String reservedVoucherCode;
    private Integer reservedDiscountPercent;
    private String reservedOccasion;
    private String reservedSpecialRequest;
    private String orderNote;
    private List<TableReservationItemDto> tableReservations;

    // 3. Active Dine-In Order & Running Bill
    private Integer orderId;
    private String orderCode;
    private String orderStatus;
    private String appliedVoucherCode;
    private Integer appliedDiscountPercent;
    private BigDecimal voucherMinOrderValue;
    private BigDecimal voucherMaxDiscountAmount;
    private BigDecimal voucherDiscountAmount;
    private String eventOccasion;
    private Integer eventDiscountPercent;
    private String eventDiscountLabel;
    private BigDecimal eventDiscountAmount;
    private BigDecimal subtotalAmount;
    private BigDecimal discountAmount;
    private BigDecimal taxAmount;
    private BigDecimal totalAmount;
    private BigDecimal depositPaidAmount;
    private BigDecimal remainingBalanceDue;
    private String paymentQrExpiresAt;
    private Long paymentQrExpiresInSeconds;
    private List<QrOrderedItemDto> placedItems;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class QrOrderedItemDto {
        private Integer orderItemId;
        private Integer dishId;
        private String dishName;
        private String thumbnailUrl;
        private Integer quantity;
        private BigDecimal unitPrice;
        private BigDecimal lineTotal;
        private String note;
        private String itemStatus;
        private String orderedAt;
        private Integer myRating;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class TableReservationItemDto {
        private Integer reservationId;
        private String reservationCode;
        private String customerName;
        private String customerPhone;
        private String reservationDate;
        private String timeSlot;
        private Integer guestCount;
        private Integer adultCount;
        private Integer childCount;
        private String occasion;
        private String specialRequest;
        private String voucherCode;
        private Integer discountPercent;
        private String status;
        private String cancelReason;
        private Long minutesUntilStart;
        private boolean canCheckIn;
        private boolean canMarkNoShow;
    }
}
