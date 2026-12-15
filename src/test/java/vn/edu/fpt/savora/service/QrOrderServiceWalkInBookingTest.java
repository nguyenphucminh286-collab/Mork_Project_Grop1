package vn.edu.fpt.savora.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.fpt.savora.dto.request.QrOrderSubmitRequest;
import vn.edu.fpt.savora.dto.response.QrTableSessionResponse;
import vn.edu.fpt.savora.entity.*;
import vn.edu.fpt.savora.enums.*;
import vn.edu.fpt.savora.repository.*;

import java.math.BigDecimal;
import java.time.*;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class QrOrderServiceWalkInBookingTest {

    @Mock
    private DiningTableRepository diningTableRepository;
    @Mock
    private RestaurantOrderRepository restaurantOrderRepository;
    @Mock
    private OrderItemRepository orderItemRepository;
    @Mock
    private ReservationRepository reservationRepository;
    @Mock
    private DishRepository dishRepository;
    @Mock
    private VoucherRepository voucherRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private ReviewRepository reviewRepository;

    @InjectMocks
    private QrOrderService qrOrderService;

    private static final LocalDate TEST_DATE = LocalDate.of(2026, 11, 30);
    private static final ZoneId ZONE = ZoneId.systemDefault();

    private DiningTable table;
    private Reservation lunchBooking;
    private Reservation dinnerBooking;
    private Voucher welcomeVoucher;
    private Dish steakDish;
    private final AtomicReference<RestaurantOrder> activeOrderRef = new AtomicReference<>();
    private final List<OrderItem> storedItems = new ArrayList<>();

    private void fixTime(int hour, int minute) {
        Instant instant = TEST_DATE.atTime(hour, minute).atZone(ZONE).toInstant();
        qrOrderService.setClock(Clock.fixed(instant, ZONE));
    }

    @BeforeEach
    void setUp() {
        fixTime(10, 15);
        activeOrderRef.set(null);
        storedItems.clear();

        table = DiningTable.builder()
                .tableId(1)
                .tableCode("T1-B01")
                .tableName("Table 01 — Window Side")
                .area("1st Floor")
                .capacity(2)
                .status(TableStatus.AVAILABLE)
                .build();

        welcomeVoucher = Voucher.builder()
                .voucherId(2)
                .voucherCode("WELCOME50")
                .discountPercent(15)
                .minOrderValue(BigDecimal.valueOf(300000))
                .maxDiscountAmount(BigDecimal.valueOf(150000))
                .quantity(10)
                .startDate(TEST_DATE.minusDays(10).atStartOfDay())
                .endDate(TEST_DATE.plusDays(30).atStartOfDay())
                .status(VoucherStatus.ACTIVE)
                .build();

        lunchBooking = Reservation.builder()
                .reservationId(101)
                .reservationCode("SAV-564429")
                .customerName("Nguyen Long")
                .customerPhone("0965480723")
                .diningTable(table)
                .voucher(welcomeVoucher)
                .reservationDate(TEST_DATE)
                .reservationTime(LocalTime.of(12, 0))
                .durationMinutes(120)
                .endTime(LocalTime.of(14, 0))
                .guestCount(2)
                .status(ReservationStatus.CONFIRMED)
                .build();

        dinnerBooking = Reservation.builder()
                .reservationId(102)
                .reservationCode("SAV-914030")
                .customerName("Chi Le")
                .customerPhone("0902000003")
                .diningTable(table)
                .reservationDate(TEST_DATE)
                .reservationTime(LocalTime.of(19, 0))
                .durationMinutes(120)
                .endTime(LocalTime.of(21, 0))
                .guestCount(2)
                .status(ReservationStatus.CONFIRMED)
                .build();

        steakDish = Dish.builder()
                .dishId(5)
                .dishName("Australian Tenderloin")
                .price(BigDecimal.valueOf(389000))
                .status(DishStatus.AVAILABLE)
                .build();

        lenient().when(diningTableRepository.findByTableCodeIgnoreCase("T1-B01"))
                .thenReturn(Optional.of(table));
        lenient().when(diningTableRepository.findByTableCodeForUpdate("T1-B01"))
                .thenReturn(Optional.of(table));
        lenient().when(diningTableRepository.findByIdForUpdate(1))
                .thenReturn(Optional.of(table));
        lenient().when(diningTableRepository.save(any(DiningTable.class)))
                .thenAnswer(inv -> inv.getArgument(0));
        lenient().when(diningTableRepository.saveAndFlush(any(DiningTable.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        lenient().when(reservationRepository.findById(101)).thenReturn(Optional.of(lunchBooking));
        lenient().when(reservationRepository.findById(102)).thenReturn(Optional.of(dinnerBooking));
        lenient().when(reservationRepository.saveAndFlush(any(Reservation.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        lenient().when(reservationRepository.findAllByTableFromDate(eq(1), any(LocalDate.class)))
                .thenAnswer(inv -> List.of(lunchBooking, dinnerBooking));
        lenient().when(reservationRepository.findActiveByTableAndDate(eq(1), any(LocalDate.class), anyCollection()))
                .thenAnswer(inv -> {
                    Collection<ReservationStatus> statuses = inv.getArgument(2);
                    List<Reservation> result = new ArrayList<>();
                    if (statuses.contains(lunchBooking.getStatus())) result.add(lunchBooking);
                    if (statuses.contains(dinnerBooking.getStatus())) result.add(dinnerBooking);
                    return result;
                });

        lenient().when(restaurantOrderRepository.findFirstByDiningTable_TableIdAndOrderTypeAndStatusInOrderByCreatedAtDesc(
                eq(1), eq(OrderType.DINE_IN), anyCollection()))
                .thenAnswer(inv -> {
                    RestaurantOrder o = activeOrderRef.get();
                    Collection<OrderStatus> sts = inv.getArgument(2);
                    return (o != null && sts.contains(o.getStatus())) ? Optional.of(o) : Optional.empty();
                });

        lenient().when(restaurantOrderRepository.saveAndFlush(any(RestaurantOrder.class)))
                .thenAnswer(inv -> {
                    RestaurantOrder o = inv.getArgument(0);
                    if (o.getOrderId() == null) o.setOrderId(500);
                    activeOrderRef.set(o);
                    return o;
                });

        lenient().when(orderItemRepository.findByOrder_OrderIdOrderByCreatedAtDesc(anyInt()))
                .thenAnswer(inv -> new ArrayList<>(storedItems));
        lenient().when(orderItemRepository.save(any(OrderItem.class)))
                .thenAnswer(inv -> {
                    OrderItem i = inv.getArgument(0);
                    if (i.getOrderItemId() == null) i.setOrderItemId(storedItems.size() + 1);
                    storedItems.add(i);
                    return i;
                });

        lenient().when(dishRepository.findById(5)).thenReturn(Optional.of(steakDish));
        lenient().when(voucherRepository.saveAndFlush(any(Voucher.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(voucherRepository.decrementQuantityIfAvailable(anyInt())).thenAnswer(inv -> {
            Integer vid = inv.getArgument(0);
            if (welcomeVoucher != null && vid.equals(welcomeVoucher.getVoucherId())
                    && welcomeVoucher.getQuantity() != null && welcomeVoucher.getQuantity() > 0) {
                welcomeVoucher.setQuantity(welcomeVoucher.getQuantity() - 1);
                return 1;
            }
            return 0;
        });
        lenient().when(paymentRepository.findFirstByOrder_OrderIdAndPaymentPurposeOrderByPaidAtDesc(anyInt(), any()))
                .thenReturn(Optional.empty());
        lenient().when(paymentRepository.saveAndFlush(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private QrOrderSubmitRequest buildOrderReq(int qty) {
        QrOrderSubmitRequest.QrCartItemRequest item = new QrOrderSubmitRequest.QrCartItemRequest();
        item.setDishId(5);
        item.setQuantity(qty);
        QrOrderSubmitRequest req = new QrOrderSubmitRequest();
        req.setTableCode("T1-B01");
        req.setQrToken(table.getQrToken());
        req.setItems(List.of(item));
        return req;
    }

    @Test
    void walkInAllowed_whenNextBookingAtLeast60MinutesAway() {
        fixTime(10, 15); // 105 mins before 12:00

        QrTableSessionResponse session = qrOrderService.getTableSession("T1-B01");

        assertEquals("IDLE", session.getServingMode());
        assertEquals("AVAILABLE", session.getTableStatus());
        assertTrue(session.isWalkInAllowed());
        assertNull(session.getReservationCode());
        assertEquals("SAV-564429", session.getNextBookingCode());
    }

    @Test
    void walkInLocked_whenNextBookingUnder60MinutesAway_forBothWaiterAndQr() {
        fixTime(11, 15); // 45 mins before 12:00 (< 60m)

        QrTableSessionResponse session = qrOrderService.getTableSession("T1-B01");
        assertEquals("IDLE", session.getServingMode());
        assertEquals("RESERVED", session.getTableStatus());
        assertFalse(session.isWalkInAllowed());

        assertThrows(IllegalArgumentException.class,
                () -> qrOrderService.updateTableStatusByWaiter("T1-B01", "SEAT_WALKIN", null, null));

        assertThrows(IllegalArgumentException.class,
                () -> qrOrderService.submitQrOrder(buildOrderReq(1), null, false));
    }

    @Test
    void walkInOrderAndCheckout_doesNotTouchBookingStatusOrVoucher() {
        fixTime(10, 15); // 105 mins before 12:00 booking

        QrTableSessionResponse seated = qrOrderService.updateTableStatusByWaiter("T1-B01", "SEAT_WALKIN", null, null);
        assertEquals("WALK_IN", seated.getServingMode());
        assertEquals("OCCUPIED", seated.getTableStatus());
        assertNull(seated.getReservationCode());
        assertEquals(ReservationStatus.CONFIRMED, lunchBooking.getStatus());

        qrOrderService.submitQrOrder(buildOrderReq(1), null, false);
        storedItems.forEach(i -> i.setItemStatus(OrderItemStatus.SERVED));

        QrTableSessionResponse afterPay = qrOrderService.checkoutTableOrder("T1-B01", "CASH", null);

        // Walk-in paid full amount (389,000 VND) with NO booking voucher stolen
        assertEquals(0, BigDecimal.valueOf(389000).compareTo(activeOrderRef.get().getTotalAmount()));
        assertEquals(0, BigDecimal.ZERO.compareTo(activeOrderRef.get().getDiscountAmount()));
        // Lunch booking remains untouched at CONFIRMED!
        assertEquals(ReservationStatus.CONFIRMED, lunchBooking.getStatus());
        assertEquals(10, welcomeVoucher.getQuantity());
        assertEquals("CLEANING", afterPay.getTableStatus());
    }

    @Test
    void seatBookingAndCheckout_appliesBookingVoucherAndCompletesOnlyThatBooking() {
        fixTime(11, 45);

        QrTableSessionResponse seated = qrOrderService.updateTableStatusByWaiter("T1-B01", "SEAT_BOOKING", 101, null);
        assertEquals("BOOKING", seated.getServingMode());
        assertEquals("SAV-564429", seated.getReservationCode());
        assertEquals("WELCOME50", seated.getAppliedVoucherCode());
        assertEquals(ReservationStatus.SEATED, lunchBooking.getStatus());

        qrOrderService.submitQrOrder(buildOrderReq(1), null, true); // 389,000 VND >= 300,000 min
        storedItems.forEach(i -> i.setItemStatus(OrderItemStatus.SERVED));

        qrOrderService.checkoutTableOrder("T1-B01", "CASH", null);

        // 15% off 389,000 = 58,350 -> 330,650 VND
        assertEquals(0, BigDecimal.valueOf(58350).compareTo(activeOrderRef.get().getDiscountAmount()));
        assertEquals(0, BigDecimal.valueOf(330650).compareTo(activeOrderRef.get().getTotalAmount()));
        assertEquals(ReservationStatus.COMPLETED, lunchBooking.getStatus());
        assertEquals(ReservationStatus.CONFIRMED, dinnerBooking.getStatus());
        assertEquals(9, welcomeVoucher.getQuantity());
    }

    @Test
    void overdueBookingBlocksWalkInUntilMarkedNoShow() {
        fixTime(12, 20); // Past 12:00 start, guest has not arrived

        QrTableSessionResponse beforeNoShow = qrOrderService.getTableSession("T1-B01");
        assertFalse(beforeNoShow.isWalkInAllowed());

        QrTableSessionResponse afterNoShow = qrOrderService.updateTableStatusByWaiter("T1-B01", "MARK_NO_SHOW", 101, null);
        assertEquals(ReservationStatus.NO_SHOW, lunchBooking.getStatus());
        assertTrue(afterNoShow.isWalkInAllowed()); // Dinner booking is 19:00 (> 60m away)
        assertEquals("AVAILABLE", afterNoShow.getTableStatus());
    }

    @Test
    void seatBookingAfterWalkInHasDishes_isRejectedWhileEmptyWalkInCanTransferCleanly() {
        fixTime(10, 45); // 75 mins before 12:00
        // Walk-in chưa gọi món -> được phép chuyển sang phục vụ Booking
        QrTableSessionResponse emptyWalkIn = qrOrderService.updateTableStatusByWaiter("T1-B01", "SEAT_WALKIN", null, null);
        assertEquals("WALK_IN", emptyWalkIn.getServingMode());

        QrTableSessionResponse transferred = qrOrderService.updateTableStatusByWaiter("T1-B01", "SEAT_BOOKING", 101, null);
        assertEquals("BOOKING", transferred.getServingMode());
        assertEquals("SAV-564429", transferred.getReservationCode());

        // Đưa lại bàn về trạng thái Walk-in có món -> phải chặn SEAT_BOOKING (VĐ-BIZ-02)
        activeOrderRef.set(null);
        storedItems.clear();
        table.setStatus(TableStatus.AVAILABLE);
        lunchBooking.setStatus(ReservationStatus.CONFIRMED);

        qrOrderService.updateTableStatusByWaiter("T1-B01", "SEAT_WALKIN", null, null);
        qrOrderService.submitQrOrder(buildOrderReq(1), null, true);
        assertEquals(0, BigDecimal.ZERO.compareTo(activeOrderRef.get().getDiscountAmount()));

        assertThrows(IllegalArgumentException.class,
                () -> qrOrderService.updateTableStatusByWaiter("T1-B01", "SEAT_BOOKING", 101, null));
        assertNull(activeOrderRef.get().getReservation(), "Walk-in order must stay unlinked after rejected switch");
        assertEquals(ReservationStatus.CONFIRMED, lunchBooking.getStatus());
    }

    @Test
    void publicQrOrder_ignoresManualVoucherForWalkIn() {
        fixTime(10, 15);
        QrOrderSubmitRequest craftedReq = buildOrderReq(1);
        craftedReq.setVoucherCode("WELCOME50");

        QrTableSessionResponse session = qrOrderService.submitQrOrder(craftedReq, null, false);

        assertEquals("WALK_IN", session.getServingMode());
        assertNull(session.getAppliedVoucherCode());
        assertEquals(0, BigDecimal.ZERO.compareTo(session.getDiscountAmount()));
        assertEquals(0, BigDecimal.valueOf(389000).compareTo(session.getTotalAmount()));
    }

    @Test
    void getTableSession_includesUpcomingFutureBookingsWithoutBlockingTodayWalkIn() {
        fixTime(10, 15);
        Reservation tomorrowBooking = Reservation.builder()
                .reservationId(103)
                .reservationCode("SAV-TMR01")
                .customerName("Future Guest")
                .customerPhone("0903000111")
                .diningTable(table)
                .reservationDate(TEST_DATE.plusDays(1))
                .reservationTime(LocalTime.of(12, 0))
                .durationMinutes(120)
                .endTime(LocalTime.of(14, 0))
                .guestCount(2)
                .status(ReservationStatus.CONFIRMED)
                .build();

        lenient().when(reservationRepository.findAllByTableFromDate(eq(1), any(LocalDate.class)))
                .thenReturn(List.of(lunchBooking, tomorrowBooking));

        QrTableSessionResponse session = qrOrderService.getTableSession("T1-B01");

        assertTrue(session.isWalkInAllowed());
        assertEquals(2, session.getTableReservations().size());
        QrTableSessionResponse.TableReservationItemDto futureDto = session.getTableReservations().get(1);
        assertEquals("SAV-TMR01", futureDto.getReservationCode());
        assertEquals(TEST_DATE.plusDays(1).toString(), futureDto.getReservationDate());
        assertFalse(futureDto.isCanCheckIn());
        assertFalse(futureDto.isCanMarkNoShow());
    }
}
