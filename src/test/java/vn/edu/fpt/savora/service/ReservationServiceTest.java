package vn.edu.fpt.savora.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.fpt.savora.dto.response.TableAvailabilityResponse;
import vn.edu.fpt.savora.entity.DiningTable;
import vn.edu.fpt.savora.entity.Reservation;
import vn.edu.fpt.savora.entity.RestaurantOrder;
import vn.edu.fpt.savora.entity.User;
import vn.edu.fpt.savora.enums.OrderStatus;
import vn.edu.fpt.savora.enums.OrderType;
import vn.edu.fpt.savora.enums.ReservationStatus;
import vn.edu.fpt.savora.enums.TableStatus;
import vn.edu.fpt.savora.repository.DiningTableRepository;
import vn.edu.fpt.savora.repository.DishRepository;
import vn.edu.fpt.savora.repository.OrderItemRepository;
import vn.edu.fpt.savora.repository.PaymentRepository;
import vn.edu.fpt.savora.repository.ReservationRepository;
import vn.edu.fpt.savora.repository.RestaurantOrderRepository;
import vn.edu.fpt.savora.repository.UserRepository;
import vn.edu.fpt.savora.repository.VoucherRepository;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * Kiểm thử đơn vị cho ReservationService (VĐ-BIZ-05 & VĐ-BIZ-06):
 * - Tính chồng lấn turnaround theo LocalDateTime chuẩn xác qua mốc nửa đêm 00:00.
 * - Chặn khách hủy đơn đặt bàn sau khi giờ hẹn đã bắt đầu.
 */
@ExtendWith(MockitoExtension.class)
class ReservationServiceTest {

    @Mock
    private DiningTableRepository diningTableRepository;
    @Mock
    private DishRepository dishRepository;
    @Mock
    private VoucherRepository voucherRepository;
    @Mock
    private ReservationRepository reservationRepository;
    @Mock
    private RestaurantOrderRepository restaurantOrderRepository;
    @Mock
    private UserRepository userRepository;
    @Mock
    private OrderItemRepository orderItemRepository;
    @Mock
    private PaymentRepository paymentRepository;
    @Mock
    private WalletService walletService;
    @Mock
    private DishReviewService dishReviewService;

    private ReservationService reservationService;

    @BeforeEach
    void setUp() {
        reservationService = new ReservationService(
                diningTableRepository,
                reservationRepository,
                restaurantOrderRepository,
                voucherRepository,
                userRepository,
                dishRepository,
                orderItemRepository,
                paymentRepository,
                walletService,
                dishReviewService
        );
    }

    private void fixNow(LocalDate date, LocalTime time) {
        Clock fixed = Clock.fixed(
                LocalDateTime.of(date, time).atZone(ZoneId.systemDefault()).toInstant(),
                ZoneId.systemDefault()
        );
        reservationService.setClock(fixed);
    }

