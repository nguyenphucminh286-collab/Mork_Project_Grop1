package vn.edu.fpt.savora.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import vn.edu.fpt.savora.dto.request.QrOrderSubmitRequest;
import vn.edu.fpt.savora.dto.response.ChefKitchenItemResponse;
import vn.edu.fpt.savora.dto.response.QrTableSessionResponse;
import vn.edu.fpt.savora.entity.DiningTable;
import vn.edu.fpt.savora.entity.Dish;
import vn.edu.fpt.savora.entity.Reservation;
import vn.edu.fpt.savora.entity.RestaurantOrder;
import vn.edu.fpt.savora.entity.Voucher;
import vn.edu.fpt.savora.enums.DishStatus;
import vn.edu.fpt.savora.enums.OrderItemStatus;
import vn.edu.fpt.savora.enums.OrderStatus;
import vn.edu.fpt.savora.enums.ReservationStatus;
import vn.edu.fpt.savora.enums.TableStatus;
import vn.edu.fpt.savora.enums.VoucherStatus;
import vn.edu.fpt.savora.repository.DiningTableRepository;
import vn.edu.fpt.savora.repository.DishRepository;
import vn.edu.fpt.savora.repository.ReservationRepository;
import vn.edu.fpt.savora.repository.RestaurantOrderRepository;
import vn.edu.fpt.savora.repository.VoucherRepository;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Kiểm thử tích hợp JPA/H2 thật cho nhóm P1-B:
 * - VĐ-BIZ-03: Nhân viên gỡ voucher chủ động (voucherDetached=true) không bị tự gắn lại.
 * - VĐ-BIZ-04: Chỉ trừ lượt voucher khi discount > 0 và cập nhật nguyên tử (không âm quota).
 * - VĐ-BIZ-06: State machine chặt chẽ cho Kitchen Item, Order (OPEN -> PREPARING -> SERVED -> PAID -> CLOSED) & Table.
 */
@SpringBootTest
@ActiveProfiles("render")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:savora_p1b_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "ai.gemini.api-key=",
        "gemini.api-key=",
        "spring.autoconfigure.exclude=org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration,org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration"
})
class P1BBusinessLogicIntegrationTest {

    @Autowired
    private QrOrderService qrOrderService;
    @Autowired
    private DiningTableRepository diningTableRepository;
    @Autowired
    private DishRepository dishRepository;
    @Autowired
    private VoucherRepository voucherRepository;
    @Autowired
    private ReservationRepository reservationRepository;
    @Autowired
    private RestaurantOrderRepository restaurantOrderRepository;

    private Dish cheapDish() {
        return dishRepository.findAll().stream()
                .filter(d -> d.getStatus() == DishStatus.AVAILABLE)
                .min((a, b) -> {
                    BigDecimal pa = a.getDiscountPrice() != null ? a.getDiscountPrice() : a.getPrice();
                    BigDecimal pb = b.getDiscountPrice() != null ? b.getDiscountPrice() : b.getPrice();
                    return pa.compareTo(pb);
                })
                .orElseThrow();
    }

    private QrOrderSubmitRequest staffOrderReq(String tableCode, Integer dishId, int qty) {
        QrOrderSubmitRequest.QrCartItemRequest item = new QrOrderSubmitRequest.QrCartItemRequest();
        item.setDishId(dishId);
        item.setQuantity(qty);
        QrOrderSubmitRequest req = new QrOrderSubmitRequest();
        req.setTableCode(tableCode);
        req.setItems(List.of(item));
        return req;
    }

