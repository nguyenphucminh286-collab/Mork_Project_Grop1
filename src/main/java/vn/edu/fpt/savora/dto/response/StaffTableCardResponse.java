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
public class StaffTableCardResponse {
    private Integer tableId;
    private String tableCode;
    private String qrToken;
    private String tableName;
    private String area;
    private Integer capacity;
    private String status;
    private String note;

    // Active serving mode & Walk-in (>=60m rule) availability
    private String servingMode; // "WALK_IN" | "BOOKING" | "IDLE"
    private boolean walkInAllowed;
    private String walkInStatusReason;
    private Long minutesUntilNextBooking;
    private String nextBookingCode;
    private String nextBookingTimeSlot;
    private String nextBookingCustomerName;

    // Currently linked booking summary (only populated when servingMode == "BOOKING")
    private Integer reservationId;
    private String reservationCode;
    private String reservedCustomerName;
    private String reservedCustomerPhone;
    private String reservedTimeSlot;
    private Integer reservedGuestCount;
    private String reservationStatus;
    private String reservedOccasion;
    private String reservedSpecialRequest;
    private String orderNote;
    private int totalBookingsCount;
    private List<QrTableSessionResponse.TableReservationItemDto> tableReservations;

    // Active order summary (if any)
    private Integer orderId;
    private String orderCode;
    private String eventOccasion;
    private Integer eventDiscountPercent;
    private BigDecimal subtotalAmount;
    private BigDecimal discountAmount;
    private BigDecimal totalAmount;
    private int totalItemsCount;
    private int pendingItemsCount;
    private int cookingItemsCount;
    private int readyItemsCount;
    private int servedItemsCount;
}
