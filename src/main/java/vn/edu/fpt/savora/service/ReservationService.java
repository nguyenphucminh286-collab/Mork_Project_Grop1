package vn.edu.fpt.savora.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.fpt.savora.dto.request.PasGoReservationRequest;
import vn.edu.fpt.savora.dto.response.DishResponse;
import vn.edu.fpt.savora.dto.response.ReservationDetailResponse;
import vn.edu.fpt.savora.dto.response.SepayReconcileOutcome;
import vn.edu.fpt.savora.dto.response.TableAvailabilityResponse;
import vn.edu.fpt.savora.entity.DiningTable;
import vn.edu.fpt.savora.entity.Dish;
import vn.edu.fpt.savora.entity.OrderItem;
import vn.edu.fpt.savora.entity.Payment;
import vn.edu.fpt.savora.entity.Reservation;
import vn.edu.fpt.savora.entity.RestaurantOrder;
import vn.edu.fpt.savora.entity.User;
import vn.edu.fpt.savora.entity.Voucher;
import vn.edu.fpt.savora.entity.WalletTransaction;
import vn.edu.fpt.savora.enums.DepositStatus;
import vn.edu.fpt.savora.enums.DishStatus;
import vn.edu.fpt.savora.enums.OrderItemStatus;
import vn.edu.fpt.savora.enums.OrderStatus;
import vn.edu.fpt.savora.enums.OrderType;
import vn.edu.fpt.savora.enums.PaymentMethod;
import vn.edu.fpt.savora.enums.PaymentPurpose;
import vn.edu.fpt.savora.enums.PaymentStatus;
import vn.edu.fpt.savora.enums.ReservationStatus;
import vn.edu.fpt.savora.enums.TableStatus;
import vn.edu.fpt.savora.enums.VoucherStatus;
import vn.edu.fpt.savora.repository.DiningTableRepository;
import vn.edu.fpt.savora.repository.DishRepository;
import vn.edu.fpt.savora.repository.OrderItemRepository;
import vn.edu.fpt.savora.repository.PaymentRepository;
import vn.edu.fpt.savora.repository.ReservationRepository;
import vn.edu.fpt.savora.repository.RestaurantOrderRepository;
import vn.edu.fpt.savora.repository.UserRepository;
import vn.edu.fpt.savora.repository.VoucherRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ReservationService {

    private static final List<ReservationStatus> ACTIVE_CONFLICT_STATUSES = List.of(
            ReservationStatus.PENDING,
            ReservationStatus.CONFIRMED,
            ReservationStatus.SEATED
    );

    private static final List<OrderStatus> ACTIVE_DINE_IN_ORDER_STATUSES = List.of(
            OrderStatus.OPEN,
            OrderStatus.PREPARING,
            OrderStatus.SERVED
    );

    /**
     * Standard dining limit: 120 minutes (2 hours) + 10 minutes table cleaning turnaround = 130 minutes total
     */
    private static final int DINING_DURATION_MINUTES = 120;
    private static final int CLEANING_BUFFER_MINUTES = 10;
    private static final int TOTAL_TURNAROUND_MINUTES = DINING_DURATION_MINUTES + CLEANING_BUFFER_MINUTES;
    private static final BigDecimal VIP_OR_GROUP_DEPOSIT = BigDecimal.valueOf(200_000);
    private static final int LARGE_PARTY_DEPOSIT_THRESHOLD = 6;
    private static final int PRE_ORDER_DEPOSIT_PERCENT = 50;
    private static final int FREE_CANCEL_REFUND_HOURS = 2;

    private java.time.Clock clock = java.time.Clock.systemDefaultZone();

    void setClock(java.time.Clock clock) {
        this.clock = clock != null ? clock : java.time.Clock.systemDefaultZone();
    }

    private static final LocalTime OPEN_BOOKING_TIME = LocalTime.of(10, 30);
    private static final LocalTime LAST_BOOKING_TIME = LocalTime.of(21, 0);

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATETIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final DiningTableRepository diningTableRepository;
    private final ReservationRepository reservationRepository;
    private final RestaurantOrderRepository restaurantOrderRepository;
    private final VoucherRepository voucherRepository;
    private final UserRepository userRepository;
    private final DishRepository dishRepository;
    private final OrderItemRepository orderItemRepository;
    private final PaymentRepository paymentRepository;
    private final WalletService walletService;
    private final DishReviewService dishReviewService;

    @Transactional(readOnly = true)
    public List<Voucher> getActiveVouchers() {
        LocalDateTime now = LocalDateTime.now();
        return voucherRepository.findByStatusOrderByDiscountPercentDesc(VoucherStatus.ACTIVE)
                .stream()
                .filter(v -> v.getQuantity() == null || v.getQuantity() > 0)
                .filter(v -> v.getStartDate() == null || !now.isBefore(v.getStartDate()))
                .filter(v -> v.getEndDate() == null || !now.isAfter(v.getEndDate()))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<DishResponse> getAvailableDishesFromDb() {
        return getPublicMenuDishes(false);
    }

    @Transactional(readOnly = true)
    public List<DishResponse> getPublicMenuDishes(boolean includeSoldOut) {
        Map<Integer, DishReviewService.DishRatingStats> ratingMap = dishReviewService.getDishRatingMap();
        List<Dish> dishes = includeSoldOut
                ? dishRepository.findByStatusInOrderByIsSignatureDescDishIdAsc(List.of(DishStatus.AVAILABLE, DishStatus.OUT_OF_STOCK))
                        .stream()
                        .sorted(Comparator.comparing((Dish d) -> d.getStatus() == DishStatus.OUT_OF_STOCK))
                        .collect(Collectors.toList())
                : dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE);
        return dishes.stream()
                .map(d -> toDishResponse(d, ratingMap.get(d.getDishId())))
                .collect(Collectors.toList());
    }

    private DishResponse toDishResponse(Dish d, DishReviewService.DishRatingStats ratingStats) {
        Integer discountPct = null;
        if (d.getDiscountPrice() != null && d.getPrice() != null
                && d.getPrice().compareTo(BigDecimal.ZERO) > 0
                && d.getDiscountPrice().compareTo(d.getPrice()) < 0) {
            discountPct = d.getPrice().subtract(d.getDiscountPrice())
                    .multiply(BigDecimal.valueOf(100))
                    .divide(d.getPrice(), 0, RoundingMode.HALF_UP)
                    .intValue();
        }
        return DishResponse.builder()
                .dishId(d.getDishId())
                .categoryId(d.getCategory() != null ? d.getCategory().getCategoryId() : null)
                .categoryName(d.getCategory() != null ? d.getCategory().getCategoryName() : "Other")
                .dishName(d.getDishName())
                .description(d.getDescription())
                .price(d.getPrice())
                .discountPrice(d.getDiscountPrice())
                .discountPercent(discountPct)
                .prepTime(d.getPreparationTimeMinutes())
                .isSignature(d.getIsSignature())
                .status(d.getStatus() != null ? d.getStatus().name() : DishStatus.AVAILABLE.name())
                .thumbnailUrl(d.getThumbnailUrl())
                .averageRating(ratingStats != null ? ratingStats.averageRating() : 0.0)
                .reviewCount(ratingStats != null ? ratingStats.reviewCount() : 0L)
                .build();
    }

    /**
     * Real-time table availability evaluation for booking form
     */
    @Transactional(readOnly = true)
    public List<TableAvailabilityResponse> getRealTimeTableAvailability(
            LocalDate date,
            LocalTime time,
            int adultCount,
            int childCount,
            String area
    ) {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate targetDate = date != null ? date : now.toLocalDate();
        LocalTime targetTime = time != null ? time : LocalTime.of(19, 0);

        List<DiningTable> allTables = diningTableRepository.findAllByOrderByTableCodeAsc();
        final List<Reservation> dayReservations = loadDayReservationsSafely(targetDate);

        int safeAdults = Math.max(adultCount, 0);
        int safeChildren = Math.max(childCount, 0);
        int requestedGuests = safeAdults + safeChildren;

        return allTables.stream()
                .filter(t -> area == null || area.isBlank() || "ALL".equalsIgnoreCase(area) || t.getArea().equalsIgnoreCase(area))
                .map(table -> evaluateTableForSlot(table, targetDate, targetTime, requestedGuests, dayReservations, now))
                .collect(Collectors.toList());
    }

    private List<Reservation> loadDayReservationsSafely(LocalDate targetDate) {
        try {
            // Tải cả đặt bàn ngày hôm trước phòng trường hợp ca muộn 21:00–23:10 tràn sang đầu ngày hôm sau (VĐ-BIZ-05)
            java.util.ArrayList<Reservation> combined = new java.util.ArrayList<>();
            List<Reservation> prevDay = reservationRepository.findByReservationDateAndStatusIn(
                    targetDate.minusDays(1), ACTIVE_CONFLICT_STATUSES
            );
            if (prevDay != null) combined.addAll(prevDay);
            List<Reservation> sameDay = reservationRepository.findByReservationDateAndStatusIn(
                    targetDate, ACTIVE_CONFLICT_STATUSES
            );
            if (sameDay != null) combined.addAll(sameDay);
            return combined;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private TableAvailabilityResponse evaluateTableForSlot(
            DiningTable table,
            LocalDate targetDate,
            LocalTime targetTime,
            int requestedGuests,
            List<Reservation> dayReservations,
            LocalDateTime now
    ) {
        boolean bookable = true;
        String reason = null;
        String slotStatus = TableStatus.AVAILABLE.name();

        LocalDate today = now.toLocalDate();
        // Dùng toàn bộ LocalDateTime thay cho LocalTime để tránh lỗi tràn qua 00:00 nửa đêm (VĐ-BIZ-05)
        LocalDateTime requestedStart = LocalDateTime.of(targetDate, targetTime);
        LocalDateTime requestedSlotEnd = requestedStart.plusMinutes(TOTAL_TURNAROUND_MINUTES);

        // 1. MAINTENANCE tables are never bookable on any date
        if (table.getStatus() == TableStatus.MAINTENANCE) {
            bookable = false;
            slotStatus = TableStatus.MAINTENANCE.name();
            reason = "Table is under maintenance";
        }

        // 2. For LIVE table state (CLEANING / OCCUPIED): evaluate turnaround window via LocalDateTime
        if (bookable && (targetDate.equals(today) || requestedStart.isBefore(now.plusMinutes(TOTAL_TURNAROUND_MINUTES + 60)))) {
            if (table.getStatus() == TableStatus.CLEANING) {
                LocalDateTime cleaningDone = now.plusMinutes(CLEANING_BUFFER_MINUTES);
                if (requestedStart.isBefore(cleaningDone)) {
                    bookable = false;
                    slotStatus = TableStatus.CLEANING.name();
                    reason = "Sanitizing until " + cleaningDone.toLocalTime().format(TIME_FMT) + " (max 10m cleaning)";
                }
            } else if (table.getStatus() == TableStatus.OCCUPIED) {
                LocalDateTime occupiedStart = resolveCurrentOccupiedStartDateTime(table.getTableId(), dayReservations, now);
                LocalDateTime occupiedFreeAt = occupiedStart.plusMinutes(TOTAL_TURNAROUND_MINUTES);
                if (occupiedFreeAt.isBefore(now.plusMinutes(CLEANING_BUFFER_MINUTES))) {
                    occupiedFreeAt = now.plusMinutes(CLEANING_BUFFER_MINUTES);
                }
                if (requestedStart.isBefore(occupiedFreeAt) && occupiedStart.isBefore(requestedSlotEnd)) {
                    bookable = false;
                    slotStatus = TableStatus.OCCUPIED.name();
                    reason = "Occupied until " + occupiedFreeAt.toLocalTime().format(TIME_FMT) + " (2h dining + 10m cleaning)";
                }
            }
        }

        // 3. Check overlapping reservations using full LocalDateTime (120m dining + 10m cleaning = 130m window)
        if (bookable) {
            for (Reservation res : dayReservations) {
                if (res.getDiningTable() == null || !res.getDiningTable().getTableId().equals(table.getTableId())) {
                    continue;
                }
                if (res.getStatus() == ReservationStatus.PENDING
                        && res.getPendingExpiresAt() != null
                        && res.getPendingExpiresAt().isBefore(now)) {
                    continue;
                }
                if (res.getReservationDate() == null || res.getReservationTime() == null) {
                    continue;
                }
                LocalDateTime resStart = LocalDateTime.of(res.getReservationDate(), res.getReservationTime());
                int resDiningMins = (res.getDurationMinutes() != null && res.getDurationMinutes() > 0)
                        ? res.getDurationMinutes()
                        : DINING_DURATION_MINUTES;
                LocalDateTime resDiningEnd = resStart.plusMinutes(resDiningMins);
                LocalDateTime resReadyForNextGuest = resDiningEnd.plusMinutes(CLEANING_BUFFER_MINUTES);

                if (requestedStart.isBefore(resReadyForNextGuest) && resStart.isBefore(requestedSlotEnd)) {
                    bookable = false;
                    slotStatus = (targetDate.equals(today) && res.getStatus() == ReservationStatus.SEATED)
                            ? TableStatus.OCCUPIED.name()
                            : TableStatus.RESERVED.name();
                    reason = "Booked (" + resStart.toLocalTime().format(TIME_FMT) + " – " + resDiningEnd.toLocalTime().format(TIME_FMT)
                            + " + 10m cleaning until " + resReadyForNextGuest.toLocalTime().format(TIME_FMT) + ")";
                    break;
                }
            }
        }

        // 4. Filter out tables whose seat capacity is smaller than requested party size
        if (bookable && requestedGuests > 0 && table.getCapacity() != null && requestedGuests > table.getCapacity()) {
            bookable = false;
            reason = "Capacity max " + table.getCapacity() + " seats (party of " + requestedGuests + ")";
        }

        return TableAvailabilityResponse.builder()
                .tableId(table.getTableId())
                .tableCode(table.getTableCode())
                .tableName(table.getTableName())
                .area(table.getArea())
                .capacity(table.getCapacity())
                .operationalStatus(slotStatus)
                .bookableForSlot(bookable)
                .unavailableReason(reason)
                .note(table.getNote())
                .build();
    }

    /**
     * Determine when the current dine-in session started for an OCCUPIED table
     */
    private LocalDateTime resolveCurrentOccupiedStartDateTime(Integer tableId, List<Reservation> activeReservations, LocalDateTime now) {
        try {
            RestaurantOrder activeOrder = restaurantOrderRepository
                    .findFirstByDiningTable_TableIdAndOrderTypeAndStatusInOrderByCreatedAtDesc(
                            tableId, OrderType.DINE_IN, ACTIVE_DINE_IN_ORDER_STATUSES
                    )
                    .orElse(null);
            if (activeOrder != null && activeOrder.getCreatedAt() != null) {
                return activeOrder.getCreatedAt();
            }
        } catch (Exception ignored) {
        }

        for (Reservation r : activeReservations) {
            if (r.getDiningTable() != null && tableId.equals(r.getDiningTable().getTableId())
                    && r.getStatus() == ReservationStatus.SEATED
                    && r.getReservationDate() != null
                    && r.getReservationTime() != null) {
                return LocalDateTime.of(r.getReservationDate(), r.getReservationTime());
            }
        }
        return now;
    }

    /**
     * Create a reservation with PESSIMISTIC_WRITE row lock to prevent concurrent double-booking
     */
    @Transactional
    public ReservationDetailResponse createPasGoReservation(PasGoReservationRequest req, Integer customerId) {
        int adults = req.getAdultCount() != null ? req.getAdultCount() : 2;
        int children = req.getChildCount() != null ? req.getChildCount() : 0;
        int totalGuests = adults + children;

        LocalDateTime now = LocalDateTime.now(clock);
        LocalDate today = now.toLocalDate();
        if (req.getReservationDate().isBefore(today)) {
            throw new IllegalArgumentException("Reservation date cannot be in the past.");
        }

        // Validate booking hours: 10:30 to 21:00
        LocalTime requestedTime = req.getReservationTime();
        if (requestedTime.isBefore(OPEN_BOOKING_TIME) || requestedTime.isAfter(LAST_BOOKING_TIME)) {
            throw new IllegalArgumentException("Reservations are only accepted between 10:30 and 21:00.");
        }

        LocalDateTime requestedStart = LocalDateTime.of(req.getReservationDate(), requestedTime);
        // Prevent booking a time slot that has already passed
        if (!requestedStart.isAfter(now)) {
            throw new IllegalArgumentException("The time slot " + requestedTime.format(TIME_FMT)
                    + " has already passed today. Please select a later time slot.");
        }

        // Row-level lock on the selected DiningTable
        DiningTable table = diningTableRepository.findByIdForUpdate(req.getTableId())
                .orElseThrow(() -> new IllegalArgumentException("Selected dining table does not exist."));

        if (table.getStatus() == TableStatus.MAINTENANCE) {
            throw new IllegalArgumentException("Table " + table.getTableCode() + " is currently under maintenance.");
        }
        if (totalGuests > table.getCapacity()) {
            throw new IllegalArgumentException("Total party size (" + adults + " Adults + " + children + " Children = "
                    + totalGuests + " guests) exceeds the maximum capacity of " + table.getTableCode()
                    + " (" + table.getCapacity() + " seats).");
        }

        // Kiểm tra trùng lịch với đặt bàn ngày hôm trước (tràn sau 00:00) và ngày đặt bàn bằng LocalDateTime (VĐ-BIZ-05)
        java.util.ArrayList<Reservation> existingNearTable = new java.util.ArrayList<>();
        existingNearTable.addAll(reservationRepository.findActiveByTableAndDate(
                table.getTableId(), req.getReservationDate().minusDays(1), ACTIVE_CONFLICT_STATUSES
        ));
        existingNearTable.addAll(reservationRepository.findActiveByTableAndDate(
                table.getTableId(), req.getReservationDate(), ACTIVE_CONFLICT_STATUSES
        ));

        LocalDateTime requestedSlotEnd = requestedStart.plusMinutes(TOTAL_TURNAROUND_MINUTES);

        if (req.getReservationDate().equals(today) || requestedStart.isBefore(now.plusMinutes(TOTAL_TURNAROUND_MINUTES + 60))) {
            if (table.getStatus() == TableStatus.CLEANING) {
                LocalDateTime cleaningDone = now.plusMinutes(CLEANING_BUFFER_MINUTES);
                if (requestedStart.isBefore(cleaningDone)) {
                    throw new IllegalArgumentException("Table " + table.getTableCode()
                            + " is currently being sanitized until " + cleaningDone.toLocalTime().format(TIME_FMT)
                            + ". Please select a time slot after " + cleaningDone.toLocalTime().format(TIME_FMT) + ".");
                }
            } else if (table.getStatus() == TableStatus.OCCUPIED) {
                LocalDateTime occupiedStart = resolveCurrentOccupiedStartDateTime(table.getTableId(), existingNearTable, now);
                LocalDateTime occupiedFreeAt = occupiedStart.plusMinutes(TOTAL_TURNAROUND_MINUTES);
                if (occupiedFreeAt.isBefore(now.plusMinutes(CLEANING_BUFFER_MINUTES))) {
                    occupiedFreeAt = now.plusMinutes(CLEANING_BUFFER_MINUTES);
                }
                if (requestedStart.isBefore(occupiedFreeAt) && occupiedStart.isBefore(requestedSlotEnd)) {
                    throw new IllegalArgumentException("Table " + table.getTableCode()
                            + " is currently occupied until " + occupiedFreeAt.toLocalTime().format(TIME_FMT)
                            + " (2h dining + 10m cleaning). Please choose a later time slot.");
                }
            }
        }

        for (Reservation existing : existingNearTable) {
            if (existing.getStatus() == ReservationStatus.PENDING
                    && existing.getPendingExpiresAt() != null
                    && existing.getPendingExpiresAt().isBefore(now)) {
                continue;
            }
            if (existing.getReservationDate() == null || existing.getReservationTime() == null) {
                continue;
            }
            LocalDateTime resStart = LocalDateTime.of(existing.getReservationDate(), existing.getReservationTime());
            int resDiningMins = (existing.getDurationMinutes() != null && existing.getDurationMinutes() > 0)
                    ? existing.getDurationMinutes()
                    : DINING_DURATION_MINUTES;
            LocalDateTime resDiningEnd = resStart.plusMinutes(resDiningMins);
            LocalDateTime resReadyForNextGuest = resDiningEnd.plusMinutes(CLEANING_BUFFER_MINUTES);

            if (requestedStart.isBefore(resReadyForNextGuest) && resStart.isBefore(requestedSlotEnd)) {
                throw new IllegalArgumentException("Table " + table.getTableCode() + " is already reserved between "
                        + resStart.toLocalTime().format(TIME_FMT) + " and " + resDiningEnd.toLocalTime().format(TIME_FMT)
                        + " (+10m cleaning until " + resReadyForNextGuest.toLocalTime().format(TIME_FMT)
                        + "). Please choose another table or time slot.");
            }
        }

        User customer = null;
        if (customerId != null) {
            customer = userRepository.findById(customerId).orElse(null);
        }

        Voucher voucher = null;
        if (req.getVoucherId() != null) {
            voucher = voucherRepository.findById(req.getVoucherId()).orElse(null);
            if (voucher != null) {
                if (voucher.getStatus() != VoucherStatus.ACTIVE
                        || (voucher.getQuantity() != null && voucher.getQuantity() <= 0)
                        || (voucher.getStartDate() != null && now.isBefore(voucher.getStartDate()))
                        || (voucher.getEndDate() != null && now.isAfter(voucher.getEndDate()))) {
                    throw new IllegalArgumentException("Selected voucher '" + voucher.getVoucherCode() + "' is not active or has expired.");
                }
            }
        }

        // Tính món đặt trước (nếu có) và số tiền cọc bắt buộc cho VIP / nhóm >= 6 khách / đặt món trước (P1-DEPOSIT)
        BigDecimal preOrderTotal = BigDecimal.ZERO;
        List<OrderItem> pendingPreOrderItems = new java.util.ArrayList<>();
        List<String> summaryParts = new java.util.ArrayList<>();
        if (req.getPreOrderItems() != null && !req.getPreOrderItems().isEmpty()) {
            for (PasGoReservationRequest.PreOrderItemRequest itemReq : req.getPreOrderItems()) {
                Dish dish = dishRepository.findById(itemReq.getDishId())
                        .orElseThrow(() -> new IllegalArgumentException("Pre-order dish #" + itemReq.getDishId() + " not found."));
                if (dish.getStatus() != DishStatus.AVAILABLE) {
                    throw new IllegalArgumentException("Pre-order dish '" + dish.getDishName() + "' is currently unavailable.");
                }
                int qty = itemReq.getQuantity() != null && itemReq.getQuantity() > 0 ? itemReq.getQuantity() : 1;
                BigDecimal unitPrice = dish.getDiscountPrice() != null ? dish.getDiscountPrice() : dish.getPrice();
                preOrderTotal = preOrderTotal.add(unitPrice.multiply(BigDecimal.valueOf(qty)));
                summaryParts.add(qty + "x " + dish.getDishName());
                pendingPreOrderItems.add(OrderItem.builder()
                        .dish(dish)
                        .dishNameSnapshot(dish.getDishName())
                        .quantity(qty)
                        .unitPrice(unitPrice)
                        .note(itemReq.getNote() != null && !itemReq.getNote().isBlank() ? itemReq.getNote().trim() : null)
                        .itemStatus(OrderItemStatus.PENDING)
                        .build());
            }
        }

        boolean vipOrLargeGroup = (table.getArea() != null && table.getArea().toUpperCase().contains("VIP"))
                || totalGuests >= LARGE_PARTY_DEPOSIT_THRESHOLD;
        BigDecimal baseHoldDeposit = vipOrLargeGroup ? VIP_OR_GROUP_DEPOSIT : BigDecimal.ZERO;
        BigDecimal preOrderDeposit = preOrderTotal.compareTo(BigDecimal.ZERO) > 0
                ? preOrderTotal.multiply(BigDecimal.valueOf(PRE_ORDER_DEPOSIT_PERCENT))
                        .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        BigDecimal requiredDeposit = baseHoldDeposit.add(preOrderDeposit);
        String preOrderSummary = summaryParts.isEmpty() ? null : String.join(", ", summaryParts);

        boolean depositRequired = requiredDeposit.compareTo(BigDecimal.ZERO) > 0;
        PaymentMethod depositMethod = PaymentMethod.BANK_TRANSFER;
        if (depositRequired && req.getDepositPaymentMethod() != null && !req.getDepositPaymentMethod().isBlank()) {
            try {
                depositMethod = PaymentMethod.valueOf(req.getDepositPaymentMethod().trim().toUpperCase());
            } catch (Exception ex) {
                throw new IllegalArgumentException("Unsupported deposit payment method: " + req.getDepositPaymentMethod());
            }
            if (depositMethod != PaymentMethod.WALLET && depositMethod != PaymentMethod.BANK_TRANSFER) {
                throw new IllegalArgumentException("Booking deposit only accepts Savora Wallet (WALLET) or VietQR Bank Transfer (BANK_TRANSFER).");
            }
        }
        if (depositRequired && depositMethod == PaymentMethod.WALLET && customer == null) {
            throw new IllegalArgumentException("Please sign in to pay the booking deposit using your Savora Wallet.");
        }

        // Đặt cọc qua Ví trừ tiền thật và xác nhận PAID + CONFIRMED ngay; đặt cọc VietQR giữ chỗ PENDING 15 phút chờ Admin duyệt
        DepositStatus depositStatus = !depositRequired
                ? DepositStatus.NOT_REQUIRED
                : (depositMethod == PaymentMethod.WALLET ? DepositStatus.PAID : DepositStatus.PENDING);
        ReservationStatus initialStatus = (!depositRequired || depositMethod == PaymentMethod.WALLET)
                ? ReservationStatus.CONFIRMED
                : ReservationStatus.PENDING;
        LocalDateTime pendingExpiresAt = (initialStatus == ReservationStatus.PENDING)
                ? now.plusMinutes(WalletService.TOPUP_QR_EXPIRY_MINUTES)
                : null;

        String reservationCode = "SAV-" + ThreadLocalRandom.current().nextInt(100000, 999999);
        LocalTime endTime = requestedTime.plusMinutes(Reservation.DEFAULT_DURATION_MINUTES);

        Reservation reservation = Reservation.builder()
                .reservationCode(reservationCode)
                .customer(customer)
                .customerName(req.getCustomerName().trim())
                .customerPhone(req.getCustomerPhone().trim())
                .customerEmail(req.getCustomerEmail() != null ? req.getCustomerEmail().trim() : null)
                .diningTable(table)
                .voucher(voucher)
                .preferredArea(req.getPreferredArea() != null && !req.getPreferredArea().isBlank() ? req.getPreferredArea() : table.getArea())
                .occasion(req.getOccasion())
                .reservationDate(req.getReservationDate())
                .reservationTime(requestedTime)
                .durationMinutes(Reservation.DEFAULT_DURATION_MINUTES)
                .endTime(endTime)
                .adultCount(adults)
                .childCount(children)
                .guestCount(totalGuests)
                .specialRequest(req.getSpecialRequest())
                .cancelReason(null)
                .depositAmount(requiredDeposit)
                .depositStatus(depositStatus)
                .preOrderTotal(preOrderTotal)
                .preOrderSummary(preOrderSummary)
                .status(initialStatus)
                .pendingExpiresAt(pendingExpiresAt)
                .customerNotified(depositRequired && depositMethod == PaymentMethod.WALLET)
                .build();

        Reservation saved = reservationRepository.save(reservation);

        RestaurantOrder preOrder = null;
        if (!pendingPreOrderItems.isEmpty()) {
            String canonicalEvent = EventDiscountPolicy.resolveCanonicalCode(req.getOccasion());
            BigDecimal eventDiscountPreview = EventDiscountPolicy.calculateEventDiscount(preOrderTotal, canonicalEvent);
            preOrder = restaurantOrderRepository.saveAndFlush(RestaurantOrder.builder()
                    .orderCode("PRE-SAV-" + ThreadLocalRandom.current().nextInt(100000, 999999))
                    .customer(customer)
                    .diningTable(table)
                    .reservation(saved)
                    .voucher(voucher)
                    .voucherDetached(false)
                    .eventOccasion(canonicalEvent)
                    .orderType(OrderType.PRE_ORDER)
                    .subtotalAmount(preOrderTotal)
                    .discountAmount(eventDiscountPreview)
                    .taxAmount(BigDecimal.ZERO)
                    .totalAmount(preOrderTotal.subtract(eventDiscountPreview).max(BigDecimal.ZERO))
                    .status(OrderStatus.OPEN)
                    .note("Pre-ordered dishes for booking " + reservationCode)
                    .build());
            for (OrderItem poi : pendingPreOrderItems) {
                poi.setOrder(preOrder);
                orderItemRepository.save(poi);
            }
            orderItemRepository.flush();
        }

        if (depositRequired) {
            if (depositMethod == PaymentMethod.WALLET) {
                WalletTransaction walletTx = walletService.debitForBookingDeposit(
                        customer.getUserId(),
                        requiredDeposit,
                        saved,
                        "Booking deposit for " + reservationCode
                );
                paymentRepository.saveAndFlush(Payment.builder()
                        .order(preOrder)
                        .reservation(saved)
                        .paymentPurpose(PaymentPurpose.DEPOSIT)
                        .paymentMethod(PaymentMethod.WALLET)
                        .paymentStatus(PaymentStatus.PAID)
                        .paidAmount(requiredDeposit)
                        .transactionRef(walletTx.getTxCode())
                        .paidAt(now)
                        .build());
            } else {
                paymentRepository.saveAndFlush(Payment.builder()
                        .order(preOrder)
                        .reservation(saved)
                        .paymentPurpose(PaymentPurpose.DEPOSIT)
                        .paymentMethod(PaymentMethod.BANK_TRANSFER)
                        .paymentStatus(PaymentStatus.UNPAID)
                        .paidAmount(requiredDeposit)
                        .transactionRef("DEP-QR-" + reservationCode)
                        .paidAt(null)
                        .build());
            }
        }

        if (req.getReservationDate().equals(today) && table.getStatus() == TableStatus.AVAILABLE) {
            // Only flip physical idle status to RESERVED when booking starts within < 60 minutes;
            // earlier bookings leave the table AVAILABLE for Walk-in guests until the 60m buffer window begins.
            if (!requestedStart.isAfter(now.plusMinutes(60))) {
                table.setStatus(TableStatus.RESERVED);
                diningTableRepository.save(table);
            }
        }

        return toDetailResponse(saved);
    }

    @Transactional(readOnly = true)
    public List<ReservationDetailResponse> getCustomerReservations(Integer customerId) {
        if (customerId == null) {
            return List.of();
        }
        return reservationRepository.findByCustomer_UserIdOrderByCreatedAtDesc(customerId)
                .stream()
                .map(this::toDetailResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    public ReservationDetailResponse cancelCustomerReservation(Integer reservationId, Integer customerId, String cancelReason) {
        Reservation reservation = reservationRepository.findByIdForUpdate(reservationId)
                .orElseThrow(() -> new IllegalArgumentException("Reservation not found."));

        // Chống IDOR: chỉ chủ sở hữu hợp pháp (reservation.customer == customerId) mới được tự hủy đặt bàn
        if (customerId == null
                || reservation.getCustomer() == null
                || !reservation.getCustomer().getUserId().equals(customerId)) {
            throw new vn.edu.fpt.savora.exception.AppException(
                    vn.edu.fpt.savora.exception.ErrorCode.FORBIDDEN,
                    "You do not have permission to cancel this reservation."
            );
        }

        if (reservation.getStatus() != ReservationStatus.PENDING
                && reservation.getStatus() != ReservationStatus.CONFIRMED) {
            throw new IllegalArgumentException("Only PENDING or CONFIRMED reservations can be cancelled.");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        long minsUntilStart = Long.MAX_VALUE;
        if (reservation.getReservationDate() != null && reservation.getReservationTime() != null) {
            LocalDateTime scheduledStart = LocalDateTime.of(reservation.getReservationDate(), reservation.getReservationTime());
            if (!now.isBefore(scheduledStart)) {
                throw new IllegalArgumentException("Reservations cannot be cancelled once their scheduled start time has arrived.");
            }
            minsUntilStart = Duration.between(now, scheduledStart).toMinutes();
        }

        // Chính sách hoàn cọc: CHỈ hoàn nếu đã thu thật (PAID). Hoàn về Ví Savora nếu khách có tài khoản (P1-DEPOSIT)
        if (reservation.getDepositStatus() == DepositStatus.PAID
                && reservation.getDepositAmount() != null
                && reservation.getDepositAmount().compareTo(BigDecimal.ZERO) > 0) {
            if (minsUntilStart >= FREE_CANCEL_REFUND_HOURS * 60L) {
                reservation.setDepositStatus(DepositStatus.REFUNDED);
                String refundRef;
                PaymentMethod refundMethod;
                if (reservation.getCustomer() != null) {
                    WalletTransaction refTx = walletService.creditDepositRefund(
                            reservation.getCustomer().getUserId(),
                            reservation.getDepositAmount(),
                            reservation,
                            "100% deposit refund for early cancellation of " + reservation.getReservationCode()
                    );
                    refundRef = refTx != null ? refTx.getTxCode() : ("REF-WLT-" + ThreadLocalRandom.current().nextInt(100000, 999999));
                    refundMethod = PaymentMethod.WALLET;
                } else {
                    refundMethod = paymentRepository
                            .findByReservation_ReservationIdOrderByPaidAtDesc(reservation.getReservationId())
                            .stream()
                            .filter(p -> p.getPaymentPurpose() == PaymentPurpose.DEPOSIT && p.getPaymentStatus() == PaymentStatus.PAID)
                            .map(Payment::getPaymentMethod)
                            .findFirst()
                            .orElse(PaymentMethod.BANK_TRANSFER);
                    refundRef = "REF-SAV-" + ThreadLocalRandom.current().nextInt(100000, 999999);
                }
                paymentRepository.saveAndFlush(Payment.builder()
                        .reservation(reservation)
                        .paymentPurpose(PaymentPurpose.REFUND)
                        .paymentMethod(refundMethod)
                        .paymentStatus(PaymentStatus.REFUNDED)
                        .paidAmount(reservation.getDepositAmount())
                        .transactionRef(refundRef)
                        .paidAt(now)
                        .build());
            } else {
                reservation.setDepositStatus(DepositStatus.FORFEITED);
            }
        } else if (reservation.getDepositStatus() == DepositStatus.PENDING) {
            // Chưa đóng / chưa được Admin duyệt tiền cọc -> đánh dấu FAILED, tuyệt đối không tạo hoàn tiền khống
            reservation.setDepositStatus(DepositStatus.FAILED);
            markUnpaidDepositPaymentsFailed(reservation.getReservationId());
        }

        cancelLinkedPreOrder(reservation.getReservationId(), now);

        reservation.setStatus(ReservationStatus.CANCELLED);
        reservation.setCancelReason(cancelReason != null && !cancelReason.isBlank() ? cancelReason.trim() : "Cancelled by customer");
        Reservation saved = reservationRepository.save(reservation);

        releaseTableIfUnused(reservation.getDiningTable(), now);
        return toDetailResponse(saved);
    }

    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public ReservationDetailResponse confirmBookingQrSent(Integer reservationId, Integer customerId) {
        Reservation reservation = reservationRepository.findByIdForUpdate(reservationId)
                .orElseThrow(() -> new IllegalArgumentException("Reservation not found."));
        if (customerId == null
                || reservation.getCustomer() == null
                || !reservation.getCustomer().getUserId().equals(customerId)) {
            throw new vn.edu.fpt.savora.exception.AppException(
                    vn.edu.fpt.savora.exception.ErrorCode.FORBIDDEN,
                    "You do not have permission to confirm transfer for this reservation."
            );
        }
        if (reservation.getStatus() != ReservationStatus.PENDING || reservation.getDepositStatus() != DepositStatus.PENDING) {
            throw new IllegalArgumentException("Only PENDING reservations awaiting QR deposit can be confirmed as transferred.");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        if (reservation.getPendingExpiresAt() != null && !now.isBefore(reservation.getPendingExpiresAt())) {
            expirePendingQrReservation(reservation, now, "Auto-cancelled: 15-minute VietQR deposit window expired");
            throw new IllegalArgumentException("VietQR payment code for " + reservation.getReservationCode()
                    + " has expired after 15 minutes. Please create a new reservation.");
        }

        reservation.setCustomerNotified(true);
        Reservation saved = reservationRepository.saveAndFlush(reservation);
        return toDetailResponse(saved);
    }

    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public ReservationDetailResponse approveQrDeposit(Integer reservationId, Integer adminUserId) {
        Reservation reservation = reservationRepository.findByIdForUpdate(reservationId)
                .orElseThrow(() -> new IllegalArgumentException("Reservation #" + reservationId + " not found."));
        if (reservation.getStatus() != ReservationStatus.PENDING || reservation.getDepositStatus() != DepositStatus.PENDING) {
            throw new IllegalArgumentException("Reservation " + reservation.getReservationCode()
                    + " is not awaiting QR deposit verification.");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        if (reservation.getPendingExpiresAt() != null && !now.isBefore(reservation.getPendingExpiresAt())) {
            expirePendingQrReservation(reservation, now, "Auto-cancelled: 15-minute VietQR deposit window expired");
            throw new IllegalArgumentException("Booking QR deposit for " + reservation.getReservationCode()
                    + " has expired after 15 minutes and cannot be approved.");
        }

        return completeQrDepositApproval(reservation, adminUserId, now, null);
    }

    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public SepayReconcileOutcome reconcileSepayDeposit(String reservationCode, BigDecimal paidAmount, String bankRef) {
        Reservation reservation = reservationRepository.findFirstByReservationCodeForUpdate(reservationCode).orElse(null);
        if (reservation == null) {
            return new SepayReconcileOutcome("EXPIRED_OR_UNMATCHED", reservationCode, null,
                    "Booking " + reservationCode + " was not found.");
        }
        if (reservation.getDepositStatus() == DepositStatus.PAID || reservation.getDepositStatus() == DepositStatus.APPLIED) {
            return new SepayReconcileOutcome("ALREADY_SETTLED", reservation.getReservationCode(), reservation.getDepositAmount(),
                    "Booking deposit for " + reservation.getReservationCode() + " was already confirmed.");
        }
        if (reservation.getStatus() != ReservationStatus.PENDING || reservation.getDepositStatus() != DepositStatus.PENDING) {
            return new SepayReconcileOutcome("EXPIRED_OR_UNMATCHED", reservation.getReservationCode(), reservation.getDepositAmount(),
                    "Booking " + reservation.getReservationCode() + " is not awaiting QR deposit (" + reservation.getStatus() + ").");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        if (reservation.getPendingExpiresAt() != null && !now.isBefore(reservation.getPendingExpiresAt())) {
            expirePendingQrReservation(reservation, now, "Auto-cancelled: 15-minute VietQR deposit window expired");
            return new SepayReconcileOutcome("EXPIRED_OR_UNMATCHED", reservation.getReservationCode(), reservation.getDepositAmount(),
                    "Booking QR deposit for " + reservation.getReservationCode() + " expired after 15 minutes.");
        }

        BigDecimal expected = reservation.getDepositAmount() != null ? reservation.getDepositAmount() : BigDecimal.ZERO;
        if (paidAmount == null || paidAmount.compareTo(expected) < 0) {
            return new SepayReconcileOutcome("AMOUNT_MISMATCH", reservation.getReservationCode(), expected,
                    "Transfer amount " + (paidAmount != null ? paidAmount.longValue() : 0) + " VND is below required deposit " + expected.longValue() + " VND.");
        }

        String refToStore = (bankRef != null && !bankRef.isBlank()) ? bankRef.trim() : null;
        completeQrDepositApproval(reservation, null, now, refToStore);
        return new SepayReconcileOutcome("MATCHED_BOOKING_DEPOSIT", reservation.getReservationCode(), expected,
                "Booking " + reservation.getReservationCode() + " deposit auto-verified via SePay.");
    }

    private ReservationDetailResponse completeQrDepositApproval(
            Reservation reservation,
            Integer adminUserId,
            LocalDateTime now,
            String externalRef
    ) {
        User admin = adminUserId != null ? userRepository.findById(adminUserId).orElse(null) : null;
        reservation.setStatus(ReservationStatus.CONFIRMED);
        reservation.setDepositStatus(DepositStatus.PAID);
        reservation.setPendingExpiresAt(null);
        Reservation saved = reservationRepository.saveAndFlush(reservation);

        String resolvedRef = (externalRef != null && !externalRef.isBlank())
                ? externalRef
                : "DEP-QR-" + saved.getReservationCode();

        List<Payment> payments = paymentRepository.findByReservation_ReservationIdOrderByPaidAtDesc(saved.getReservationId());
        boolean updatedExisting = false;
        for (Payment p : payments) {
            if (p.getPaymentPurpose() == PaymentPurpose.DEPOSIT && p.getPaymentStatus() == PaymentStatus.UNPAID) {
                p.setPaymentStatus(PaymentStatus.PAID);
                p.setPaidAt(now);
                p.setCashier(admin);
                if (externalRef != null && !externalRef.isBlank()) {
                    p.setTransactionRef(resolvedRef);
                }
                paymentRepository.saveAndFlush(p);
                updatedExisting = true;
            }
        }
        if (!updatedExisting && saved.getDepositAmount() != null && saved.getDepositAmount().compareTo(BigDecimal.ZERO) > 0) {
            paymentRepository.saveAndFlush(Payment.builder()
                    .reservation(saved)
                    .paymentPurpose(PaymentPurpose.DEPOSIT)
                    .paymentMethod(PaymentMethod.BANK_TRANSFER)
                    .paymentStatus(PaymentStatus.PAID)
                    .paidAmount(saved.getDepositAmount())
                    .transactionRef(resolvedRef)
                    .paidAt(now)
                    .cashier(admin)
                    .build());
        }

        return toDetailResponse(saved);
    }

    @Transactional
    public ReservationDetailResponse rejectQrDeposit(Integer reservationId, Integer adminUserId, String reason) {
        Reservation reservation = reservationRepository.findByIdForUpdate(reservationId)
                .orElseThrow(() -> new IllegalArgumentException("Reservation #" + reservationId + " not found."));
        if (reservation.getStatus() != ReservationStatus.PENDING || reservation.getDepositStatus() != DepositStatus.PENDING) {
            throw new IllegalArgumentException("Reservation " + reservation.getReservationCode()
                    + " is not awaiting QR deposit verification.");
        }

        LocalDateTime now = LocalDateTime.now(clock);
        String cleanReason = (reason != null && !reason.isBlank())
                ? reason.trim()
                : "Deposit transfer not received within 15 minutes";
        expirePendingQrReservation(reservation, now, cleanReason);
        return toDetailResponse(reservation);
    }

    private void expirePendingQrReservation(Reservation reservation, LocalDateTime now, String reason) {
        reservation.setStatus(ReservationStatus.CANCELLED);
        reservation.setDepositStatus(DepositStatus.FAILED);
        reservation.setCancelReason(reason);
        markUnpaidDepositPaymentsFailed(reservation.getReservationId());
        cancelLinkedPreOrder(reservation.getReservationId(), now);
        reservationRepository.saveAndFlush(reservation);
        releaseTableIfUnused(reservation.getDiningTable(), now);
    }

    private void markUnpaidDepositPaymentsFailed(Integer reservationId) {
        if (reservationId == null) return;
        for (Payment p : paymentRepository.findByReservation_ReservationIdOrderByPaidAtDesc(reservationId)) {
            if (p.getPaymentPurpose() == PaymentPurpose.DEPOSIT && p.getPaymentStatus() == PaymentStatus.UNPAID) {
                p.setPaymentStatus(PaymentStatus.FAILED);
                paymentRepository.saveAndFlush(p);
            }
        }
    }

    private void cancelLinkedPreOrder(Integer reservationId, LocalDateTime now) {
        if (reservationId == null) return;
        restaurantOrderRepository.findFirstByReservation_ReservationIdAndOrderTypeAndStatusInOrderByCreatedAtDesc(
                reservationId,
                OrderType.PRE_ORDER,
                List.of(OrderStatus.OPEN, OrderStatus.PREPARING, OrderStatus.SERVED)
        ).ifPresent(preOrder -> {
            preOrder.setStatus(OrderStatus.CANCELLED);
            preOrder.setClosedAt(now);
            restaurantOrderRepository.saveAndFlush(preOrder);
        });
    }

    private void releaseTableIfUnused(DiningTable table, LocalDateTime now) {
        if (table == null || table.getStatus() != TableStatus.RESERVED) {
            return;
        }
        List<Reservation> remainingToday = reservationRepository.findActiveByTableAndDate(
                table.getTableId(), now.toLocalDate(), ACTIVE_CONFLICT_STATUSES
        );
        LocalDateTime cutoff = now.plusMinutes(60);
        boolean hasImmediateHold = remainingToday.stream().anyMatch(r -> {
            if (r.getStatus() == ReservationStatus.PENDING
                    && r.getPendingExpiresAt() != null
                    && !now.isBefore(r.getPendingExpiresAt())) {
                return false;
            }
            if (r.getReservationDate() == null || r.getReservationTime() == null) {
                return false;
            }
            LocalDateTime rStart = LocalDateTime.of(r.getReservationDate(), r.getReservationTime());
            int mins = (r.getDurationMinutes() != null && r.getDurationMinutes() > 0)
                    ? r.getDurationMinutes()
                    : DINING_DURATION_MINUTES;
            LocalDateTime rEnd = rStart.plusMinutes(mins);
            return rEnd.isAfter(now) && !rStart.isAfter(cutoff);
        });
        if (!hasImmediateHold) {
            table.setStatus(TableStatus.AVAILABLE);
            diningTableRepository.save(table);
        }
    }

    private ReservationDetailResponse toDetailResponse(Reservation r) {
        LocalDateTime now = LocalDateTime.now(clock);
        DiningTable t = r.getDiningTable();
        Voucher v = r.getVoucher();
        LocalTime end = r.getEndTime() != null ? r.getEndTime() : r.calculateEndTime();
        String depositMethodStr = null;
        if (r.getReservationId() != null && r.getDepositAmount() != null && r.getDepositAmount().compareTo(BigDecimal.ZERO) > 0) {
            depositMethodStr = paymentRepository.findByReservation_ReservationIdOrderByPaidAtDesc(r.getReservationId())
                    .stream()
                    .filter(p -> p.getPaymentPurpose() == PaymentPurpose.DEPOSIT)
                    .map(p -> p.getPaymentMethod().name())
                    .findFirst()
                    .orElse(null);
        }
        Long depositExpiresInSec = null;
        if (r.getStatus() == ReservationStatus.PENDING
                && r.getDepositStatus() == DepositStatus.PENDING
                && r.getPendingExpiresAt() != null) {
            depositExpiresInSec = Math.max(0L, Duration.between(now, r.getPendingExpiresAt()).getSeconds());
        }
        String policyNote = buildDepositPolicyNote(r);

        return ReservationDetailResponse.builder()
                .reservationId(r.getReservationId())
                .reservationCode(r.getReservationCode())
                .customerName(r.getCustomerName())
                .customerPhone(r.getCustomerPhone())
                .customerEmail(r.getCustomerEmail())
                .reservationDate(r.getReservationDate() != null ? r.getReservationDate().toString() : "")
                .reservationTime(r.getReservationTime() != null ? r.getReservationTime().format(TIME_FMT) : "")
                .endTime(end != null ? end.format(TIME_FMT) : "")
                .durationMinutes(r.getDurationMinutes())
                .adultCount(r.getAdultCount())
                .childCount(r.getChildCount())
                .guestCount(r.getGuestCount())
                .preferredArea(r.getPreferredArea() != null ? r.getPreferredArea() : (t != null ? t.getArea() : ""))
                .tableId(t != null ? t.getTableId() : null)
                .tableCode(t != null ? t.getTableCode() : "TBD")
                .tableName(t != null ? t.getTableName() : "Assigned upon arrival")
                .voucherCode(v != null ? v.getVoucherCode() : null)
                .discountPercent(v != null ? v.getDiscountPercent() : null)
                .occasion(r.getOccasion())
                .eventDiscountPercent(EventDiscountPolicy.resolveDiscountPercent(r.getOccasion()))
                .eventDiscountLabel(EventDiscountPolicy.formatLabel(r.getOccasion()))
                .specialRequest(r.getSpecialRequest())
                .status(r.getStatus() != null ? r.getStatus().name() : "PENDING")
                .cancelReason(r.getCancelReason())
                .depositAmount(r.getDepositAmount() != null ? r.getDepositAmount() : BigDecimal.ZERO)
                .depositStatus(r.getDepositStatus() != null ? r.getDepositStatus().name() : DepositStatus.NOT_REQUIRED.name())
                .preOrderTotal(r.getPreOrderTotal() != null ? r.getPreOrderTotal() : BigDecimal.ZERO)
                .preOrderSummary(r.getPreOrderSummary())
                .depositPolicyNote(policyNote)
                .depositPaymentMethod(depositMethodStr)
                .depositExpiresAt(r.getPendingExpiresAt() != null ? r.getPendingExpiresAt().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")) : null)
                .depositExpiresInSeconds(depositExpiresInSec)
                .customerNotified(Boolean.TRUE.equals(r.getCustomerNotified()))
                .createdAt(r.getCreatedAt() != null ? r.getCreatedAt().format(DATETIME_FMT) : "")
                .build();
    }

    private String buildDepositPolicyNote(Reservation r) {
        DepositStatus ds = r.getDepositStatus() != null ? r.getDepositStatus() : DepositStatus.NOT_REQUIRED;
        return switch (ds) {
            case PENDING -> "Awaiting VietQR deposit transfer & Admin verification (valid for 15 minutes).";
            case PAID -> "Deposit verified & paid — will be deducted from final bill. 100% refundable to Savora Wallet if cancelled >= 2h before arrival.";
            case APPLIED -> "Deposit was deducted from the final restaurant bill.";
            case REFUNDED -> "100% deposit refunded to Savora Wallet (cancelled >= 2h before arrival).";
            case FORFEITED -> "Deposit forfeited (late cancellation < 2h before arrival or No-Show).";
            case FAILED -> "Deposit payment expired, rejected, or failed — booking was not confirmed.";
            default -> "No deposit required for this reservation.";
        };
    }
}
