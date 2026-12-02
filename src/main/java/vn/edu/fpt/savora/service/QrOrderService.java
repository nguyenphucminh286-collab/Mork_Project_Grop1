package vn.edu.fpt.savora.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.fpt.savora.dto.request.QrOrderSubmitRequest;
import vn.edu.fpt.savora.dto.response.ChefKitchenItemResponse;
import vn.edu.fpt.savora.dto.response.QrTableSessionResponse;
import vn.edu.fpt.savora.dto.response.StaffTableCardResponse;
import vn.edu.fpt.savora.entity.*;
import vn.edu.fpt.savora.enums.*;
import vn.edu.fpt.savora.repository.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class QrOrderService {

    private static final List<OrderStatus> ACTIVE_ORDER_STATUSES = List.of(
            OrderStatus.OPEN,
            OrderStatus.PREPARING,
            OrderStatus.SERVED
    );

    private static final List<ReservationStatus> TODAY_ACTIVE_RES_STATUSES = List.of(
            ReservationStatus.PENDING,
            ReservationStatus.CONFIRMED,
            ReservationStatus.SEATED
    );

    private static final int WALK_IN_MIN_BUFFER_MINUTES = 60;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    private final DiningTableRepository diningTableRepository;
    private final RestaurantOrderRepository restaurantOrderRepository;
    private final OrderItemRepository orderItemRepository;
    private final ReservationRepository reservationRepository;
    private final DishRepository dishRepository;
    private final VoucherRepository voucherRepository;
    private final UserRepository userRepository;
    private final PaymentRepository paymentRepository;
    private final ReviewRepository reviewRepository;

    private Clock clock = Clock.systemDefaultZone();

    void setClock(Clock clock) {
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
    }

    @Transactional(readOnly = true)
    public List<StaffTableCardResponse> getAllTablesForStaffDashboard() {
        List<DiningTable> tables = diningTableRepository.findAllByOrderByTableCodeAsc();
        LocalDateTime now = LocalDateTime.now(clock);
        return tables.stream().map(table -> {
            RestaurantOrder activeOrder = findActiveOrderSafely(table.getTableId());
            Reservation linkedRes = resolveLinkedReservation(table, activeOrder);
            String servingMode = resolveServingMode(table, activeOrder, linkedRes);
            WalkInEvaluation walkin = evaluateWalkInEligibility(table, activeOrder, now);
            List<QrTableSessionResponse.TableReservationItemDto> allTableRes = findAllTableReservationDtos(table.getTableId(), now);

            int totalItems = 0, pendingCount = 0, cookingCount = 0, readyCount = 0, servedCount = 0;
            if (activeOrder != null) {
                List<OrderItem> items = orderItemRepository.findByOrder_OrderIdOrderByCreatedAtDesc(activeOrder.getOrderId());
                for (OrderItem i : items) {
                    if (i.getItemStatus() == OrderItemStatus.CANCELLED) continue;
                    int qty = i.getQuantity() != null ? i.getQuantity() : 1;
                    totalItems += qty;
                    if (i.getItemStatus() == OrderItemStatus.PENDING) pendingCount += qty;
                    else if (i.getItemStatus() == OrderItemStatus.COOKING) cookingCount += qty;
                    else if (i.getItemStatus() == OrderItemStatus.READY) readyCount += qty;
                    else if (i.getItemStatus() == OrderItemStatus.SERVED) servedCount += qty;
                }
            }

            String timeSlot = formatSlot(linkedRes);
            String nextSlot = formatSlot(walkin.nextBooking);

            BigDecimal effectiveTotal = activeOrder != null ? activeOrder.getTotalAmount() : BigDecimal.ZERO;
            if (activeOrder != null && activeOrder.getVoucher() == null
                    && linkedRes != null && linkedRes.getVoucher() != null && isVoucherUsable(linkedRes.getVoucher())) {
                BigDecimal sub = activeOrder.getSubtotalAmount() != null ? activeOrder.getSubtotalAmount() : BigDecimal.ZERO;
                BigDecimal disc = calculateVoucherDiscount(sub, linkedRes.getVoucher());
                effectiveTotal = sub.subtract(disc).max(BigDecimal.ZERO);
            }

            return StaffTableCardResponse.builder()
                    .tableId(table.getTableId())
                    .tableCode(table.getTableCode())
                    .tableName(table.getTableName())
                    .area(table.getArea())
                    .capacity(table.getCapacity())
                    .status(resolveDisplayTableStatus(table, activeOrder, walkin))
                    .note(table.getNote())
                    .servingMode(servingMode)
                    .walkInAllowed(walkin.allowed)
                    .walkInStatusReason(walkin.reason)
                    .minutesUntilNextBooking(walkin.minutesUntilNextBooking)
                    .nextBookingCode(walkin.nextBooking != null ? walkin.nextBooking.getReservationCode() : null)
                    .nextBookingTimeSlot(!nextSlot.isEmpty() ? nextSlot : null)
                    .nextBookingCustomerName(walkin.nextBooking != null ? walkin.nextBooking.getCustomerName() : null)
                    .reservationId(linkedRes != null ? linkedRes.getReservationId() : null)
                    .reservationCode(linkedRes != null ? linkedRes.getReservationCode() : null)
                    .reservedCustomerName(linkedRes != null ? linkedRes.getCustomerName() : null)
                    .reservedCustomerPhone(linkedRes != null ? linkedRes.getCustomerPhone() : null)
                    .reservedTimeSlot(timeSlot)
                    .reservedGuestCount(linkedRes != null ? linkedRes.getGuestCount() : null)
                    .reservationStatus(linkedRes != null ? linkedRes.getStatus().name() : null)
                    .reservedOccasion(linkedRes != null ? linkedRes.getOccasion() : null)
                    .reservedSpecialRequest(linkedRes != null ? linkedRes.getSpecialRequest() : null)
                    .orderNote(activeOrder != null ? activeOrder.getNote() : null)
                    .totalBookingsCount(allTableRes.size())
                    .tableReservations(allTableRes)
                    .orderId(activeOrder != null ? activeOrder.getOrderId() : null)
                    .orderCode(activeOrder != null ? activeOrder.getOrderCode() : null)
                    .totalAmount(effectiveTotal)
                    .totalItemsCount(totalItems)
                    .pendingItemsCount(pendingCount)
                    .cookingItemsCount(cookingCount)
                    .readyItemsCount(readyCount)
                    .servedItemsCount(servedCount)
                    .build();
        }).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public QrTableSessionResponse getTableSession(String tableCode) {
        DiningTable table = resolveTable(tableCode);
        RestaurantOrder activeOrder = findActiveOrderSafely(table.getTableId());
        return buildSessionResponse(table, activeOrder);
    }

    @Transactional
    public QrTableSessionResponse submitQrOrder(QrOrderSubmitRequest req, Integer sessionUserId) {
        return submitQrOrder(req, sessionUserId, false);
    }

    @Transactional
    public QrTableSessionResponse submitQrOrder(QrOrderSubmitRequest req, Integer sessionUserId, boolean initiatedByStaff) {
        String code = req.getTableCode() != null ? req.getTableCode().trim() : "T1-B01";
        // Khóa dòng bàn trước khi kiểm tra/tạo đơn để chống 2 request đồng thời tạo 2 đơn OPEN
        DiningTable table = lockTableByCode(code, "Dining table " + code + " not found.");

        if (table.getStatus() == TableStatus.MAINTENANCE) {
            throw new IllegalArgumentException("Table " + table.getTableCode() + " is currently under maintenance.");
        }
        if (table.getStatus() == TableStatus.CLEANING) {
            throw new IllegalArgumentException("Table " + table.getTableCode() + " is currently being sanitized by staff. Please wait a moment.");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        RestaurantOrder order = findActiveOrderForWrite(table.getTableId());
        Reservation linkedRes = resolveLinkedReservation(table, order);

        // If no order exists yet and table is still idle, only allow auto-opening as Walk-in when >= 60m away from next booking
        if (order == null && linkedRes == null) {
            WalkInEvaluation walkin = evaluateWalkInEligibility(table, null, now);
            if (!walkin.allowed) {
                if (initiatedByStaff && walkin.nextBooking != null) {
                    throw new IllegalArgumentException(
                            "Walk-in is locked on Table " + table.getTableCode() + " (< 60 mins to booking "
                                    + walkin.nextBooking.getReservationCode() + " at "
                                    + walkin.nextBooking.getReservationTime().format(TIME_FMT)
                                    + "). Please select Serve This Booking or Mark No-Show in the Guest & Bookings tab first."
                    );
                }
                throw new IllegalArgumentException(walkin.reason);
            }
        }

        if (table.getStatus() != TableStatus.OCCUPIED) {
            table.setStatus(TableStatus.OCCUPIED);
            diningTableRepository.save(table);
        }

        User customer = null;
        if (sessionUserId != null) {
            customer = userRepository.findById(sessionUserId).orElse(null);
        } else if (linkedRes != null && linkedRes.getCustomer() != null) {
            customer = linkedRes.getCustomer();
        }

        Voucher voucher = null;
        if (initiatedByStaff && req.getVoucherCode() != null && !req.getVoucherCode().isBlank()) {
            voucher = resolveUsableVoucher(req.getVoucherCode());
        } else if (order != null && order.getVoucher() != null) {
            voucher = order.getVoucher();
        } else if (linkedRes != null && linkedRes.getVoucher() != null && isVoucherUsable(linkedRes.getVoucher())) {
            voucher = linkedRes.getVoucher();
        }

        if (order == null) {
            order = createEmptyDineInOrder(table, linkedRes, customer, null, voucher, req.getOrderNote());
        } else {
            if (linkedRes != null && order.getReservation() == null) {
                order.setReservation(linkedRes);
            }
            if (voucher != null && ((initiatedByStaff && req.getVoucherCode() != null && !req.getVoucherCode().isBlank()) || order.getVoucher() == null)) {
                order.setVoucher(voucher);
            }
            if (customer != null && order.getCustomer() == null) {
                order.setCustomer(customer);
            }
            if (req.getOrderNote() != null && !req.getOrderNote().isBlank()) {
                order.setNote(req.getOrderNote().trim());
            }
            order = restaurantOrderRepository.saveAndFlush(order);
        }

        for (QrOrderSubmitRequest.QrCartItemRequest itemReq : req.getItems()) {
            Dish dish = dishRepository.findById(itemReq.getDishId())
                    .orElseThrow(() -> new IllegalArgumentException("Dish #" + itemReq.getDishId() + " not found."));
            if (dish.getStatus() != DishStatus.AVAILABLE) {
                throw new IllegalArgumentException("Dish '" + dish.getDishName() + "' is currently unavailable.");
            }
            BigDecimal unitPrice = dish.getDiscountPrice() != null ? dish.getDiscountPrice() : dish.getPrice();
            OrderItem orderItem = OrderItem.builder()
                    .order(order)
                    .dish(dish)
                    .quantity(itemReq.getQuantity())
                    .unitPrice(unitPrice)
                    .note(itemReq.getNote() != null && !itemReq.getNote().isBlank() ? itemReq.getNote().trim() : null)
                    .itemStatus(OrderItemStatus.PENDING)
                    .build();
            orderItemRepository.save(orderItem);
        }
        orderItemRepository.flush();

        recalculateOrderTotals(order);
        RestaurantOrder savedOrder = restaurantOrderRepository.saveAndFlush(order);

        return buildSessionResponse(table, savedOrder);
    }

    /**
     * Waiter (STAFF) removes a dish that is still in PENDING status if the guest changes their mind
     */
    @Transactional
    public QrTableSessionResponse removePendingOrderItem(Integer orderItemId) {
        OrderItem item = orderItemRepository.findById(orderItemId)
                .orElseThrow(() -> new IllegalArgumentException("Ordered dish item #" + orderItemId + " not found."));

        if (item.getItemStatus() != OrderItemStatus.PENDING) {
            throw new IllegalArgumentException("Cannot remove '" + item.getDish().getDishName()
                    + "' because its status is already " + item.getItemStatus() + ". Only PENDING dishes can be removed.");
        }

        RestaurantOrder order = item.getOrder();
        DiningTable table = order.getDiningTable();
        if (table != null && table.getTableId() != null) {
            table = diningTableRepository.findByIdForUpdate(table.getTableId()).orElse(table);
        }

        orderItemRepository.delete(item);
        orderItemRepository.flush();

        recalculateOrderTotals(order);
        RestaurantOrder savedOrder = restaurantOrderRepository.saveAndFlush(order);

        return buildSessionResponse(table, savedOrder);
    }

    /**
     * Waiter (STAFF) marks a dish as SERVED after bringing it to the guest's table
     */
    @Transactional
    public QrTableSessionResponse markOrderItemServed(Integer orderItemId) {
        OrderItem item = orderItemRepository.findById(orderItemId)
                .orElseThrow(() -> new IllegalArgumentException("Ordered dish item #" + orderItemId + " not found."));

        if (item.getItemStatus() != OrderItemStatus.READY) {
            throw new IllegalArgumentException("Only READY dishes (finished by the Chef) can be marked as SERVED.");
        }

        RestaurantOrder order = item.getOrder();
        DiningTable table = order.getDiningTable();
        if (table != null && table.getTableId() != null) {
            table = diningTableRepository.findByIdForUpdate(table.getTableId()).orElse(table);
        }

        item.setItemStatus(OrderItemStatus.SERVED);
        orderItemRepository.saveAndFlush(item);

        return buildSessionResponse(table, order);
    }

    /**
     * Legacy overload preserved for compatibility.
     */
    @Transactional
    public QrTableSessionResponse updateTableStatusByWaiter(String tableCode, String action) {
        return updateTableStatusByWaiter(tableCode, action, null, null);
    }

    /**
     * Waiter (STAFF) explicitly chooses who to serve at a table (SEAT_WALKIN or SEAT_BOOKING),
     * marks due/missed bookings as MARK_NO_SHOW, releases empty seatings (CANCEL_SEATING),
     * or toggles CLEANING/AVAILABLE states.
     */
    @Transactional
    public QrTableSessionResponse updateTableStatusByWaiter(String tableCode, String action, Integer reservationId, Integer staffUserId) {
        DiningTable table = lockTableByCode(tableCode, "Table " + tableCode + " not found.");

        LocalDateTime now = LocalDateTime.now(clock);
        String normalizedAction = action != null ? action.trim().toUpperCase() : "";
        if ("SEAT_GUEST".equals(normalizedAction)) {
            normalizedAction = reservationId != null ? "SEAT_BOOKING" : "SEAT_WALKIN";
        }

        RestaurantOrder activeOrder = findActiveOrderForWrite(table.getTableId());
        User staffUser = staffUserId != null ? userRepository.findById(staffUserId).orElse(null) : null;

        switch (normalizedAction) {
            case "SEAT_WALKIN" -> {
                if (table.getStatus() == TableStatus.MAINTENANCE) {
                    throw new IllegalArgumentException("Table " + table.getTableCode() + " is currently under maintenance.");
                }
                if (table.getStatus() == TableStatus.CLEANING) {
                    throw new IllegalArgumentException("Complete table cleaning before seating a Walk-in Guest.");
                }
                if (activeOrder != null && activeOrder.getReservation() != null) {
                    Reservation prevRes = activeOrder.getReservation();
                    if (!findBillableItems(activeOrder.getOrderId()).isEmpty()) {
                        throw new IllegalArgumentException("Table " + table.getTableCode() + " already has dishes ordered for booking "
                                + prevRes.getReservationCode() + ". Complete checkout or remove PENDING items first.");
                    }
                    if (prevRes.getStatus() == ReservationStatus.SEATED) {
                        prevRes.setStatus(ReservationStatus.CONFIRMED);
                        reservationRepository.saveAndFlush(prevRes);
                    }
                    activeOrder.setReservation(null);
                    activeOrder.setVoucher(null);
                    activeOrder.setCustomer(null);
                }

                WalkInEvaluation walkin = evaluateWalkInEligibility(table, activeOrder, now);
                if (!walkin.allowed) {
                    throw new IllegalArgumentException(walkin.reason);
                }

                table.setStatus(TableStatus.OCCUPIED);
                diningTableRepository.saveAndFlush(table);

                if (activeOrder == null) {
                    activeOrder = createEmptyDineInOrder(table, null, null, staffUser, null, null);
                } else {
                    recalculateOrderTotals(activeOrder);
                    activeOrder = restaurantOrderRepository.saveAndFlush(activeOrder);
                }
            }
            case "SEAT_BOOKING" -> {
                if (reservationId == null) {
                    throw new IllegalArgumentException("Please select a specific booking to serve.");
                }
                if (table.getStatus() == TableStatus.MAINTENANCE) {
                    throw new IllegalArgumentException("Table " + table.getTableCode() + " is currently under maintenance.");
                }
                if (table.getStatus() == TableStatus.CLEANING) {
                    throw new IllegalArgumentException("Complete table cleaning before checking in a reservation.");
                }

                Reservation target = reservationRepository.findById(reservationId)
                        .orElseThrow(() -> new IllegalArgumentException("Booking #" + reservationId + " not found."));
                if (target.getDiningTable() == null || !target.getDiningTable().getTableId().equals(table.getTableId())) {
                    throw new IllegalArgumentException("Booking " + target.getReservationCode() + " is not assigned to Table " + table.getTableCode() + ".");
                }
                if (!now.toLocalDate().equals(target.getReservationDate())) {
                    throw new IllegalArgumentException("Booking " + target.getReservationCode() + " is not scheduled for today.");
                }
                if (isExpiredPending(target, now) || (target.getStatus() != ReservationStatus.CONFIRMED
                        && target.getStatus() != ReservationStatus.PENDING
                        && target.getStatus() != ReservationStatus.SEATED)) {
                    throw new IllegalArgumentException("Booking " + target.getReservationCode() + " cannot be checked in (status: " + target.getStatus() + ").");
                }

                if (activeOrder != null && activeOrder.getReservation() != null
                        && !activeOrder.getReservation().getReservationId().equals(target.getReservationId())) {
                    Reservation prevRes = activeOrder.getReservation();
                    if (!findBillableItems(activeOrder.getOrderId()).isEmpty()) {
                        throw new IllegalArgumentException("Table " + table.getTableCode() + " already has dishes ordered for "
                                + prevRes.getReservationCode() + ". Complete checkout before switching guests.");
                    }
                    if (prevRes.getStatus() == ReservationStatus.SEATED) {
                        prevRes.setStatus(ReservationStatus.CONFIRMED);
                        reservationRepository.saveAndFlush(prevRes);
                    }
                }

                target.setStatus(ReservationStatus.SEATED);
                reservationRepository.saveAndFlush(target);

                table.setStatus(TableStatus.OCCUPIED);
                diningTableRepository.saveAndFlush(table);

                Voucher bookingVoucher = (target.getVoucher() != null && isVoucherUsable(target.getVoucher()))
                        ? target.getVoucher()
                        : null;

                if (activeOrder == null) {
                    activeOrder = createEmptyDineInOrder(
                            table, target, target.getCustomer(), staffUser, bookingVoucher, null);
                } else {
                    activeOrder.setReservation(target);
                    if (activeOrder.getCustomer() == null && target.getCustomer() != null) {
                        activeOrder.setCustomer(target.getCustomer());
                    }
                    if (activeOrder.getStaff() == null && staffUser != null) {
                        activeOrder.setStaff(staffUser);
                    }
                    if (bookingVoucher != null) {
                        activeOrder.setVoucher(bookingVoucher);
                    }
                    recalculateOrderTotals(activeOrder);
                    activeOrder = restaurantOrderRepository.saveAndFlush(activeOrder);
                }
            }
            case "MARK_NO_SHOW" -> {
                if (reservationId == null) {
                    throw new IllegalArgumentException("Reservation ID is required to mark No-Show.");
                }
                Reservation target = reservationRepository.findById(reservationId)
                        .orElseThrow(() -> new IllegalArgumentException("Booking #" + reservationId + " not found."));
                if (target.getDiningTable() == null || !target.getDiningTable().getTableId().equals(table.getTableId())) {
                    throw new IllegalArgumentException("Booking " + target.getReservationCode() + " does not belong to Table " + table.getTableCode() + ".");
                }
                if (activeOrder != null && activeOrder.getReservation() != null
                        && activeOrder.getReservation().getReservationId().equals(target.getReservationId())) {
                    throw new IllegalArgumentException("Cannot mark No-Show while this booking is currently being served.");
                }
                if (target.getStatus() != ReservationStatus.CONFIRMED && target.getStatus() != ReservationStatus.PENDING) {
                    throw new IllegalArgumentException("Only PENDING or CONFIRMED bookings can be marked as No-Show.");
                }

                target.setStatus(ReservationStatus.NO_SHOW);
                target.setCancelReason("Guest did not arrive (No-Show marked by Staff)");
                reservationRepository.saveAndFlush(target);

                if (activeOrder == null && table.getStatus() != TableStatus.MAINTENANCE && table.getStatus() != TableStatus.CLEANING) {
                    syncIdleTableStatus(table, now);
                }
            }
            case "CANCEL_SEATING" -> {
                if (activeOrder != null) {
                    if (!findBillableItems(activeOrder.getOrderId()).isEmpty()) {
                        throw new IllegalArgumentException("Cannot cancel seating while there are dishes on the order. Remove PENDING items or complete checkout.");
                    }
                    Reservation prevRes = activeOrder.getReservation();
                    if (prevRes != null && prevRes.getStatus() == ReservationStatus.SEATED) {
                        prevRes.setStatus(ReservationStatus.CONFIRMED);
                        reservationRepository.saveAndFlush(prevRes);
                    }
                    activeOrder.setStatus(OrderStatus.CANCELLED);
                    activeOrder.setClosedAt(now);
                    restaurantOrderRepository.saveAndFlush(activeOrder);
                    activeOrder = null;
                }
                syncIdleTableStatus(table, now);
            }
            case "CLOSE_TO_CLEANING" -> {
                if (activeOrder != null) {
                    if (!findBillableItems(activeOrder.getOrderId()).isEmpty()) {
                        throw new IllegalArgumentException(
                                "Cannot close table to CLEANING while there are unpaid dishes on the active order. Please complete bill checkout or remove all PENDING dishes first."
                        );
                    }
                    Reservation prevRes = activeOrder.getReservation();
                    if (prevRes != null && prevRes.getStatus() == ReservationStatus.SEATED) {
                        prevRes.setStatus(ReservationStatus.CONFIRMED);
                        reservationRepository.saveAndFlush(prevRes);
                    }
                    activeOrder.setStatus(OrderStatus.CANCELLED);
                    activeOrder.setClosedAt(now);
                    restaurantOrderRepository.saveAndFlush(activeOrder);
                    activeOrder = null;
                }
                table.setStatus(TableStatus.CLEANING);
                diningTableRepository.saveAndFlush(table);
            }
            case "SET_AVAILABLE" -> syncIdleTableStatus(table, now);
            default -> throw new IllegalArgumentException("Unsupported table action: " + action);
        }

        return buildSessionResponse(table, activeOrder);
    }

    /**
     * Staff or Customer applies/updates/removes a promotional voucher on an active dine-in table order
     */
    @Transactional
    public QrTableSessionResponse applyVoucherToTableOrder(String tableCode, String voucherCode) {
        DiningTable table = lockTableByCode(tableCode, "Table " + tableCode + " not found.");

        RestaurantOrder activeOrder = findActiveOrderForWrite(table.getTableId());
        if (activeOrder == null) {
            throw new IllegalArgumentException("No active order found on Table " + table.getTableCode() + ". Please add at least 1 dish first.");
        }

        if (voucherCode == null || voucherCode.isBlank()) {
            activeOrder.setVoucher(null);
        } else {
            Voucher voucher = resolveUsableVoucher(voucherCode);
            BigDecimal currentSubtotal = computeOrderSubtotal(activeOrder.getOrderId());
            if (voucher.getMinOrderValue() != null
                    && voucher.getMinOrderValue().compareTo(BigDecimal.ZERO) > 0
                    && currentSubtotal.compareTo(voucher.getMinOrderValue()) < 0) {
                throw new IllegalArgumentException("Voucher '" + voucher.getVoucherCode()
                        + "' requires a minimum order of " + String.format("%,d", voucher.getMinOrderValue().longValue())
                        + " VND (current subtotal: " + String.format("%,d", currentSubtotal.longValue()) + " VND).");
            }
            activeOrder.setVoucher(voucher);
        }

        recalculateOrderTotals(activeOrder);
        RestaurantOrder saved = restaurantOrderRepository.saveAndFlush(activeOrder);
        return buildSessionResponse(table, saved);
    }

    /**
     * Waiter (STAFF) generates final bill, records payment in payments table, marks order PAID, and sets table to CLEANING
     */
    @Transactional
    public QrTableSessionResponse checkoutTableOrder(String tableCode, String paymentMethodStr, Integer cashierUserId) {
        return checkoutTableOrder(tableCode, paymentMethodStr, null, false, cashierUserId);
    }

    @Transactional
    public QrTableSessionResponse checkoutTableOrder(
            String tableCode,
            String paymentMethodStr,
            String voucherCode,
            boolean updateVoucher,
            Integer cashierUserId
    ) {
        DiningTable table = lockTableByCode(tableCode, "Table " + tableCode + " not found.");

        RestaurantOrder activeOrder = findActiveOrderForWrite(table.getTableId());
        if (activeOrder == null) {
            throw new IllegalArgumentException("No active unpaid order found for Table " + tableCode + ".");
        }

        List<OrderItem> billableItems = findBillableItems(activeOrder.getOrderId());

        if (billableItems.isEmpty()) {
            throw new IllegalArgumentException("Cannot checkout an empty order with no dishes.");
        }

        boolean hasUnserved = billableItems.stream()
                .anyMatch(i -> i.getItemStatus() != OrderItemStatus.SERVED);
        if (hasUnserved) {
            throw new IllegalArgumentException("All dishes must be marked as SERVED (or removed if PENDING) before completing bill checkout.");
        }

        Reservation linkedRes = activeOrder.getReservation();
        if (updateVoucher) {
            if (voucherCode == null || voucherCode.isBlank()) {
                activeOrder.setVoucher(null);
            } else {
                Voucher voucher = resolveUsableVoucher(voucherCode);
                BigDecimal subtotal = computeOrderSubtotal(activeOrder.getOrderId());
                if (voucher.getMinOrderValue() != null
                        && voucher.getMinOrderValue().compareTo(BigDecimal.ZERO) > 0
                        && subtotal.compareTo(voucher.getMinOrderValue()) < 0) {
                    throw new IllegalArgumentException("Voucher '" + voucher.getVoucherCode()
                            + "' requires a minimum order of " + String.format("%,d", voucher.getMinOrderValue().longValue()) + " VND.");
                }
                activeOrder.setVoucher(voucher);
            }
        } else if (activeOrder.getVoucher() == null && linkedRes != null
                && linkedRes.getVoucher() != null && isVoucherUsable(linkedRes.getVoucher())) {
            activeOrder.setVoucher(linkedRes.getVoucher());
        }

        recalculateOrderTotals(activeOrder);

        PaymentMethod method = PaymentMethod.CASH;
        if (paymentMethodStr != null && !paymentMethodStr.isBlank()) {
            try {
                method = PaymentMethod.valueOf(paymentMethodStr.trim().toUpperCase());
            } catch (Exception ignored) {
                method = PaymentMethod.CASH;
            }
        }

        User cashier = cashierUserId != null ? userRepository.findById(cashierUserId).orElse(null) : null;

        Payment payment = paymentRepository.findByOrder_OrderId(activeOrder.getOrderId())
                .orElseGet(Payment::new);
        payment.setOrder(activeOrder);
        payment.setPaymentMethod(method);
        payment.setPaymentStatus(PaymentStatus.PAID);
        payment.setPaidAmount(activeOrder.getTotalAmount());
        payment.setTransactionRef("TXN-SAV-" + ThreadLocalRandom.current().nextInt(100000, 999999));
        payment.setPaidAt(LocalDateTime.now(clock));
        payment.setCashier(cashier);
        paymentRepository.saveAndFlush(payment);

        activeOrder.setStatus(OrderStatus.PAID);
        activeOrder.setClosedAt(LocalDateTime.now(clock));
        if (cashier != null) {
            activeOrder.setStaff(cashier);
        }
        restaurantOrderRepository.saveAndFlush(activeOrder);

        Voucher usedVoucher = activeOrder.getVoucher();
        if (usedVoucher != null && usedVoucher.getQuantity() != null && usedVoucher.getQuantity() > 0) {
            usedVoucher.setQuantity(usedVoucher.getQuantity() - 1);
            voucherRepository.saveAndFlush(usedVoucher);
        }

        // ONLY complete the reservation explicitly attached to this order;
        // Walk-in payments (linkedRes == null) never complete scheduled future bookings.
        if (linkedRes != null && linkedRes.getStatus() == ReservationStatus.SEATED) {
            linkedRes.setStatus(ReservationStatus.COMPLETED);
            reservationRepository.saveAndFlush(linkedRes);
        }

        table.setStatus(TableStatus.CLEANING);
        diningTableRepository.saveAndFlush(table);

        return buildSessionResponse(table, null);
    }

    /**
     * Chef (CHEF) fetches all ordered items across active tables for the Kitchen Display System
     */
    @Transactional(readOnly = true)
    public List<ChefKitchenItemResponse> getChefKitchenQueue() {
        List<OrderItemStatus> kitchenStatuses = List.of(
                OrderItemStatus.PENDING,
                OrderItemStatus.COOKING,
                OrderItemStatus.READY,
                OrderItemStatus.SERVED
        );
        return orderItemRepository.findKitchenQueueItems(kitchenStatuses, ACTIVE_ORDER_STATUSES)
                .stream()
                .map(this::toChefKitchenItemResponse)
                .collect(Collectors.toList());
    }

    /**
     * Chef (CHEF) updates dish status: PENDING -> COOKING -> READY
     */
    @Transactional
    public ChefKitchenItemResponse updateKitchenItemStatusByChef(Integer orderItemId, String targetStatus) {
        OrderItem item = orderItemRepository.findById(orderItemId)
                .orElseThrow(() -> new IllegalArgumentException("Ordered dish item #" + orderItemId + " not found."));

        OrderItemStatus newStatus;
        try {
            newStatus = OrderItemStatus.valueOf(targetStatus.trim().toUpperCase());
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid kitchen item status: " + targetStatus);
        }

        if (newStatus != OrderItemStatus.COOKING && newStatus != OrderItemStatus.READY) {
            throw new IllegalArgumentException("Chef can only set dish status to COOKING or READY.");
        }

        item.setItemStatus(newStatus);
        OrderItem savedItem = orderItemRepository.saveAndFlush(item);

        RestaurantOrder order = savedItem.getOrder();
        if (order != null && order.getStatus() == OrderStatus.OPEN && newStatus == OrderItemStatus.COOKING) {
            order.setStatus(OrderStatus.PREPARING);
            restaurantOrderRepository.saveAndFlush(order);
        }

        return toChefKitchenItemResponse(savedItem);
    }

    private ChefKitchenItemResponse toChefKitchenItemResponse(OrderItem i) {
        RestaurantOrder o = i.getOrder();
        DiningTable t = o != null ? o.getDiningTable() : null;
        Dish d = i.getDish();
        return ChefKitchenItemResponse.builder()
                .orderItemId(i.getOrderItemId())
                .orderId(o != null ? o.getOrderId() : null)
                .orderCode(o != null ? o.getOrderCode() : "")
                .tableCode(t != null ? t.getTableCode() : "TAKEAWAY")
                .tableName(t != null ? t.getTableName() : "Takeaway")
                .area(t != null ? t.getArea() : "")
                .dishId(d != null ? d.getDishId() : null)
                .dishName(d != null ? d.getDishName() : "")
                .categoryName(d != null && d.getCategory() != null ? d.getCategory().getCategoryName() : "")
                .thumbnailUrl(d != null ? d.getThumbnailUrl() : "")
                .prepTimeMinutes(d != null ? d.getPreparationTimeMinutes() : 15)
                .quantity(i.getQuantity())
                .note(i.getNote())
                .orderNote(o != null ? o.getNote() : null)
                .itemStatus(i.getItemStatus().name())
                .orderedAt(i.getCreatedAt() != null ? i.getCreatedAt().format(TIME_FMT) : "")
                .build();
    }

    private DiningTable lockTableByCode(String rawCode, String notFoundMessage) {
        String normalized = rawCode != null ? rawCode.trim() : "";
        return diningTableRepository.findByTableCodeForUpdate(normalized)
                .orElseThrow(() -> new IllegalArgumentException(notFoundMessage));
    }

    private RestaurantOrder findActiveOrderForWrite(Integer tableId) {
        return restaurantOrderRepository
                .findFirstByDiningTable_TableIdAndOrderTypeAndStatusInOrderByCreatedAtDesc(
                        tableId, OrderType.DINE_IN, ACTIVE_ORDER_STATUSES
                )
                .orElse(null);
    }

    private RestaurantOrder findActiveOrderSafely(Integer tableId) {
        try {
            return restaurantOrderRepository
                    .findFirstByDiningTable_TableIdAndOrderTypeAndStatusInOrderByCreatedAtDesc(
                            tableId, OrderType.DINE_IN, ACTIVE_ORDER_STATUSES
                    )
                    .orElse(null);
        } catch (Exception ex) {
            return null;
        }
    }

    private Voucher resolveUsableVoucher(String rawCode) {
        String code = rawCode.trim();
        Voucher voucher = voucherRepository.findByVoucherCodeIgnoreCase(code)
                .orElseThrow(() -> new IllegalArgumentException("Voucher code '" + code.toUpperCase() + "' does not exist."));
        LocalDateTime now = LocalDateTime.now(clock);
        if (voucher.getStatus() != VoucherStatus.ACTIVE) {
            throw new IllegalArgumentException("Voucher '" + voucher.getVoucherCode() + "' is currently disabled.");
        }
        if (voucher.getQuantity() != null && voucher.getQuantity() <= 0) {
            throw new IllegalArgumentException("Voucher '" + voucher.getVoucherCode() + "' has run out of remaining uses.");
        }
        if (voucher.getStartDate() != null && now.isBefore(voucher.getStartDate())) {
            throw new IllegalArgumentException("Voucher '" + voucher.getVoucherCode() + "' is not active yet.");
        }
        if (voucher.getEndDate() != null && now.isAfter(voucher.getEndDate())) {
            throw new IllegalArgumentException("Voucher '" + voucher.getVoucherCode() + "' has expired.");
        }
        return voucher;
    }

    private boolean isVoucherUsable(Voucher voucher) {
        if (voucher == null || voucher.getStatus() != VoucherStatus.ACTIVE) {
            return false;
        }
        if (voucher.getQuantity() != null && voucher.getQuantity() <= 0) {
            return false;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        if (voucher.getStartDate() != null && now.isBefore(voucher.getStartDate())) {
            return false;
        }
        if (voucher.getEndDate() != null && now.isAfter(voucher.getEndDate())) {
            return false;
        }
        return true;
    }

    private BigDecimal computeOrderSubtotal(Integer orderId) {
        List<OrderItem> items = orderItemRepository.findByOrder_OrderIdOrderByCreatedAtDesc(orderId);
        return items.stream()
                .filter(i -> i.getItemStatus() != OrderItemStatus.CANCELLED)
                .map(i -> i.getUnitPrice().multiply(BigDecimal.valueOf(i.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private BigDecimal calculateVoucherDiscount(BigDecimal subtotal, Voucher v) {
        if (subtotal == null || subtotal.compareTo(BigDecimal.ZERO) <= 0 || v == null || !isVoucherUsable(v)) {
            return BigDecimal.ZERO;
        }
        if (v.getDiscountPercent() == null || v.getDiscountPercent() <= 0) {
            return BigDecimal.ZERO;
        }
        if (v.getMinOrderValue() != null
                && v.getMinOrderValue().compareTo(BigDecimal.ZERO) > 0
                && subtotal.compareTo(v.getMinOrderValue()) < 0) {
            return BigDecimal.ZERO;
        }

        BigDecimal discount = subtotal.multiply(BigDecimal.valueOf(v.getDiscountPercent()))
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);

        if (v.getMaxDiscountAmount() != null
                && v.getMaxDiscountAmount().compareTo(BigDecimal.ZERO) > 0
                && discount.compareTo(v.getMaxDiscountAmount()) > 0) {
            discount = v.getMaxDiscountAmount();
        }
        if (discount.compareTo(subtotal) > 0) {
            discount = subtotal;
        }
        return discount;
    }

    private void recalculateOrderTotals(RestaurantOrder order) {
        BigDecimal subtotal = computeOrderSubtotal(order.getOrderId());
        BigDecimal discount = calculateVoucherDiscount(subtotal, order.getVoucher());

        BigDecimal afterDiscount = subtotal.subtract(discount).max(BigDecimal.ZERO);
        order.setSubtotalAmount(subtotal);
        order.setDiscountAmount(discount);
        order.setTaxAmount(BigDecimal.ZERO);
        order.setTotalAmount(afterDiscount);
    }

    private DiningTable resolveTable(String tableCode) {
        if (tableCode != null && !tableCode.isBlank()) {
            return diningTableRepository.findByTableCodeIgnoreCase(tableCode.trim())
                    .orElseGet(this::getFirstFallbackTable);
        }
        return getFirstFallbackTable();
    }

    private DiningTable getFirstFallbackTable() {
        return diningTableRepository.findAllByOrderByTableCodeAsc().stream()
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No dining tables configured in the database."));
    }

    private static class WalkInEvaluation {
        private final boolean allowed;
        private final String reason;
        private final Long minutesUntilNextBooking;
        private final Reservation nextBooking;

        private WalkInEvaluation(boolean allowed, String reason, Long minutesUntilNextBooking, Reservation nextBooking) {
            this.allowed = allowed;
            this.reason = reason;
            this.minutesUntilNextBooking = minutesUntilNextBooking;
            this.nextBooking = nextBooking;
        }
    }

    private RestaurantOrder createEmptyDineInOrder(
            DiningTable table,
            Reservation reservation,
            User explicitCustomer,
            User staffUser,
            Voucher voucher,
            String note
    ) {
        User resolvedCustomer = explicitCustomer != null
                ? explicitCustomer
                : (reservation != null ? reservation.getCustomer() : null);
        RestaurantOrder order = RestaurantOrder.builder()
                .orderCode("ORD-SAV-" + ThreadLocalRandom.current().nextInt(100000, 999999))
                .diningTable(table)
                .reservation(reservation)
                .customer(resolvedCustomer)
                .staff(staffUser)
                .voucher(voucher)
                .orderType(OrderType.DINE_IN)
                .subtotalAmount(BigDecimal.ZERO)
                .discountAmount(BigDecimal.ZERO)
                .taxAmount(BigDecimal.ZERO)
                .totalAmount(BigDecimal.ZERO)
                .status(OrderStatus.OPEN)
                .note(note)
                .build();
        return restaurantOrderRepository.saveAndFlush(order);
    }

    private List<OrderItem> findBillableItems(Integer orderId) {
        return orderItemRepository.findByOrder_OrderIdOrderByCreatedAtDesc(orderId).stream()
                .filter(i -> i.getItemStatus() != OrderItemStatus.CANCELLED)
                .collect(Collectors.toList());
    }

    private boolean isExpiredPending(Reservation r, LocalDateTime now) {
        return r.getStatus() == ReservationStatus.PENDING
                && r.getPendingExpiresAt() != null
                && r.getPendingExpiresAt().isBefore(now);
    }

    private String formatSlot(Reservation r) {
        if (r == null || r.getReservationTime() == null) {
            return "";
        }
        String start = r.getReservationTime().format(TIME_FMT);
        String end = r.getEndTime() != null
                ? r.getEndTime().format(TIME_FMT)
                : r.calculateEndTime().format(TIME_FMT);
        return start + " – " + end;
    }

    private Reservation resolveLinkedReservation(DiningTable table, RestaurantOrder activeOrder) {
        if (activeOrder != null) {
            return activeOrder.getReservation();
        }
        if (table != null && table.getStatus() == TableStatus.OCCUPIED) {
            return findSeatedReservationSafely(table.getTableId());
        }
        return null;
    }

    private Reservation findSeatedReservationSafely(Integer tableId) {
        try {
            return reservationRepository.findActiveByTableAndDate(
                            tableId, LocalDate.now(clock), List.of(ReservationStatus.SEATED)
                    ).stream()
                    .findFirst()
                    .orElse(null);
        } catch (Exception ex) {
            return null;
        }
    }

    private String resolveServingMode(DiningTable table, RestaurantOrder activeOrder, Reservation linkedRes) {
        if (linkedRes != null) {
            return "BOOKING";
        }
        if (activeOrder != null || (table != null && table.getStatus() == TableStatus.OCCUPIED)) {
            return "WALK_IN";
        }
        return "IDLE";
    }

    private String resolveDisplayTableStatus(DiningTable table, RestaurantOrder activeOrder, WalkInEvaluation walkin) {
        if (table.getStatus() == TableStatus.MAINTENANCE || table.getStatus() == TableStatus.CLEANING) {
            return table.getStatus().name();
        }
        if (activeOrder != null || table.getStatus() == TableStatus.OCCUPIED) {
            return TableStatus.OCCUPIED.name();
        }
        return walkin.allowed ? TableStatus.AVAILABLE.name() : TableStatus.RESERVED.name();
    }

    private void syncIdleTableStatus(DiningTable table, LocalDateTime now) {
        if (table.getStatus() == TableStatus.MAINTENANCE) {
            return;
        }
        table.setStatus(TableStatus.AVAILABLE);
        WalkInEvaluation walkin = evaluateWalkInEligibility(table, null, now);
        table.setStatus(walkin.allowed ? TableStatus.AVAILABLE : TableStatus.RESERVED);
        diningTableRepository.saveAndFlush(table);
    }

    private WalkInEvaluation evaluateWalkInEligibility(DiningTable table, RestaurantOrder activeOrder, LocalDateTime now) {
        if (table.getStatus() == TableStatus.MAINTENANCE) {
            return new WalkInEvaluation(false, "Table is currently under maintenance.", null, null);
        }
        if (table.getStatus() == TableStatus.CLEANING) {
            return new WalkInEvaluation(false, "Table is currently being sanitized. Complete cleaning first.", null, null);
        }

        LocalDate today = now.toLocalDate();
        LocalTime nowTime = now.toLocalTime();
        List<Reservation> activeToday = List.of();
        try {
            activeToday = reservationRepository.findActiveByTableAndDate(
                    table.getTableId(), today, TODAY_ACTIVE_RES_STATUSES
            ).stream()
                    .filter(r -> !isExpiredPending(r, now))
                    .collect(Collectors.toList());
        } catch (Exception ignored) {
        }

        if (activeOrder != null && activeOrder.getReservation() != null) {
            Reservation current = activeOrder.getReservation();
            return new WalkInEvaluation(
                    false,
                    "Currently serving booking " + current.getReservationCode() + " (" + current.getCustomerName() + ").",
                    null,
                    current
            );
        }

        if (activeOrder != null) {
            Reservation next = activeToday.stream()
                    .filter(r -> r.getStatus() != ReservationStatus.SEATED && r.getReservationTime() != null)
                    .filter(r -> (r.getEndTime() != null ? r.getEndTime() : r.calculateEndTime()).isAfter(nowTime))
                    .findFirst()
                    .orElse(null);
            if (next != null) {
                long mins = Duration.between(nowTime, next.getReservationTime()).toMinutes();
                String msg = mins > 0
                        ? "Walk-in active • Next booking " + next.getReservationCode() + " (" + next.getCustomerName()
                                + ") at " + next.getReservationTime().format(TIME_FMT) + " (in " + mins + "m)."
                        : "Walk-in active • Next booking " + next.getReservationCode() + " at "
                                + next.getReservationTime().format(TIME_FMT) + " is due now.";
                return new WalkInEvaluation(true, msg, mins, next);
            }
            return new WalkInEvaluation(true, "Walk-in guest is currently dining.", null, null);
        }

        Reservation alreadySeated = activeToday.stream()
                .filter(r -> r.getStatus() == ReservationStatus.SEATED)
                .findFirst()
                .orElse(null);
        if (alreadySeated != null) {
            return new WalkInEvaluation(
                    false,
                    "Reservation " + alreadySeated.getReservationCode() + " (" + alreadySeated.getCustomerName() + ") is already seated.",
                    0L,
                    alreadySeated
            );
        }

        Reservation nextUpcoming = activeToday.stream()
                .filter(r -> r.getReservationTime() != null)
                .filter(r -> (r.getEndTime() != null ? r.getEndTime() : r.calculateEndTime()).isAfter(nowTime))
                .findFirst()
                .orElse(null);

        if (nextUpcoming == null) {
            return new WalkInEvaluation(true, "No upcoming reservations today. Open for Walk-in Guests.", null, null);
        }

        long minsUntil = Duration.between(nowTime, nextUpcoming.getReservationTime()).toMinutes();
        if (minsUntil <= 0) {
            return new WalkInEvaluation(
                    false,
                    "Blocked: Booking " + nextUpcoming.getReservationCode() + " (" + nextUpcoming.getCustomerName()
                            + " at " + nextUpcoming.getReservationTime().format(TIME_FMT)
                            + ") is currently due/late. Check them in or mark No-Show first.",
                    minsUntil,
                    nextUpcoming
            );
        }
        if (minsUntil < WALK_IN_MIN_BUFFER_MINUTES) {
            return new WalkInEvaluation(
                    false,
                    "Locked: Upcoming booking " + nextUpcoming.getReservationCode() + " (" + nextUpcoming.getCustomerName()
                            + ") starts at " + nextUpcoming.getReservationTime().format(TIME_FMT)
                            + " — only " + minsUntil + " mins away (< 60 mins buffer rule).",
                    minsUntil,
                    nextUpcoming
            );
        }

        return new WalkInEvaluation(
                true,
                "Allowed: " + minsUntil + " mins until " + nextUpcoming.getReservationCode()
                        + " (" + nextUpcoming.getCustomerName() + " at " + nextUpcoming.getReservationTime().format(TIME_FMT)
                        + "). Please finish before " + nextUpcoming.getReservationTime().minusMinutes(10).format(TIME_FMT) + ".",
                minsUntil,
                nextUpcoming
        );
    }

    private List<QrTableSessionResponse.TableReservationItemDto> findAllTableReservationDtos(Integer tableId, LocalDateTime now) {
        try {
            LocalTime nowTime = now.toLocalTime();
            List<Reservation> list = reservationRepository.findAllByTableFromDate(tableId, now.toLocalDate());
            return list.stream().map(r -> {
                String slot = formatSlot(r);
                Voucher rv = r.getVoucher();
                Long minsUntilStart = r.getReservationTime() != null
                        ? Duration.between(nowTime, r.getReservationTime()).toMinutes()
                        : null;
                boolean activeState = !isExpiredPending(r, now)
                        && (r.getStatus() == ReservationStatus.CONFIRMED || r.getStatus() == ReservationStatus.PENDING);

                return QrTableSessionResponse.TableReservationItemDto.builder()
                        .reservationId(r.getReservationId())
                        .reservationCode(r.getReservationCode())
                        .customerName(r.getCustomerName())
                        .customerPhone(r.getCustomerPhone())
                        .reservationDate(r.getReservationDate() != null ? r.getReservationDate().toString() : "")
                        .timeSlot(slot)
                        .guestCount(r.getGuestCount())
                        .adultCount(r.getAdultCount())
                        .childCount(r.getChildCount())
                        .occasion(r.getOccasion())
                        .specialRequest(r.getSpecialRequest())
                        .voucherCode(rv != null ? rv.getVoucherCode() : null)
                        .discountPercent(rv != null ? rv.getDiscountPercent() : null)
                        .status(r.getStatus() != null ? r.getStatus().name() : "PENDING")
                        .cancelReason(r.getCancelReason())
                        .minutesUntilStart(minsUntilStart)
                        .canCheckIn(activeState)
                        .canMarkNoShow(activeState)
                        .build();
            }).collect(Collectors.toList());
        } catch (Exception ex) {
            return List.of();
        }
    }

    private QrTableSessionResponse buildSessionResponse(DiningTable table, RestaurantOrder activeOrder) {
        LocalDateTime now = LocalDateTime.now(clock);
        Reservation linkedRes = resolveLinkedReservation(table, activeOrder);
        String servingMode = resolveServingMode(table, activeOrder, linkedRes);
        WalkInEvaluation walkin = evaluateWalkInEligibility(table, activeOrder, now);
        List<QrTableSessionResponse.TableReservationItemDto> allTableRes =
                table != null ? findAllTableReservationDtos(table.getTableId(), now) : List.of();

        List<QrTableSessionResponse.QrOrderedItemDto> placedItems = List.of();
        if (activeOrder != null) {
            // Lấy đánh giá đã lưu theo từng orderItemId của phiên hiện tại trong 1 truy vấn duy nhất
            Map<Integer, Integer> itemRatings = reviewRepository.findByOrder_OrderId(activeOrder.getOrderId())
                    .stream()
                    .filter(r -> r.getOrderItem() != null && r.getOrderItem().getOrderItemId() != null)
                    .collect(Collectors.toMap(
                            r -> r.getOrderItem().getOrderItemId(),
                            Review::getRating,
                            (a, b) -> b
                    ));
            placedItems = orderItemRepository.findByOrder_OrderIdOrderByCreatedAtDesc(activeOrder.getOrderId())
                    .stream()
                    .filter(i -> i.getItemStatus() != OrderItemStatus.CANCELLED)
                    .map(i -> QrTableSessionResponse.QrOrderedItemDto.builder()
                            .orderItemId(i.getOrderItemId())
                            .dishId(i.getDish().getDishId())
                            .dishName(i.getDish().getDishName())
                            .thumbnailUrl(i.getDish().getThumbnailUrl())
                            .quantity(i.getQuantity())
                            .unitPrice(i.getUnitPrice())
                            .lineTotal(i.getUnitPrice().multiply(BigDecimal.valueOf(i.getQuantity())))
                            .note(i.getNote())
                            .itemStatus(i.getItemStatus().name())
                            .orderedAt(i.getCreatedAt() != null ? i.getCreatedAt().format(TIME_FMT) : "")
                            .myRating(itemRatings.get(i.getOrderItemId()))
                            .build())
                    .collect(Collectors.toList());
        }

        Voucher resVoucher = linkedRes != null ? linkedRes.getVoucher() : null;
        Voucher orderVoucher = activeOrder != null
                ? (activeOrder.getVoucher() != null
                        ? activeOrder.getVoucher()
                        : (resVoucher != null && isVoucherUsable(resVoucher) ? resVoucher : null))
                : resVoucher;

        BigDecimal effectiveSubtotal = activeOrder != null ? activeOrder.getSubtotalAmount() : BigDecimal.ZERO;
        BigDecimal effectiveDiscount = activeOrder != null ? activeOrder.getDiscountAmount() : BigDecimal.ZERO;
        BigDecimal effectiveTotal = activeOrder != null ? activeOrder.getTotalAmount() : BigDecimal.ZERO;
        if (activeOrder != null && activeOrder.getVoucher() == null && orderVoucher != null) {
            effectiveDiscount = calculateVoucherDiscount(effectiveSubtotal, orderVoucher);
            effectiveTotal = effectiveSubtotal.subtract(effectiveDiscount).max(BigDecimal.ZERO);
        }

        String timeSlot = formatSlot(linkedRes);
        String nextSlot = formatSlot(walkin.nextBooking);

        return QrTableSessionResponse.builder()
                .tableId(table.getTableId())
                .tableCode(table.getTableCode())
                .tableName(table.getTableName())
                .area(table.getArea())
                .capacity(table.getCapacity())
                .tableStatus(resolveDisplayTableStatus(table, activeOrder, walkin))
                .tableNote(table.getNote())
                .servingMode(servingMode)
                .walkInAllowed(walkin.allowed)
                .walkInStatusReason(walkin.reason)
                .minutesUntilNextBooking(walkin.minutesUntilNextBooking)
                .nextBookingCode(walkin.nextBooking != null ? walkin.nextBooking.getReservationCode() : null)
                .nextBookingTimeSlot(!nextSlot.isEmpty() ? nextSlot : null)
                .nextBookingCustomerName(walkin.nextBooking != null ? walkin.nextBooking.getCustomerName() : null)
                .reservationId(linkedRes != null ? linkedRes.getReservationId() : null)
                .reservationCode(linkedRes != null ? linkedRes.getReservationCode() : null)
                .reservedCustomerName(linkedRes != null ? linkedRes.getCustomerName() : null)
                .reservedCustomerPhone(linkedRes != null ? linkedRes.getCustomerPhone() : null)
                .reservedTimeSlot(timeSlot)
                .reservedGuestCount(linkedRes != null ? linkedRes.getGuestCount() : null)
                .reservedVoucherCode(resVoucher != null ? resVoucher.getVoucherCode() : null)
                .reservedDiscountPercent(resVoucher != null ? resVoucher.getDiscountPercent() : null)
                .reservedOccasion(linkedRes != null ? linkedRes.getOccasion() : null)
                .reservedSpecialRequest(linkedRes != null ? linkedRes.getSpecialRequest() : null)
                .orderNote(activeOrder != null ? activeOrder.getNote() : null)
                .tableReservations(allTableRes)
                .orderId(activeOrder != null ? activeOrder.getOrderId() : null)
                .orderCode(activeOrder != null ? activeOrder.getOrderCode() : null)
                .orderStatus(activeOrder != null ? activeOrder.getStatus().name() : null)
                .appliedVoucherCode(orderVoucher != null ? orderVoucher.getVoucherCode() : null)
                .appliedDiscountPercent(orderVoucher != null ? orderVoucher.getDiscountPercent() : null)
                .voucherMinOrderValue(orderVoucher != null ? orderVoucher.getMinOrderValue() : null)
                .voucherMaxDiscountAmount(orderVoucher != null ? orderVoucher.getMaxDiscountAmount() : null)
                .subtotalAmount(effectiveSubtotal)
                .discountAmount(effectiveDiscount)
                .taxAmount(activeOrder != null ? activeOrder.getTaxAmount() : BigDecimal.ZERO)
                .totalAmount(effectiveTotal)
                .placedItems(placedItems)
                .build();
    }
}
