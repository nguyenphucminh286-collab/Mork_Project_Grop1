package vn.edu.fpt.savora.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import vn.edu.fpt.savora.dto.request.PasGoReservationRequest;
import vn.edu.fpt.savora.dto.response.ChefKitchenItemResponse;
import vn.edu.fpt.savora.dto.response.QrTableSessionResponse;
import vn.edu.fpt.savora.dto.response.ReservationDetailResponse;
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
import vn.edu.fpt.savora.enums.OrderStatus;
import vn.edu.fpt.savora.enums.OrderType;
import vn.edu.fpt.savora.enums.PaymentMethod;
import vn.edu.fpt.savora.enums.PaymentPurpose;
import vn.edu.fpt.savora.enums.PaymentStatus;
import vn.edu.fpt.savora.enums.ReservationStatus;
import vn.edu.fpt.savora.enums.TableStatus;
import vn.edu.fpt.savora.enums.VoucherStatus;
import vn.edu.fpt.savora.enums.WalletTransactionStatus;
import vn.edu.fpt.savora.repository.DiningTableRepository;
import vn.edu.fpt.savora.repository.DishRepository;
import vn.edu.fpt.savora.repository.OrderItemRepository;
import vn.edu.fpt.savora.repository.PaymentRepository;
import vn.edu.fpt.savora.repository.ReservationRepository;
import vn.edu.fpt.savora.repository.RestaurantOrderRepository;
import vn.edu.fpt.savora.repository.UserRepository;
import vn.edu.fpt.savora.repository.VoucherRepository;
import vn.edu.fpt.savora.repository.WalletTransactionRepository;
import vn.edu.fpt.savora.scheduler.ReservationScheduler;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Kiểm thử tích hợp cho nhóm P1-D:
 * - VĐ-DB-02 & P1-DEPOSIT: Nhiều payment (DEPOSIT/SETTLEMENT/REFUND) trên cùng order/reservation,
 *   pre-order món trước khi đến, trừ tiền cọc khi thanh toán và hoàn/mất cọc theo mốc >= 2 giờ.
 * - P1-SCHED: Scheduler giữ bàn 60 phút, tự chuyển NO_SHOW sau 15 phút trễ và EXPIRED voucher hết hạn.
 */
@SpringBootTest
@ActiveProfiles("render")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:savora_p1d_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "ai.gemini.api-key=",
        "gemini.api-key=",
        "spring.autoconfigure.exclude=org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration,org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration"
})
class P1DDepositAndSchedulerIntegrationTest {

    @Autowired
    private ReservationService reservationService;
    @Autowired
    private QrOrderService qrOrderService;
    @Autowired
    private WalletService walletService;
    @Autowired
    private AdminPortalService adminPortalService;
    @Autowired
    private ReservationScheduler reservationScheduler;
    @Autowired
    private DiningTableRepository diningTableRepository;
    @Autowired
    private DishRepository dishRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private ReservationRepository reservationRepository;
    @Autowired
    private RestaurantOrderRepository restaurantOrderRepository;
    @Autowired
    private OrderItemRepository orderItemRepository;
    @Autowired
    private PaymentRepository paymentRepository;
    @Autowired
    private WalletTransactionRepository walletTransactionRepository;
    @Autowired
    private VoucherRepository voucherRepository;

    private PasGoReservationRequest baseReq(DiningTable table, LocalDate date, LocalTime time, int adults, Dish preDish) {
        return baseReq(table, date, time, adults, preDish, "WALLET");
    }

    private PasGoReservationRequest baseReq(DiningTable table, LocalDate date, LocalTime time, int adults, Dish preDish, String depositMethod) {
        PasGoReservationRequest req = new PasGoReservationRequest();
        req.setTableId(table.getTableId());
        req.setReservationDate(date);
        req.setReservationTime(time);
        req.setAdultCount(adults);
        req.setChildCount(0);
        req.setCustomerName("Deposit Tester");
        req.setCustomerPhone("0912345678");
        req.setDepositPaymentMethod(depositMethod);
        if (preDish != null) {
            PasGoReservationRequest.PreOrderItemRequest poi = new PasGoReservationRequest.PreOrderItemRequest();
            poi.setDishId(preDish.getDishId());
            poi.setQuantity(2);
            req.setPreOrderItems(List.of(poi));
        }
        return req;
    }