    @Test
    void detachedBookingVoucherStaysRemovedAndZeroDiscountDoesNotConsumeQuotaAndAtomicLimitWorks() {
        LocalDate testDate = LocalDate.now();
        Clock noonClock = Clock.fixed(
                LocalDateTime.of(testDate, LocalTime.of(12, 5)).atZone(ZoneId.systemDefault()).toInstant(),
                ZoneId.systemDefault()
        );
        qrOrderService.setClock(noonClock);
        try {
            DiningTable table = diningTableRepository.saveAndFlush(DiningTable.builder()
                    .tableCode("T-P1B-01")
                    .tableName("P1B Test Table 1")
                    .area("1st Floor")
                    .capacity(4)
                    .status(TableStatus.AVAILABLE)
                    .build());

            Voucher highMinVoucher = voucherRepository.saveAndFlush(Voucher.builder()
                    .voucherCode("HIGHMIN99")
                    .description("Requires 5,000,000 VND")
                    .discountPercent(20)
                    .minOrderValue(BigDecimal.valueOf(5_000_000))
                    .maxDiscountAmount(BigDecimal.valueOf(500_000))
                    .quantity(5)
                    .startDate(testDate.minusDays(1).atStartOfDay())
                    .endDate(testDate.plusDays(10).atStartOfDay())
                    .status(VoucherStatus.ACTIVE)
                    .build());

            Voucher limitedOne = voucherRepository.saveAndFlush(Voucher.builder()
                    .voucherCode("LASTONE1")
                    .description("Only 1 left")
                    .discountPercent(10)
                    .minOrderValue(BigDecimal.valueOf(1000))
                    .maxDiscountAmount(BigDecimal.valueOf(100_000))
                    .quantity(1)
                    .startDate(testDate.minusDays(1).atStartOfDay())
                    .endDate(testDate.plusDays(10).atStartOfDay())
                    .status(VoucherStatus.ACTIVE)
                    .build());

            Reservation res = reservationRepository.saveAndFlush(Reservation.builder()
                    .reservationCode("SAV-P1B-DETACH")
                    .customerName("Detach Guest")
                    .customerPhone("0901122334")
                    .diningTable(table)
                    .voucher(highMinVoucher)
                    .reservationDate(testDate)
                    .reservationTime(LocalTime.of(12, 0))
                    .adultCount(2)
                    .childCount(0)
                    .status(ReservationStatus.CONFIRMED)
                    .build());

            Dish dish = cheapDish();
            qrOrderService.updateTableStatusByWaiter(table.getTableCode(), "SEAT_BOOKING", res.getReservationId(), null);
            qrOrderService.submitQrOrder(staffOrderReq(table.getTableCode(), dish.getDishId(), 1), null, true);

            // Nhân viên gỡ voucher trên đơn booking -> voucherDetached=true, thêm món mới vẫn không tự gắn lại (VĐ-BIZ-03)
            QrTableSessionResponse detachedSession = qrOrderService.applyVoucherToTableOrder(table.getTableCode(), "");
            assertNull(detachedSession.getAppliedVoucherCode());

            QrTableSessionResponse afterMoreFood = qrOrderService.submitQrOrder(
                    staffOrderReq(table.getTableCode(), dish.getDishId(), 1), null, true);
            assertNull(afterMoreFood.getAppliedVoucherCode(),
                    "Detached booking voucher must not silently re-attach when more items are ordered");

            afterMoreFood.getPlacedItems().forEach(i -> {
                qrOrderService.updateKitchenItemStatusByChef(i.getOrderItemId(), "COOKING");
                qrOrderService.updateKitchenItemStatusByChef(i.getOrderItemId(), "READY");
                qrOrderService.markOrderItemServed(i.getOrderItemId());
            });
            qrOrderService.checkoutTableOrder(table.getTableCode(), "CASH", null);
            assertEquals(5, voucherRepository.findById(highMinVoucher.getVoucherId()).orElseThrow().getQuantity());

            // Tạo đặt bàn mới gắn sẵn HIGHMIN99 (min 5M), khách ăn < 5M => discount = 0 -> checkout KHÔNG trừ quota (VĐ-BIZ-04)
            qrOrderService.updateTableStatusByWaiter(table.getTableCode(), "SET_AVAILABLE", null, null);
            Reservation lowSpendBooking = reservationRepository.saveAndFlush(Reservation.builder()
                    .reservationCode("SAV-P1B-ZERODISC")
                    .customerName("Zero Discount Guest")
                    .customerPhone("0909988776")
                    .diningTable(table)
                    .voucher(highMinVoucher)
                    .reservationDate(testDate)
                    .reservationTime(LocalTime.of(12, 10))
                    .adultCount(2)
                    .childCount(0)
                    .status(ReservationStatus.CONFIRMED)
                    .build());

            qrOrderService.updateTableStatusByWaiter(table.getTableCode(), "SEAT_BOOKING", lowSpendBooking.getReservationId(), null);
            QrTableSessionResponse lowSpendOrder = qrOrderService.submitQrOrder(
                    staffOrderReq(table.getTableCode(), dish.getDishId(), 1), null, true);
            assertEquals(0, BigDecimal.ZERO.compareTo(lowSpendOrder.getDiscountAmount()));

            lowSpendOrder.getPlacedItems().forEach(i -> {
                qrOrderService.updateKitchenItemStatusByChef(i.getOrderItemId(), "COOKING");
                qrOrderService.updateKitchenItemStatusByChef(i.getOrderItemId(), "READY");
                qrOrderService.markOrderItemServed(i.getOrderItemId());
            });
            qrOrderService.checkoutTableOrder(table.getTableCode(), "CASH", null);
            assertEquals(5, voucherRepository.findById(highMinVoucher.getVoucherId()).orElseThrow().getQuantity(),
                    "Voucher with 0 discount (< minOrderValue) must NOT consume quota");

            // Kiểm tra atomic decrement: LASTONE1 có quantity=1 -> lần 1 thành công (còn 0), lần 2 bị chặn
            qrOrderService.updateTableStatusByWaiter(table.getTableCode(), "SET_AVAILABLE", null, null);
            DiningTable secondTable = diningTableRepository.saveAndFlush(DiningTable.builder()
                    .tableCode("T-P1B-02")
                    .tableName("P1B Test Table 2")
                    .area("1st Floor")
                    .capacity(4)
                    .status(TableStatus.AVAILABLE)
                    .build());

            qrOrderService.submitQrOrder(staffOrderReq(table.getTableCode(), dish.getDishId(), 1), null, true);
            qrOrderService.applyVoucherToTableOrder(table.getTableCode(), "LASTONE1");
            qrOrderService.getTableSession(table.getTableCode()).getPlacedItems().forEach(i -> {
                qrOrderService.updateKitchenItemStatusByChef(i.getOrderItemId(), "COOKING");
                qrOrderService.updateKitchenItemStatusByChef(i.getOrderItemId(), "READY");
                qrOrderService.markOrderItemServed(i.getOrderItemId());
            });

            // Áp dụng cùng voucher khi quantity=1 cho bàn 2 trước khi bàn 1 thanh toán
            qrOrderService.submitQrOrder(staffOrderReq(secondTable.getTableCode(), dish.getDishId(), 1), null, true);
            qrOrderService.applyVoucherToTableOrder(secondTable.getTableCode(), "LASTONE1");
            qrOrderService.getTableSession(secondTable.getTableCode()).getPlacedItems().forEach(i -> {
                qrOrderService.updateKitchenItemStatusByChef(i.getOrderItemId(), "COOKING");
                qrOrderService.updateKitchenItemStatusByChef(i.getOrderItemId(), "READY");
                qrOrderService.markOrderItemServed(i.getOrderItemId());
            });

            qrOrderService.checkoutTableOrder(table.getTableCode(), "CASH", null);
            assertEquals(0, voucherRepository.findById(limitedOne.getVoucherId()).orElseThrow().getQuantity());

            // Bàn 2 thanh toán sau khi lượt cuối đã bị bàn 1 dùng -> phải bị từ chối, quota không thể âm!
            assertThrows(IllegalArgumentException.class,
                    () -> qrOrderService.checkoutTableOrder(secondTable.getTableCode(), "CASH", null));
            assertEquals(0, voucherRepository.findById(limitedOne.getVoucherId()).orElseThrow().getQuantity());
        } finally {
            qrOrderService.setClock(Clock.systemDefaultZone());
        }
    }