    @Test
    void overnightOccupiedOrderAndLateBookingOverlapCorrectlyAcrossMidnight() {
        LocalDate day1 = LocalDate.of(2026, 12, 10);
        LocalDate day2 = day1.plusDays(1);
        fixNow(day1, LocalTime.of(22, 40));

        DiningTable vipTable = DiningTable.builder()
                .tableId(1)
                .tableCode("VIP-01")
                .tableName("VIP Room")
                .area("VIP Zone")
                .capacity(8)
                .status(TableStatus.OCCUPIED)
                .build();

        // Đơn đang ngồi lúc 22:30 ngày D -> dự kiến giải phóng lúc 00:40 ngày D+1 (130 phút)
        RestaurantOrder lateOrder = RestaurantOrder.builder()
                .orderId(10)
                .diningTable(vipTable)
                .orderType(OrderType.DINE_IN)
                .status(OrderStatus.OPEN)
                .createdAt(LocalDateTime.of(day1, LocalTime.of(22, 30)))
                .build();

        when(diningTableRepository.findAllByOrderByTableCodeAsc()).thenReturn(List.of(vipTable));
        when(reservationRepository.findByReservationDateAndStatusIn(eq(day1), anyCollection())).thenReturn(List.of());
        when(reservationRepository.findByReservationDateAndStatusIn(eq(day1.minusDays(1)), anyCollection())).thenReturn(List.of());
        when(restaurantOrderRepository.findFirstByDiningTable_TableIdAndOrderTypeAndStatusInOrderByCreatedAtDesc(
                eq(1), eq(OrderType.DINE_IN), anyCollection()
        )).thenReturn(Optional.of(lateOrder));

        // Kiểm tra khung 23:00 cùng ngày D -> phải BỊ CHẶN dù 22:30+130m tràn sang 00:40 hôm sau
        List<TableAvailabilityResponse> lateEvening = reservationService.getRealTimeTableAvailability(
                day1, LocalTime.of(23, 0), 2, 0, "ALL"
        );
        assertEquals(1, lateEvening.size());
        assertFalse(lateEvening.get(0).isBookableForSlot(),
                "Late-evening occupied window wrapping past midnight must block overlapping slots");

        // Nếu chuyển đồng hồ sang ngày D+1 lúc 00:05 và có đặt bàn từ 21:00 hôm trước kéo dài 240p (tới 01:10 ngày D+1)
        fixNow(day2, LocalTime.of(0, 5));
        Reservation lateBanquet = Reservation.builder()
                .reservationId(55)
                .reservationCode("SAV-LATE")
                .diningTable(vipTable)
                .reservationDate(day1)
                .reservationTime(LocalTime.of(21, 0))
                .durationMinutes(240)
                .endTime(LocalTime.of(1, 0))
                .status(ReservationStatus.CONFIRMED)
                .build();
        vipTable.setStatus(TableStatus.AVAILABLE);

        when(reservationRepository.findByReservationDateAndStatusIn(eq(day1), anyCollection()))
                .thenReturn(List.of(lateBanquet));
        when(reservationRepository.findByReservationDateAndStatusIn(eq(day2), anyCollection()))
                .thenReturn(List.of());

        List<TableAvailabilityResponse> earlyMorning = reservationService.getRealTimeTableAvailability(
                day2, LocalTime.of(0, 30), 2, 0, "ALL"
        );
        assertFalse(earlyMorning.get(0).isBookableForSlot(),
                "Reservation spanning past midnight from previous day must block 00:30 next day");
    }

    @Test
    void customerCannotCancelReservationAfterScheduledStartTime() {
        LocalDate today = LocalDate.of(2026, 12, 10);
        fixNow(today, LocalTime.of(19, 5));

        User customer = User.builder().userId(7).build();
        Reservation started = Reservation.builder()
                .reservationId(88)
                .reservationCode("SAV-STARTED")
                .customer(customer)
                .reservationDate(today)
                .reservationTime(LocalTime.of(19, 0))
                .status(ReservationStatus.CONFIRMED)
                .build();

        when(reservationRepository.findByIdForUpdate(88)).thenReturn(Optional.of(started));

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> reservationService.cancelCustomerReservation(88, 7, "Too late")
        );
        assertTrue(ex.getMessage().contains("scheduled start time"));
        assertEquals(ReservationStatus.CONFIRMED, started.getStatus());
    }

    @Test
    void tablesSmallerThanPartySizeAreMarkedUnbookable() {
        LocalDate futureDay = LocalDate.of(2026, 12, 12);
        fixNow(LocalDate.of(2026, 12, 10), LocalTime.of(10, 0));

        DiningTable twoTop = DiningTable.builder()
                .tableId(1)
                .tableCode("T1-B01")
                .tableName("Table 01")
                .area("1st Floor")
                .capacity(2)
                .status(TableStatus.AVAILABLE)
                .build();
        DiningTable vipRoom = DiningTable.builder()
                .tableId(2)
                .tableCode("VIP-01")
                .tableName("VIP Suite")
                .area("VIP Zone")
                .capacity(8)
                .status(TableStatus.AVAILABLE)
                .build();

        when(diningTableRepository.findAllByOrderByTableCodeAsc()).thenReturn(List.of(twoTop, vipRoom));
        when(reservationRepository.findByReservationDateAndStatusIn(eq(futureDay), anyCollection())).thenReturn(List.of());
        when(reservationRepository.findByReservationDateAndStatusIn(eq(futureDay.minusDays(1)), anyCollection())).thenReturn(List.of());

        List<TableAvailabilityResponse> result = reservationService.getRealTimeTableAvailability(
                futureDay, LocalTime.of(19, 0), 5, 1, "ALL"
        );

        assertEquals(2, result.size());
        assertFalse(result.get(0).isBookableForSlot());
        assertTrue(result.get(0).getUnavailableReason().contains("Capacity max 2 seats"));
        assertTrue(result.get(1).isBookableForSlot());
    }
}