    @Test
    void walletTopUpBookingPreOrderHeldFromKitchenUntilCheckInAnd15mSettlementQr() {
        LocalDate testDate = LocalDate.now().plusDays(1);
        Clock morningClock = Clock.fixed(
                LocalDateTime.of(testDate, LocalTime.of(10, 0)).atZone(ZoneId.systemDefault()).toInstant(),
                ZoneId.systemDefault()
        );
        walletService.setClock(morningClock);
        reservationService.setClock(morningClock);
        qrOrderService.setClock(morningClock);
        try {
            User customer = userRepository.findByEmailIgnoreCase("customer@savora.vn").orElseThrow();
            User admin = userRepository.findByEmailIgnoreCase("admin@savora.vn").orElseThrow();
            DiningTable vip = diningTableRepository.findByTableCodeIgnoreCase("VIP-01").orElseThrow();
            Dish dish = dishRepository.findAll().stream()
                    .filter(d -> d.getStatus() == DishStatus.AVAILABLE)
                    .findFirst()
                    .orElseThrow();

            BigDecimal balStart = walletService.getCustomerBalance(customer.getUserId());
            @SuppressWarnings("unchecked")
            BigDecimal revenueBeforeTopUp = new BigDecimal(String.valueOf(
                    ((Map<String, Object>) adminPortalService.getAdminDashboardOverview().get("kpis")).get("totalRevenue")));

            // 1. Nạp 2,000,000 VND qua VietQR 15p và Admin duyệt -> số dư Ví tăng, KHÔNG tính nhầm vào F&B totalRevenue
            Map<String, Object> topUp = walletService.createTopUpRequest(customer.getUserId(), BigDecimal.valueOf(2_000_000));
            Integer topUpId = ((Number) topUp.get("txId")).intValue();
            assertEquals("PENDING", topUp.get("status"));
            assertTrue(((Number) topUp.get("expiresInSeconds")).longValue() > 800);
            walletService.confirmTopUpTransferSent(topUpId, customer.getUserId());
            walletService.approveTopUp(topUpId, admin.getUserId());

            BigDecimal balAfterTopUp = walletService.getCustomerBalance(customer.getUserId());
            assertEquals(0, balStart.add(BigDecimal.valueOf(2_000_000)).compareTo(balAfterTopUp));
            @SuppressWarnings("unchecked")
            BigDecimal revenueAfterTopUp = new BigDecimal(String.valueOf(
                    ((Map<String, Object>) adminPortalService.getAdminDashboardOverview().get("kpis")).get("totalRevenue")));
            assertEquals(0, revenueBeforeTopUp.compareTo(revenueAfterTopUp),
                    "Wallet top-up must NEVER double-count into F&B totalRevenue");

            BigDecimal dishPrice = dish.getDiscountPrice() != null ? dish.getDiscountPrice() : dish.getPrice();
            BigDecimal expectedPreTotal = dishPrice.multiply(BigDecimal.valueOf(2));
            BigDecimal expectedDeposit = BigDecimal.valueOf(200_000)
                    .add(expectedPreTotal.multiply(BigDecimal.valueOf(50)).divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP));

            // 2. Đặt bàn VIP + 2 món đặt trước bằng Ví -> trừ tiền Ví ngay, món PRE_ORDER CHƯA được đẩy lên Bếp
            ReservationDetailResponse detail = reservationService.createPasGoReservation(
                    baseReq(vip, testDate, LocalTime.of(19, 0), 4, dish, "WALLET"),
                    customer.getUserId()
            );
            assertEquals("CONFIRMED", detail.getStatus());
            assertEquals("PAID", detail.getDepositStatus());
            assertEquals("WALLET", detail.getDepositPaymentMethod());
            assertEquals(0, expectedDeposit.compareTo(detail.getDepositAmount()));
            assertEquals(0, expectedPreTotal.compareTo(detail.getPreOrderTotal()));
            assertEquals(0, balAfterTopUp.subtract(expectedDeposit).compareTo(walletService.getCustomerBalance(customer.getUserId())));

            List<Payment> initialResPayments = paymentRepository.findByReservation_ReservationIdOrderByPaidAtDesc(detail.getReservationId());
            assertEquals(1, initialResPayments.size());
            assertEquals(PaymentPurpose.DEPOSIT, initialResPayments.get(0).getPaymentPurpose());
            assertEquals(PaymentMethod.WALLET, initialResPayments.get(0).getPaymentMethod());
            assertEquals(PaymentStatus.PAID, initialResPayments.get(0).getPaymentStatus());

            RestaurantOrder preOrder = restaurantOrderRepository
                    .findFirstByReservation_ReservationIdAndOrderTypeAndStatusInOrderByCreatedAtDesc(
                            detail.getReservationId(), OrderType.PRE_ORDER, List.of(OrderStatus.OPEN))
                    .orElseThrow();
            List<Integer> preOrderItemIds = orderItemRepository.findByOrder_OrderIdOrderByCreatedAtDesc(preOrder.getOrderId())
                    .stream().map(OrderItem::getOrderItemId).toList();
            List<ChefKitchenItemResponse> queueBeforeCheckIn = qrOrderService.getChefKitchenQueue();
            assertFalse(queueBeforeCheckIn.stream().anyMatch(k -> preOrderItemIds.contains(k.getOrderItemId())),
                    "Pre-ordered dishes MUST NOT enter Chef Kitchen Queue before customer check-in");

            // 3. Khách check-in lúc 18:50 -> chuyển PRE_ORDER -> DINE_IN & đẩy món lên Bếp
            Clock arrivalClock = Clock.fixed(
                    LocalDateTime.of(testDate, LocalTime.of(18, 50)).atZone(ZoneId.systemDefault()).toInstant(),
                    ZoneId.systemDefault()
            );
            qrOrderService.setClock(arrivalClock);
            QrTableSessionResponse seated = qrOrderService.updateTableStatusByWaiter(
                    vip.getTableCode(), "SEAT_BOOKING", detail.getReservationId(), null);

            assertEquals("BOOKING", seated.getServingMode());
            assertNotNull(seated.getOrderId());
            assertEquals(1, seated.getPlacedItems().size());
            assertEquals(0, expectedDeposit.compareTo(seated.getDepositPaidAmount()));
            BigDecimal expectedBalance = expectedPreTotal.subtract(expectedDeposit).max(BigDecimal.ZERO);
            assertEquals(0, expectedBalance.compareTo(seated.getRemainingBalanceDue()));

            Integer orderId = seated.getOrderId();
            Integer itemId = seated.getPlacedItems().get(0).getOrderItemId();
            assertTrue(qrOrderService.getChefKitchenQueue().stream().anyMatch(k -> k.getOrderItemId().equals(itemId)),
                    "Promoted DINE_IN order items must appear in Chef Kitchen Queue after check-in");

            // 4. Bếp nấu & phục vụ -> Chặn CARD/VN_PAY/WALLET -> Test mã QR bàn hết hạn sau 15 phút -> Tạo mới QR & Checkout
            qrOrderService.updateKitchenItemStatusByChef(itemId, "COOKING");
            qrOrderService.updateKitchenItemStatusByChef(itemId, "READY");
            qrOrderService.markOrderItemServed(itemId);

            assertThrows(IllegalArgumentException.class,
                    () -> qrOrderService.checkoutTableOrder(vip.getTableCode(), "CARD", null));
            assertThrows(IllegalArgumentException.class,
                    () -> qrOrderService.checkoutTableOrder(vip.getTableCode(), "VN_PAY", null));
            assertThrows(IllegalArgumentException.class,
                    () -> qrOrderService.checkoutTableOrder(vip.getTableCode(), "WALLET", null));

            QrTableSessionResponse qrGenerated = qrOrderService.generateTablePaymentQr(vip.getTableCode());
            assertNotNull(qrGenerated.getPaymentQrExpiresInSeconds());
            assertTrue(qrGenerated.getPaymentQrExpiresInSeconds() > 800);

            Clock expiredQrClock = Clock.fixed(
                    LocalDateTime.of(testDate, LocalTime.of(19, 6)).atZone(ZoneId.systemDefault()).toInstant(),
                    ZoneId.systemDefault()
            );
            qrOrderService.setClock(expiredQrClock);
            IllegalArgumentException expiredEx = assertThrows(IllegalArgumentException.class,
                    () -> qrOrderService.checkoutTableOrder(vip.getTableCode(), "BANK_TRANSFER", null));
            assertTrue(expiredEx.getMessage().contains("15 minutes"));

            qrOrderService.generateTablePaymentQr(vip.getTableCode());
            qrOrderService.checkoutTableOrder(vip.getTableCode(), "BANK_TRANSFER", null);

            List<Payment> orderPayments = paymentRepository.findAllByOrder_OrderIdOrderByPaidAtDesc(orderId);
            assertEquals(2, orderPayments.size(), "Order must cleanly hold both DEPOSIT and SETTLEMENT payment rows");
            Payment settlement = orderPayments.stream()
                    .filter(p -> p.getPaymentPurpose() == PaymentPurpose.SETTLEMENT)
                    .findFirst().orElseThrow();
            assertEquals(0, expectedBalance.compareTo(settlement.getPaidAmount()));
            assertEquals(DepositStatus.APPLIED,
                    reservationRepository.findById(detail.getReservationId()).orElseThrow().getDepositStatus());
        } finally {
            walletService.setClock(Clock.systemDefaultZone());
            reservationService.setClock(Clock.systemDefaultZone());
            qrOrderService.setClock(Clock.systemDefaultZone());
        }
    }

    @Test
    void walletRefundPolicyAndBankTransfer15MinQrVerificationAndBlocking() {
        LocalDate testDate = LocalDate.now().plusDays(3);
        User customer = userRepository.findByEmailIgnoreCase("customer@savora.vn").orElseThrow();
        User admin = userRepository.findByEmailIgnoreCase("admin@savora.vn").orElseThrow();
        DiningTable vip2 = diningTableRepository.saveAndFlush(DiningTable.builder()
                .tableCode("VIP-TEST-REFUND")
                .tableName("VIP Refund Test Table")
                .area("VIP Zone")
                .capacity(8)
                .status(TableStatus.AVAILABLE)
                .build());

        Clock bookingClock = Clock.fixed(
                LocalDateTime.of(testDate, LocalTime.of(10, 0)).atZone(ZoneId.systemDefault()).toInstant(),
                ZoneId.systemDefault()
        );
        walletService.setClock(bookingClock);
        reservationService.setClock(bookingClock);
        qrOrderService.setClock(bookingClock);
        reservationScheduler.setClock(bookingClock);
        try {
            // Cấp thêm 500,000 vào ví customer để test đặt + hoàn tiền cọc VIP (200,000)
            Map<String, Object> t = walletService.createTopUpRequest(customer.getUserId(), BigDecimal.valueOf(500_000));
            walletService.approveTopUp(((Number) t.get("txId")).intValue(), admin.getUserId());
            BigDecimal balBeforeEarlyBook = walletService.getCustomerBalance(customer.getUserId());

            // 1. Chặn VN_PAY & số dư ví không đủ (cố đặt cọc > số dư)
            assertThrows(IllegalArgumentException.class, () -> reservationService.createPasGoReservation(
                    baseReq(vip2, testDate, LocalTime.of(18, 0), 4, null, "VN_PAY"), customer.getUserId()));

            // 2. Đặt bằng WALLET lúc 19:00 -> hủy lúc 16:30 (>= 2h) => REFUNDED 100% về Ví
            ReservationDetailResponse earlyBooking = reservationService.createPasGoReservation(
                    baseReq(vip2, testDate, LocalTime.of(19, 0), 4, null, "WALLET"), customer.getUserId());
            assertEquals(0, balBeforeEarlyBook.subtract(BigDecimal.valueOf(200_000))
                    .compareTo(walletService.getCustomerBalance(customer.getUserId())));

            Clock cancelEarlyClock = Clock.fixed(
                    LocalDateTime.of(testDate, LocalTime.of(16, 30)).atZone(ZoneId.systemDefault()).toInstant(),
                    ZoneId.systemDefault()
            );
            walletService.setClock(cancelEarlyClock);
            reservationService.setClock(cancelEarlyClock);
            ReservationDetailResponse refunded = reservationService.cancelCustomerReservation(
                    earlyBooking.getReservationId(), customer.getUserId(), "Schedule changed early");
            assertEquals("REFUNDED", refunded.getDepositStatus());
            assertEquals(0, balBeforeEarlyBook.compareTo(walletService.getCustomerBalance(customer.getUserId())),
                    "Early cancellation refund must credit 100% back into customer Wallet");
            assertTrue(paymentRepository.findByReservation_ReservationIdOrderByPaidAtDesc(earlyBooking.getReservationId())
                    .stream().anyMatch(p -> p.getPaymentPurpose() == PaymentPurpose.REFUND && p.getPaymentStatus() == PaymentStatus.REFUNDED));

            // 3. Đặt bằng BANK_TRANSFER (VietQR 15p) -> PENDING + DEPOSIT PENDING, KHÔNG thể Check-in khi chưa duyệt
            walletService.setClock(bookingClock);
            reservationService.setClock(bookingClock);
            ReservationDetailResponse qrRes = reservationService.createPasGoReservation(
                    baseReq(vip2, testDate, LocalTime.of(20, 0), 4, null, "BANK_TRANSFER"), customer.getUserId());
            assertEquals("PENDING", qrRes.getStatus());
            assertEquals("PENDING", qrRes.getDepositStatus());
            assertNotNull(qrRes.getDepositExpiresInSeconds());

            IllegalArgumentException unverifiedSeatEx = assertThrows(IllegalArgumentException.class,
                    () -> qrOrderService.updateTableStatusByWaiter(vip2.getTableCode(), "SEAT_BOOKING", qrRes.getReservationId(), null));
            assertTrue(unverifiedSeatEx.getMessage().toLowerCase().contains("awaiting admin vietqr deposit verification"));

            // Hủy khi chưa được Admin duyệt -> đánh dấu FAILED, KHÔNG hoàn tiền khống vào ví
            BigDecimal balBeforeCancelPending = walletService.getCustomerBalance(customer.getUserId());
            ReservationDetailResponse cancelledPending = reservationService.cancelCustomerReservation(
                    qrRes.getReservationId(), customer.getUserId(), "Changed mind before transfer");
            assertEquals("FAILED", cancelledPending.getDepositStatus());
            assertEquals(0, balBeforeCancelPending.compareTo(walletService.getCustomerBalance(customer.getUserId())));

            // 4. Đặt QR -> Admin duyệt trong hạn 15p => CONFIRMED + PAID
            ReservationDetailResponse qrApprovedRes = reservationService.createPasGoReservation(
                    baseReq(vip2, testDate, LocalTime.of(21, 0), 4, null, "BANK_TRANSFER"), customer.getUserId());
            reservationService.confirmBookingQrSent(qrApprovedRes.getReservationId(), customer.getUserId());
            ReservationDetailResponse afterApprove = reservationService.approveQrDeposit(qrApprovedRes.getReservationId(), admin.getUserId());
            assertEquals("CONFIRMED", afterApprove.getStatus());
            assertEquals("PAID", afterApprove.getDepositStatus());

            // 5. Đặt QR nhưng quá 15 phút -> Admin duyệt bị từ chối & tự chuyển CANCELLED + FAILED
            ReservationDetailResponse qrExpiredRes = reservationService.createPasGoReservation(
                    baseReq(vip2, testDate.plusDays(1), LocalTime.of(19, 0), 4, null, "BANK_TRANSFER"), customer.getUserId());
            Clock after16Mins = Clock.fixed(
                    LocalDateTime.of(testDate, LocalTime.of(10, 16)).atZone(ZoneId.systemDefault()).toInstant(),
                    ZoneId.systemDefault()
            );
            reservationService.setClock(after16Mins);
            IllegalArgumentException lateApproveEx = assertThrows(IllegalArgumentException.class,
                    () -> reservationService.approveQrDeposit(qrExpiredRes.getReservationId(), admin.getUserId()));
            assertTrue(lateApproveEx.getMessage().contains("15 minutes"));
            Reservation expiredDb = reservationRepository.findById(qrExpiredRes.getReservationId()).orElseThrow();
            assertEquals(ReservationStatus.CANCELLED, expiredDb.getStatus());
            assertEquals(DepositStatus.FAILED, expiredDb.getDepositStatus());
        } finally {
            walletService.setClock(Clock.systemDefaultZone());
            reservationService.setClock(Clock.systemDefaultZone());
            qrOrderService.setClock(Clock.systemDefaultZone());
            reservationScheduler.setClock(Clock.systemDefaultZone());
        }
    }

    @Test
    void walletTopUpQrExpiresStrictlyAfter15Minutes() {
        LocalDate testDate = LocalDate.now().plusDays(5);
        Clock t0 = Clock.fixed(LocalDateTime.of(testDate, LocalTime.of(9, 0)).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        Clock t16 = Clock.fixed(LocalDateTime.of(testDate, LocalTime.of(9, 16)).atZone(ZoneId.systemDefault()).toInstant(), ZoneId.systemDefault());
        walletService.setClock(t0);
        try {
            User customer = userRepository.findByEmailIgnoreCase("customer@savora.vn").orElseThrow();
            User admin = userRepository.findByEmailIgnoreCase("admin@savora.vn").orElseThrow();
            BigDecimal balBefore = walletService.getCustomerBalance(customer.getUserId());

            Map<String, Object> req1 = walletService.createTopUpRequest(customer.getUserId(), BigDecimal.valueOf(300_000));
            Integer txId1 = ((Number) req1.get("txId")).intValue();

            Map<String, Object> req2 = walletService.createTopUpRequest(customer.getUserId(), BigDecimal.valueOf(400_000));
            Integer txId2 = ((Number) req2.get("txId")).intValue();

            walletService.setClock(t16);

            IllegalArgumentException confirmEx = assertThrows(IllegalArgumentException.class,
                    () -> walletService.confirmTopUpTransferSent(txId1, customer.getUserId()));
            assertTrue(confirmEx.getMessage().contains("15 minutes"));
            WalletTransaction db1 = walletTransactionRepository.findById(txId1).orElseThrow();
            assertEquals(WalletTransactionStatus.EXPIRED, db1.getStatus());

            IllegalArgumentException approveEx = assertThrows(IllegalArgumentException.class,
                    () -> walletService.approveTopUp(txId2, admin.getUserId()));
            assertTrue(approveEx.getMessage().contains("15 minutes"));
            WalletTransaction db2 = walletTransactionRepository.findById(txId2).orElseThrow();
            assertEquals(WalletTransactionStatus.EXPIRED, db2.getStatus());

            assertEquals(0, balBefore.compareTo(walletService.getCustomerBalance(customer.getUserId())));
        } finally {
            walletService.setClock(Clock.systemDefaultZone());
        }
    }

    @Test
    void sameDayWithin60MinutesNonVipPreOrderWithWalletUpdatesTableReservedAndDebitsWallet() {
        LocalDate today = LocalDate.now();
        Clock cNow = Clock.fixed(
                LocalDateTime.of(today, LocalTime.of(15, 24)).atZone(ZoneId.systemDefault()).toInstant(),
                ZoneId.systemDefault()
        );
        walletService.setClock(cNow);
        reservationService.setClock(cNow);
        try {
            User customer = userRepository.findByEmailIgnoreCase("customer@savora.vn").orElseThrow();
            User admin = userRepository.findByEmailIgnoreCase("admin@savora.vn").orElseThrow();
            DiningTable nonVip = diningTableRepository.findByTableCodeIgnoreCase("T1-B02").orElseThrow();
            Dish dish = dishRepository.findAll().stream()
                    .filter(d -> d.getStatus() == DishStatus.AVAILABLE)
                    .findFirst()
                    .orElseThrow();

            Map<String, Object> top = walletService.createTopUpRequest(customer.getUserId(), BigDecimal.valueOf(1_000_000));
            walletService.approveTopUp(((Number) top.get("txId")).intValue(), admin.getUserId());
            BigDecimal balBefore = walletService.getCustomerBalance(customer.getUserId());

            PasGoReservationRequest req = baseReq(nonVip, today, LocalTime.of(15, 30), 2, dish, "WALLET");
            req.setCustomerName("Nguyên Long");
            req.setCustomerPhone("0965480723");
            req.setCustomerEmail("long5002vg@gmail.com");
            req.setSpecialRequest("happy");
            req.getPreOrderItems().get(0).setQuantity(6);

            ReservationDetailResponse detail = reservationService.createPasGoReservation(req, customer.getUserId());
            assertEquals("CONFIRMED", detail.getStatus());
            assertEquals("PAID", detail.getDepositStatus());
            assertEquals("WALLET", detail.getDepositPaymentMethod());
            assertTrue(balBefore.compareTo(walletService.getCustomerBalance(customer.getUserId())) > 0);
            assertEquals(TableStatus.RESERVED, diningTableRepository.findById(nonVip.getTableId()).orElseThrow().getStatus());
        } finally {
            walletService.setClock(Clock.systemDefaultZone());
            reservationService.setClock(Clock.systemDefaultZone());
        }
    }

    @Test
    void schedulerHoldsTablesAt60MinutesMarksOverdueNoShowAfter15MinutesAndExpiresVouchers() {
        LocalDate testDate = LocalDate.now().plusDays(10);
        DiningTable schedTable = diningTableRepository.saveAndFlush(DiningTable.builder()
                .tableCode("T-SCHED-01")
                .tableName("Scheduler Table")
                .area("VIP Zone")
                .capacity(6)
                .status(TableStatus.AVAILABLE)
                .build());

        Voucher expiredSoon = voucherRepository.saveAndFlush(Voucher.builder()
                .voucherCode("SCHEDEXP10")
                .description("Expiring voucher")
                .discountPercent(10)
                .quantity(10)
                .startDate(testDate.minusDays(5).atStartOfDay())
                .endDate(LocalDateTime.of(testDate, LocalTime.of(17, 0)))
                .status(VoucherStatus.ACTIVE)
                .build());

        Reservation upcoming = reservationRepository.saveAndFlush(Reservation.builder()
                .reservationCode("SAV-SCHED-01")
                .customerName("Scheduler Guest")
                .customerPhone("0908889990")
                .diningTable(schedTable)
                .reservationDate(testDate)
                .reservationTime(LocalTime.of(19, 0))
                .adultCount(2)
                .depositAmount(BigDecimal.valueOf(200_000))
                .depositStatus(DepositStatus.PAID)
                .status(ReservationStatus.CONFIRMED)
                .build());

        RestaurantOrder preOrder = restaurantOrderRepository.saveAndFlush(RestaurantOrder.builder()
                .orderCode("PRE-SCHED-01")
                .diningTable(schedTable)
                .reservation(upcoming)
                .orderType(OrderType.PRE_ORDER)
                .status(OrderStatus.OPEN)
                .build());

        try {
            // Lúc 18:15 (45 phút trước 19:00) -> giữ bàn AVAILABLE -> RESERVED & expire voucher hết hạn 17:00
            reservationScheduler.setClock(Clock.fixed(
                    LocalDateTime.of(testDate, LocalTime.of(18, 15)).atZone(ZoneId.systemDefault()).toInstant(),
                    ZoneId.systemDefault()
            ));
            reservationScheduler.runReservationLifecycleMaintenance();

            assertEquals(TableStatus.RESERVED,
                    diningTableRepository.findById(schedTable.getTableId()).orElseThrow().getStatus());
            assertEquals(VoucherStatus.EXPIRED,
                    voucherRepository.findById(expiredSoon.getVoucherId()).orElseThrow().getStatus());

            // Lúc 19:20 (trễ 20 phút > 15 phút) -> tự động NO_SHOW, mất cọc FORFEITED, hủy PRE_ORDER & nhả bàn AVAILABLE
            reservationScheduler.setClock(Clock.fixed(
                    LocalDateTime.of(testDate, LocalTime.of(19, 20)).atZone(ZoneId.systemDefault()).toInstant(),
                    ZoneId.systemDefault()
            ));
            reservationScheduler.runReservationLifecycleMaintenance();

            Reservation afterNoShow = reservationRepository.findById(upcoming.getReservationId()).orElseThrow();
            assertEquals(ReservationStatus.NO_SHOW, afterNoShow.getStatus());
            assertEquals(DepositStatus.FORFEITED, afterNoShow.getDepositStatus());
            assertEquals(OrderStatus.CANCELLED,
                    restaurantOrderRepository.findById(preOrder.getOrderId()).orElseThrow().getStatus());
            assertEquals(TableStatus.AVAILABLE,
                    diningTableRepository.findById(schedTable.getTableId()).orElseThrow().getStatus());
        } finally {
            reservationScheduler.setClock(Clock.systemDefaultZone());
        }
    }
}