    @Test
    void kitchenOrderAndTableStateMachinesEnforceValidTransitions() {
        DiningTable table = diningTableRepository.saveAndFlush(DiningTable.builder()
                .tableCode("T-P1B-SM")
                .tableName("State Machine Table")
                .area("2nd Floor")
                .capacity(4)
                .status(TableStatus.AVAILABLE)
                .build());
        Dish dish = cheapDish();

        QrTableSessionResponse created = qrOrderService.submitQrOrder(
                staffOrderReq(table.getTableCode(), dish.getDishId(), 1), null, true);
        Integer orderId = created.getOrderId();
        Integer itemId = created.getPlacedItems().get(0).getOrderItemId();
        assertEquals("OPEN", created.getOrderStatus());

        // Bàn đang có đơn active -> không thể đánh dấu AVAILABLE trực tiếp
        assertThrows(IllegalArgumentException.class,
                () -> qrOrderService.updateTableStatusByWaiter(table.getTableCode(), "SET_AVAILABLE", null, null));

        // OPEN -> PREPARING khi bếp nấu
        ChefKitchenItemResponse cooking = qrOrderService.updateKitchenItemStatusByChef(itemId, "COOKING");
        assertEquals(OrderItemStatus.COOKING.name(), cooking.getItemStatus());
        assertEquals(OrderStatus.PREPARING, restaurantOrderRepository.findById(orderId).orElseThrow().getStatus());

        // Chuyển READY -> thử quay ngược COOKING phải bị chặn
        qrOrderService.updateKitchenItemStatusByChef(itemId, "READY");
        assertThrows(IllegalArgumentException.class,
                () -> qrOrderService.updateKitchenItemStatusByChef(itemId, "COOKING"));

        // Phục vụ xong tất cả món -> OrderStatus tự chuyển sang SERVED
        QrTableSessionResponse served = qrOrderService.markOrderItemServed(itemId);
        assertEquals("SERVED", served.getOrderStatus());
        assertThrows(IllegalArgumentException.class,
                () -> qrOrderService.updateKitchenItemStatusByChef(itemId, "READY"));

        // Thanh toán -> PAID + bàn CLEANING; dọn xong SET_AVAILABLE -> CLOSED + AVAILABLE
        qrOrderService.checkoutTableOrder(table.getTableCode(), "CASH", null);
        assertEquals(OrderStatus.PAID, restaurantOrderRepository.findById(orderId).orElseThrow().getStatus());

        QrTableSessionResponse cleaned = qrOrderService.updateTableStatusByWaiter(table.getTableCode(), "SET_AVAILABLE", null, null);
        assertEquals("AVAILABLE", cleaned.getTableStatus());
        assertEquals(OrderStatus.CLOSED, restaurantOrderRepository.findById(orderId).orElseThrow().getStatus());
    }
}
