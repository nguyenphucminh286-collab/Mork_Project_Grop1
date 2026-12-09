package vn.edu.fpt.savora.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import vn.edu.fpt.savora.entity.*;
import vn.edu.fpt.savora.enums.*;
import vn.edu.fpt.savora.repository.*;
import vn.edu.fpt.savora.service.WalletService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("render")
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:savora_sepay_it;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DEFAULT_NULL_ORDERING=HIGH;DB_CLOSE_DELAY=-1",
        "ai.gemini.api-key=",
        "gemini.api-key=",
        "savora.payment.sepay.webhook-api-key=savora-test-sepay-secret",
        "savora.payment.sepay.strict-account-check=true",
        "spring.autoconfigure.exclude=org.springframework.boot.security.oauth2.client.autoconfigure.OAuth2ClientAutoConfiguration,org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration"
})
class SepayWebhookIntegrationTest {

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private WalletTransactionRepository walletTransactionRepository;
    @Autowired
    private ReservationRepository reservationRepository;
    @Autowired
    private DiningTableRepository diningTableRepository;
    @Autowired
    private DishRepository dishRepository;
    @Autowired
    private RestaurantOrderRepository restaurantOrderRepository;
    @Autowired
    private OrderItemRepository orderItemRepository;
    @Autowired
    private BankWebhookLogRepository bankWebhookLogRepository;
    @Autowired
    private WalletService walletService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context)
                .apply(springSecurity())
                .build();
        bankWebhookLogRepository.deleteAll();
    }

    @Test
    void sepayWebhook_walletTopUp_creditsOnceAndBlocksDuplicateAndBadAuth() throws Exception {
        User customer = userRepository.findByEmailIgnoreCase("customer@savora.vn").orElseThrow();
        BigDecimal before = customer.getWalletBalance() != null ? customer.getWalletBalance() : BigDecimal.ZERO;

        var topUp = walletService.createTopUpRequest(customer.getUserId(), BigDecimal.valueOf(250000));
        String txCode = String.valueOf(topUp.get("txCode"));
        Integer txId = ((Number) topUp.get("txId")).intValue();
        String strippedCode = txCode.replace("-", ""); // Simulates banking app removing hyphens

        String body = """
                {
                  "id": 910001,
                  "gateway": "MBBank",
                  "transactionDate": "2026-12-03 15:20:00",
                  "accountNumber": "68686888686888",
                  "code": "",
                  "content": "MBVCB.5512.%s.CT tu NGUYEN VAN A",
                  "transferType": "in",
                  "transferAmount": 250000,
                  "referenceCode": "FT26337910001"
                }
                """.formatted(strippedCode);

        // 1. Missing/Wrong API key -> 401
        mockMvc.perform(post("/api/public/webhooks/sepay")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));

        // 2. Valid API key -> Auto-approves top-up and credits customer wallet
        mockMvc.perform(post("/api/public/webhooks/sepay")
                        .header("Authorization", "Apikey savora-test-sepay-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value("MATCHED_WALLET_TOPUP"))
                .andExpect(jsonPath("$.paymentCode").value(txCode));

        User updatedCustomer = userRepository.findById(customer.getUserId()).orElseThrow();
        assertEquals(0, before.add(BigDecimal.valueOf(250000)).compareTo(updatedCustomer.getWalletBalance()));
        WalletTransaction savedTx = walletTransactionRepository.findById(txId).orElseThrow();
        assertEquals(WalletTransactionStatus.APPROVED, savedTx.getStatus());

        // 3. Replaying same SePay id -> DUPLICATE_IGNORED, NO double credit
        mockMvc.perform(post("/api/public/webhooks/sepay")
                        .header("Authorization", "Apikey savora-test-sepay-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value("DUPLICATE_IGNORED"));

        User afterReplay = userRepository.findById(customer.getUserId()).orElseThrow();
        assertEquals(0, before.add(BigDecimal.valueOf(250000)).compareTo(afterReplay.getWalletBalance()));
    }

    @Test
    void sepayWebhook_underpaymentAndExpiredTopUp_doNotCreditWallet() throws Exception {
        User customer = userRepository.findByEmailIgnoreCase("customer@savora.vn").orElseThrow();
        BigDecimal startBal = customer.getWalletBalance() != null ? customer.getWalletBalance() : BigDecimal.ZERO;

        // Underpayment test
        var shortTopUp = walletService.createTopUpRequest(customer.getUserId(), BigDecimal.valueOf(300000));
        String shortCode = String.valueOf(shortTopUp.get("txCode"));
        Integer shortId = ((Number) shortTopUp.get("txId")).intValue();

        String shortBody = """
                {
                  "id": 910002,
                  "gateway": "MBBank",
                  "accountNumber": "68686888686888",
                  "content": "%s",
                  "transferType": "in",
                  "transferAmount": 100000,
                  "referenceCode": "FT26337910002"
                }
                """.formatted(shortCode);

        mockMvc.perform(post("/api/public/webhooks/sepay")
                        .header("Authorization", "Apikey savora-test-sepay-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(shortBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value("AMOUNT_MISMATCH"));

        assertEquals(WalletTransactionStatus.PENDING, walletTransactionRepository.findById(shortId).orElseThrow().getStatus());
        assertEquals(0, startBal.compareTo(userRepository.findById(customer.getUserId()).orElseThrow().getWalletBalance()));

        // Expired QR test
        var expTopUp = walletService.createTopUpRequest(customer.getUserId(), BigDecimal.valueOf(150000));
        Integer expId = ((Number) expTopUp.get("txId")).intValue();
        String expCode = String.valueOf(expTopUp.get("txCode"));
        WalletTransaction expEntity = walletTransactionRepository.findById(expId).orElseThrow();
        expEntity.setExpiresAt(LocalDateTime.now().minusMinutes(2));
        walletTransactionRepository.saveAndFlush(expEntity);

        String expBody = """
                {
                  "id": 910003,
                  "gateway": "MBBank",
                  "accountNumber": "68686888686888",
                  "content": "%s",
                  "transferType": "in",
                  "transferAmount": 150000,
                  "referenceCode": "FT26337910003"
                }
                """.formatted(expCode);

        mockMvc.perform(post("/api/public/webhooks/sepay")
                        .header("Authorization", "Apikey savora-test-sepay-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(expBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("EXPIRED_OR_UNMATCHED"));

        assertEquals(WalletTransactionStatus.EXPIRED, walletTransactionRepository.findById(expId).orElseThrow().getStatus());
        assertEquals(0, startBal.compareTo(userRepository.findById(customer.getUserId()).orElseThrow().getWalletBalance()));
    }

    @Test
    void sepayWebhook_bookingDepositAndTableBill_autoConfirmAndCheckout() throws Exception {
        User customer = userRepository.findByEmailIgnoreCase("customer@savora.vn").orElseThrow();
        DiningTable table = diningTableRepository.findByTableCodeIgnoreCase("T1-B02").orElseThrow();

        // 1. Booking QR Deposit (SAV-991122)
        Reservation pendingRes = reservationRepository.saveAndFlush(Reservation.builder()
                .reservationCode("SAV-991122")
                .customer(customer)
                .customerName("Minh Nguyen")
                .customerPhone("0901000002")
                .customerEmail("customer@savora.vn")
                .diningTable(table)
                .preferredArea(table.getArea())
                .reservationDate(LocalDate.now().plusDays(2))
                .reservationTime(LocalTime.of(19, 0))
                .durationMinutes(120)
                .adultCount(6)
                .childCount(0)
                .guestCount(6)
                .depositAmount(BigDecimal.valueOf(200000))
                .depositStatus(DepositStatus.PENDING)
                .pendingExpiresAt(LocalDateTime.now().plusMinutes(14))
                .status(ReservationStatus.PENDING)
                .build());

        String depBody = """
                {
                  "id": 910004,
                  "gateway": "MBBank",
                  "accountNumber": "68686888686888",
                  "content": "SAV 991122 dat coc ban VIP",
                  "transferType": "in",
                  "transferAmount": 200000,
                  "referenceCode": "FT26337910004"
                }
                """;

        mockMvc.perform(post("/api/public/webhooks/sepay")
                        .header("Authorization", "Apikey savora-test-sepay-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(depBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("MATCHED_BOOKING_DEPOSIT"))
                .andExpect(jsonPath("$.paymentCode").value("SAV-991122"));

        Reservation confirmedRes = reservationRepository.findById(pendingRes.getReservationId()).orElseThrow();
        assertEquals(ReservationStatus.CONFIRMED, confirmedRes.getStatus());
        assertEquals(DepositStatus.PAID, confirmedRes.getDepositStatus());

        // 2. Dine-in Table Bill Settlement (ORD-SAV-774455)
        Dish dish = dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE).get(0);
        BigDecimal itemPrice = dish.getDiscountPrice() != null ? dish.getDiscountPrice() : dish.getPrice();

        DiningTable billTable = diningTableRepository.findByTableCodeIgnoreCase("T1-B03").orElseThrow();
        billTable.setStatus(TableStatus.OCCUPIED);
        diningTableRepository.saveAndFlush(billTable);

        RestaurantOrder order = restaurantOrderRepository.saveAndFlush(RestaurantOrder.builder()
                .orderCode("ORD-SAV-774455")
                .diningTable(billTable)
                .orderType(OrderType.DINE_IN)
                .status(OrderStatus.SERVED)
                .subtotalAmount(itemPrice)
                .discountAmount(BigDecimal.ZERO)
                .totalAmount(itemPrice)
                .paymentQrAmount(itemPrice)
                .paymentQrExpiresAt(LocalDateTime.now().plusMinutes(14))
                .build());

        orderItemRepository.saveAndFlush(OrderItem.builder()
                .order(order)
                .dish(dish)
                .dishNameSnapshot(dish.getDishName())
                .quantity(1)
                .unitPrice(itemPrice)
                .itemStatus(OrderItemStatus.SERVED)
                .build());

        String billBody = """
                {
                  "id": 910005,
                  "gateway": "MBBank",
                  "accountNumber": "68686888686888",
                  "content": "Thanh toan ORDSAV774455",
                  "transferType": "in",
                  "transferAmount": %d,
                  "referenceCode": "FT26337910005"
                }
                """.formatted(itemPrice.longValue());

        mockMvc.perform(post("/api/public/webhooks/sepay")
                        .header("Authorization", "Apikey savora-test-sepay-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(billBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("MATCHED_ORDER_BILL"))
                .andExpect(jsonPath("$.paymentCode").value("ORD-SAV-774455"));

        RestaurantOrder settled = restaurantOrderRepository.findById(order.getOrderId()).orElseThrow();
        assertEquals(OrderStatus.PAID, settled.getStatus());
        DiningTable updatedBillTable = diningTableRepository.findById(billTable.getTableId()).orElseThrow();
        assertEquals(TableStatus.CLEANING, updatedBillTable.getStatus());
    }

    @Test
    void sepayWebhook_outgoingOrWrongAccountTransfers_areSafelyIgnored() throws Exception {
        String outBody = """
                {
                  "id": 910006,
                  "gateway": "MBBank",
                  "accountNumber": "68686888686888",
                  "content": "NAP-SAV-112233",
                  "transferType": "out",
                  "transferAmount": 100000
                }
                """;
        mockMvc.perform(post("/api/public/webhooks/sepay")
                        .header("Authorization", "Apikey savora-test-sepay-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(outBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value("IGNORED_OUTGOING"));

        String wrongAcctBody = """
                {
                  "id": 910007,
                  "gateway": "MBBank",
                  "accountNumber": "9999999999",
                  "content": "NAP-SAV-112233",
                  "transferType": "in",
                  "transferAmount": 100000
                }
                """;
        mockMvc.perform(post("/api/public/webhooks/sepay")
                        .header("Authorization", "Apikey savora-test-sepay-secret")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(wrongAcctBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.status").value("IGNORED_WRONG_ACCOUNT"));
    }
}
