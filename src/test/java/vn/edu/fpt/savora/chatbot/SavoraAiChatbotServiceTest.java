package vn.edu.fpt.savora.chatbot;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vn.edu.fpt.savora.entity.AiChatConfig;
import vn.edu.fpt.savora.entity.AiChatUsageLog;
import vn.edu.fpt.savora.entity.Dish;
import vn.edu.fpt.savora.entity.Reservation;
import vn.edu.fpt.savora.entity.Role;
import vn.edu.fpt.savora.entity.User;
import vn.edu.fpt.savora.entity.Voucher;
import vn.edu.fpt.savora.enums.DishStatus;
import vn.edu.fpt.savora.enums.ReservationStatus;
import vn.edu.fpt.savora.enums.UserStatus;
import vn.edu.fpt.savora.enums.VoucherStatus;
import vn.edu.fpt.savora.repository.*;
import vn.edu.fpt.savora.service.GeminiApiClient;
import vn.edu.fpt.savora.service.SavoraAiChatbotService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SavoraAiChatbotServiceTest {

    @Mock
    private DishRepository dishRepository;
    @Mock
    private DiningTableRepository diningTableRepository;
    @Mock
    private VoucherRepository voucherRepository;
    @Mock
    private AiChatConfigRepository aiChatConfigRepository;
    @Mock
    private AiChatUsageLogRepository aiChatUsageLogRepository;
    @Mock
    private GeminiApiClient geminiApiClient;
    @Mock
    private UserRepository userRepository;
    @Mock
    private ReservationRepository reservationRepository;

    @InjectMocks
    private SavoraAiChatbotService chatbotService;

    @Test
    void processCustomerMessage_withGeminiToken_usesGeminiAndRecordsTokenUsage() {
        Dish steak = Dish.builder()
                .dishId(1)
                .dishName("Australian Wagyu Tenderloin")
                .price(BigDecimal.valueOf(420000))
                .discountPrice(BigDecimal.valueOf(389000))
                .isSignature(true)
                .status(DishStatus.AVAILABLE)
                .build();
        Voucher voucher = Voucher.builder()
                .voucherId(1)
                .voucherCode("SAVORA10")
                .discountPercent(10)
                .description("10% OFF")
                .status(VoucherStatus.ACTIVE)
                .build();

        AiChatConfig config = AiChatConfig.builder()
                .configId(1)
                .provider("GEMINI")
                .apiToken("AIzaSyTestSecretToken1234")
                .modelName("gemini-2.5-flash")
                .aiEnabled(true)
                .temperature(0.7)
                .maxOutputTokens(1024)
                .build();

        when(dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE)).thenReturn(List.of(steak));
        when(diningTableRepository.findAllByOrderByTableCodeAsc()).thenReturn(List.of());
        when(voucherRepository.findByStatusOrderByDiscountPercentDesc(VoucherStatus.ACTIVE)).thenReturn(List.of(voucher));
        when(aiChatConfigRepository.findFirstByOrderByConfigIdAsc()).thenReturn(Optional.of(config));

        when(geminiApiClient.generateContent(
                eq("AIzaSyTestSecretToken1234"),
                eq("gemini-2.5-flash"),
                argThat(prompt -> prompt.contains("Australian Wagyu Tenderloin") && prompt.contains("SAVORA10")),
                argThat(turns -> turns.size() == 2 && "user".equals(turns.get(1).role())),
                eq(0.7),
                eq(1024)
        )).thenReturn(new GeminiApiClient.GeminiResult(
                true,
                "Our signature Australian Wagyu Tenderloin is 389,000 VND!",
                250, 24, 274, 310L, null, 200
        ));

        Map<String, Object> reply = chatbotService.processCustomerMessage(
                "What is the price of Wagyu steak?",
                List.of(Map.of("role", "user", "text", "Hello"))
        );

        assertEquals(false, reply.get("blocked"));
        assertEquals("GEMINI", reply.get("mode"));
        assertEquals("gemini-2.5-flash", reply.get("model"));
        assertTrue(String.valueOf(reply.get("answer")).contains("389,000 VND"));

        @SuppressWarnings("unchecked")
        Map<String, Object> usage = (Map<String, Object>) reply.get("usage");
        assertEquals(274, usage.get("totalTokens"));

        @SuppressWarnings("unchecked")
        List<Map<String, String>> links = (List<Map<String, String>>) reply.get("links");
        assertFalse(links.isEmpty());

        ArgumentCaptor<AiChatUsageLog> logCaptor = ArgumentCaptor.forClass(AiChatUsageLog.class);
        verify(aiChatUsageLogRepository).save(logCaptor.capture());
        assertEquals("SUCCESS", logCaptor.getValue().getStatus());
        assertEquals(274, logCaptor.getValue().getTotalTokens());
    }

    @Test
    void processCustomerMessage_offTopicWithoutToken_isBlockedByGuardrail() {
        when(dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE)).thenReturn(List.of());
        when(diningTableRepository.findAllByOrderByTableCodeAsc()).thenReturn(List.of());
        when(voucherRepository.findByStatusOrderByDiscountPercentDesc(VoucherStatus.ACTIVE)).thenReturn(List.of());

        Map<String, Object> reply = chatbotService.processCustomerMessage("Viết giúp anh thuật toán quick sort bằng Java");

        assertEquals(true, reply.get("blocked"));
        assertEquals("GUARDRAIL", reply.get("mode"));
        assertTrue(String.valueOf(reply.get("answer")).contains("Savora"));
        @SuppressWarnings("unchecked")
        List<Map<String, String>> links = (List<Map<String, String>>) reply.get("links");
        assertEquals(4, links.size());
        verifyNoInteractions(geminiApiClient, aiChatConfigRepository);
    }

    @Test
    void saveAdminAiSettings_masksTokenAndPreservesExistingWhenBlankOrMasked() {
        AiChatConfig existing = AiChatConfig.builder()
                .configId(1)
                .provider("GEMINI")
                .apiToken("AIzaSyOriginalToken9999")
                .modelName("gemini-2.5-flash")
                .aiEnabled(true)
                .temperature(0.7)
                .maxOutputTokens(1024)
                .build();

        when(aiChatConfigRepository.findFirstByOrderByConfigIdAsc()).thenReturn(Optional.of(existing));
        when(aiChatConfigRepository.save(any(AiChatConfig.class))).thenAnswer(inv -> inv.getArgument(0));
        when(aiChatUsageLogRepository.findTop50ByOrderByCreatedAtDescLogIdDesc()).thenReturn(List.of());

        Map<String, Object> updated = chatbotService.saveAdminAiSettings(
                Map.of("apiToken", "AIza••••••9999", "modelName", "gemini-2.5-pro", "aiEnabled", true),
                "Admin Savora"
        );

        assertEquals("AIzaSyOriginalToken9999", existing.getApiToken());
        assertEquals("gemini-2.5-pro", updated.get("modelName"));
        assertEquals("AIza••••••9999", updated.get("maskedToken"));
        assertEquals("ADMIN_DB", updated.get("tokenSource"));
        assertFalse(updated.values().toString().contains("AIzaSyOriginalToken9999"));
    }

    @Test
    void testGeminiConnection_returnsConnectedAndLogsUsage() {
        when(aiChatConfigRepository.findFirstByOrderByConfigIdAsc()).thenReturn(Optional.empty());
        when(geminiApiClient.generateContent(
                eq("AIzaSyNewTestKey5555"),
                eq("gemini-2.5-flash"),
                anyString(),
                anyList(),
                eq(0.2),
                eq(128)
        )).thenReturn(new GeminiApiClient.GeminiResult(
                true, "Savora Gemini AI is ready!", 18, 7, 25, 195L, null, 200
        ));

        Map<String, Object> res = chatbotService.testGeminiConnection("AIzaSyNewTestKey5555", "gemini-2.5-flash");

        assertEquals(true, res.get("connected"));
        assertEquals(25, res.get("totalTokens"));
        assertEquals("Savora Gemini AI is ready!", res.get("reply"));
        verify(aiChatUsageLogRepository).save(any(AiChatUsageLog.class));
    }

    @Test
    void processCustomerMessage_offTopicEnglishQuery_isBlockedBeforeCallingGemini() {
        when(dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE)).thenReturn(List.of());
        when(diningTableRepository.findAllByOrderByTableCodeAsc()).thenReturn(List.of());
        when(voucherRepository.findByStatusOrderByDiscountPercentDesc(VoucherStatus.ACTIVE)).thenReturn(List.of());

        Map<String, Object> reply = chatbotService.processCustomerMessage("Explain QuickSort algorithm");

        assertEquals("GUARDRAIL", reply.get("mode"));
        assertEquals(true, reply.get("blocked"));
        @SuppressWarnings("unchecked")
        List<Map<String, String>> links = (List<Map<String, String>>) reply.get("links");
        assertEquals(4, links.size());
        verifyNoInteractions(geminiApiClient, aiChatConfigRepository);
    }

    @Test
    void processCustomerMessage_geminiOutOfScopeMarker_stripsMarkerAndMarksBlocked() {
        AiChatConfig config = AiChatConfig.builder()
                .configId(1)
                .provider("GEMINI")
                .apiToken("AIzaSyTestSecretToken1234")
                .modelName("gemini-3.8-flash")
                .aiEnabled(true)
                .temperature(0.7)
                .maxOutputTokens(1024)
                .build();

        when(dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE)).thenReturn(List.of());
        when(diningTableRepository.findAllByOrderByTableCodeAsc()).thenReturn(List.of());
        when(voucherRepository.findByStatusOrderByDiscountPercentDesc(VoucherStatus.ACTIVE)).thenReturn(List.of());
        when(aiChatConfigRepository.findFirstByOrderByConfigIdAsc()).thenReturn(Optional.of(config));
        when(geminiApiClient.generateContent(
                eq("AIzaSyTestSecretToken1234"),
                eq("gemini-3.8-flash"),
                anyString(),
                anyList(),
                eq(0.7),
                eq(1024)
        )).thenReturn(new GeminiApiClient.GeminiResult(
                true,
                "[SAVORA_OUT_OF_SCOPE] Tôi chỉ hỗ trợ câu hỏi về nhà hàng Savora.",
                180, 15, 195, 220L, null, 200
        ));

        Map<String, Object> reply = chatbotService.processCustomerMessage("Chủ tịch nước hiện tại là ai?");

        assertEquals("GEMINI", reply.get("mode"));
        assertEquals(true, reply.get("blocked"));
        assertEquals("Tôi chỉ hỗ trợ câu hỏi về nhà hàng Savora.", reply.get("answer"));
        @SuppressWarnings("unchecked")
        List<Map<String, String>> links = (List<Map<String, String>>) reply.get("links");
        assertEquals(4, links.size());
    }

    @Test
    void saveAdminAiSettings_stripsAccidentalKeyPrefixWhenPasted() {
        java.util.concurrent.atomic.AtomicReference<AiChatConfig> store = new java.util.concurrent.atomic.AtomicReference<>();
        when(aiChatConfigRepository.findFirstByOrderByConfigIdAsc()).thenAnswer(inv -> Optional.ofNullable(store.get()));
        when(aiChatConfigRepository.save(any(AiChatConfig.class))).thenAnswer(inv -> {
            AiChatConfig cfg = inv.getArgument(0);
            store.set(cfg);
            return cfg;
        });
        when(aiChatUsageLogRepository.findTop50ByOrderByCreatedAtDescLogIdDesc()).thenReturn(List.of());

        Map<String, Object> saved = chatbotService.saveAdminAiSettings(
                Map.of("apiToken", "gemini.api-key=AQ.Ab8RN6SampleToken9999", "modelName", "gemini-3.8-flash"),
                "Admin Savora"
        );

        assertEquals("AQ.Ab8RN6SampleToken9999", store.get().getApiToken());
        assertEquals("AQ.A••••••9999", saved.get("maskedToken"));
        assertEquals("ADMIN_DB", saved.get("tokenSource"));
    }

    @Test
    void processCustomerMessage_whenPrimaryModelReturns503_retriesAndFallsBackToGemini35FlashLite() {
        AiChatConfig config = AiChatConfig.builder()
                .configId(1)
                .provider("GEMINI")
                .apiToken("AQ.Ab8RN6SampleToken9999")
                .modelName("gemini-3.8-flash")
                .aiEnabled(true)
                .temperature(0.7)
                .maxOutputTokens(2048)
                .build();

        when(dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE)).thenReturn(List.of());
        when(diningTableRepository.findAllByOrderByTableCodeAsc()).thenReturn(List.of());
        when(voucherRepository.findByStatusOrderByDiscountPercentDesc(VoucherStatus.ACTIVE)).thenReturn(List.of());
        when(aiChatConfigRepository.findFirstByOrderByConfigIdAsc()).thenReturn(Optional.of(config));

        when(geminiApiClient.generateContent(
                eq("AQ.Ab8RN6SampleToken9999"),
                eq("gemini-3.8-flash"),
                anyString(), anyList(), eq(0.7), eq(2048)
        )).thenReturn(new GeminiApiClient.GeminiResult(
                false, null, 0, 0, 0, 120L, "This model is currently experiencing high demand.", 503
        ));

        when(geminiApiClient.generateContent(
                eq("AQ.Ab8RN6SampleToken9999"),
                eq("gemini-3.5-flash-lite"),
                anyString(), anyList(), eq(0.7), eq(2048)
        )).thenReturn(new GeminiApiClient.GeminiResult(
                true, "Xin chào Long! Tôi là trợ lý AI của Savora.", 150, 18, 168, 250L, null, 200
        ));

        Map<String, Object> reply = chatbotService.processCustomerMessage("tôi là long bạn là ai");

        assertEquals("GEMINI", reply.get("mode"));
        assertEquals("gemini-3.5-flash-lite", reply.get("model"));
        assertTrue(String.valueOf(reply.get("answer")).contains("Savora"));
    }

    @Test
    void processCustomerMessage_walletTopUpVietnameseQuery_returnsWalletGuideWithoutBlocking() {
        when(dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE)).thenReturn(List.of());
        when(diningTableRepository.findAllByOrderByTableCodeAsc()).thenReturn(List.of());
        when(voucherRepository.findByStatusOrderByDiscountPercentDesc(VoucherStatus.ACTIVE)).thenReturn(List.of());

        Map<String, Object> reply = chatbotService.processCustomerMessage("nạp vào ví người dùng kiểu gì");

        assertEquals(false, reply.get("blocked"));
        assertEquals("FALLBACK", reply.get("mode"));
        String answer = String.valueOf(reply.get("answer"));
        assertTrue(answer.contains("/customer/wallet"));
        assertTrue(answer.contains("50,000"));
        assertTrue(answer.contains("68686888686888"));
        assertTrue(answer.contains("NGUYEN THANH LONG"));
        assertTrue(answer.contains("15 phút"));
        @SuppressWarnings("unchecked")
        List<Map<String, String>> links = (List<Map<String, String>>) reply.get("links");
        assertTrue(links.stream().anyMatch(l -> "/customer/wallet".equals(l.get("url"))));
        verifyNoInteractions(geminiApiClient);
    }

    @Test
    void processCustomerMessage_preOrderAndDepositRefundQuery_explainsVisualPickerAnd2hRefund() {
        when(dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE)).thenReturn(List.of());
        when(diningTableRepository.findAllByOrderByTableCodeAsc()).thenReturn(List.of());
        when(voucherRepository.findByStatusOrderByDiscountPercentDesc(VoucherStatus.ACTIVE)).thenReturn(List.of());

        Map<String, Object> reply = chatbotService.processCustomerMessage(
                "đặt món trước với đặt cọc VIP tính thế nào, hủy bàn có hoàn cọc về ví không?"
        );

        assertEquals(false, reply.get("blocked"));
        String answer = String.valueOf(reply.get("answer"));
        assertTrue(answer.contains("Browse & Select Dishes from Menu"));
        assertTrue(answer.contains("50%"));
        assertTrue(answer.contains("200,000 VND"));
        assertTrue(answer.contains("2 giờ"));
        assertTrue(answer.contains("Ví Savora"));
        @SuppressWarnings("unchecked")
        List<Map<String, String>> links = (List<Map<String, String>>) reply.get("links");
        assertTrue(links.stream().anyMatch(l -> "/customer/wallet".equals(l.get("url"))));
    }

    @Test
    void processCustomerMessage_qrDishRatingWithNumericRange_isNotBlockedAsMathExpression() {
        when(dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE)).thenReturn(List.of());
        when(diningTableRepository.findAllByOrderByTableCodeAsc()).thenReturn(List.of());
        when(voucherRepository.findByStatusOrderByDiscountPercentDesc(VoucherStatus.ACTIVE)).thenReturn(List.of());

        Map<String, Object> reply = chatbotService.processCustomerMessage("làm sao đánh giá 1-5 sao món ăn trên QR?");

        assertEquals(false, reply.get("blocked"));
        String answer = String.valueOf(reply.get("answer"));
        assertTrue(answer.contains("SERVED"));
        assertTrue(answer.contains("1–5★"));
        assertTrue(answer.contains("/home#menu"));
    }

    @Test
    void processCustomerMessage_cardPaymentInquiry_statesOnlyVietQrAndCashSupported() {
        when(dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE)).thenReturn(List.of());
        when(diningTableRepository.findAllByOrderByTableCodeAsc()).thenReturn(List.of());
        when(voucherRepository.findByStatusOrderByDiscountPercentDesc(VoucherStatus.ACTIVE)).thenReturn(List.of());

        Map<String, Object> reply = chatbotService.processCustomerMessage("Nhà hàng có thanh toán thẻ Visa hay VNPay không?");

        assertEquals(false, reply.get("blocked"));
        String answer = String.valueOf(reply.get("answer"));
        assertTrue(answer.contains("VietQR"));
        assertTrue(answer.contains("Tiền mặt"));
        assertTrue(answer.contains("không hỗ trợ"));
    }

    @Test
    void processCustomerMessage_forgotPasswordOtp_explainsEmailOtpRecovery() {
        when(dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE)).thenReturn(List.of());
        when(diningTableRepository.findAllByOrderByTableCodeAsc()).thenReturn(List.of());
        when(voucherRepository.findByStatusOrderByDiscountPercentDesc(VoucherStatus.ACTIVE)).thenReturn(List.of());

        Map<String, Object> reply = chatbotService.processCustomerMessage("quên mật khẩu lấy lại bằng OTP thế nào?");

        assertEquals(false, reply.get("blocked"));
        String answer = String.valueOf(reply.get("answer"));
        assertTrue(answer.contains("/forgot-password"));
        assertTrue(answer.contains("90 giây"));
        @SuppressWarnings("unchecked")
        List<Map<String, String>> links = (List<Map<String, String>>) reply.get("links");
        assertTrue(links.stream().anyMatch(l -> "/forgot-password".equals(l.get("url"))));
    }

    @Test
    void processCustomerMessage_withGeminiToken_systemPromptIncludesNewSavoraFeaturesAndWalletLink() {
        AiChatConfig config = AiChatConfig.builder()
                .configId(1)
                .provider("GEMINI")
                .apiToken("AIzaSyTestSecretToken1234")
                .modelName("gemini-2.5-flash")
                .aiEnabled(true)
                .temperature(0.7)
                .maxOutputTokens(1024)
                .build();

        when(dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE)).thenReturn(List.of());
        when(diningTableRepository.findAllByOrderByTableCodeAsc()).thenReturn(List.of());
        when(voucherRepository.findByStatusOrderByDiscountPercentDesc(VoucherStatus.ACTIVE)).thenReturn(List.of());
        when(aiChatConfigRepository.findFirstByOrderByConfigIdAsc()).thenReturn(Optional.of(config));

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        when(geminiApiClient.generateContent(
                eq("AIzaSyTestSecretToken1234"),
                eq("gemini-2.5-flash"),
                promptCaptor.capture(),
                anyList(),
                eq(0.7),
                eq(1024)
        )).thenReturn(new GeminiApiClient.GeminiResult(
                true,
                "Bạn có thể nạp tiền vào Ví Savora tại /customer/wallet bằng VietQR MBBank.",
                210, 22, 232, 180L, null, 200
        ));

        Map<String, Object> reply = chatbotService.processCustomerMessage("nạp vào ví người dùng kiểu gì");

        assertEquals(false, reply.get("blocked"));
        assertEquals("GEMINI", reply.get("mode"));
        String prompt = promptCaptor.getValue();
        assertTrue(prompt.contains("/customer/wallet"));
        assertTrue(prompt.contains("Browse & Select Dishes from Menu"));
        assertTrue(prompt.contains("200,000 VND"));
        assertTrue(prompt.contains("1-5 star rating"));
        assertTrue(prompt.contains("ONLY VietQR Bank Transfer"));
        assertTrue(prompt.contains("/forgot-password"));
        @SuppressWarnings("unchecked")
        List<Map<String, String>> links = (List<Map<String, String>>) reply.get("links");
        assertTrue(links.stream().anyMatch(l -> "/customer/wallet".equals(l.get("url"))));
    }

    @Test
    void processCustomerMessage_luxuryWagyuDishes_matchesKobeAndWagyuPhoIndividually() {
        Dish tenderloin = Dish.builder()
                .dishId(1)
                .dishName("Lava-Stone Grilled Australian Tenderloin (250g)")
                .price(BigDecimal.valueOf(420000))
                .discountPrice(BigDecimal.valueOf(389000))
                .isSignature(true)
                .status(DishStatus.AVAILABLE)
                .build();
        Dish kobe = Dish.builder()
                .dishId(9)
                .dishName("Japanese Kobe A5 Wagyu Striploin (250g)")
                .price(BigDecimal.valueOf(3850000))
                .discountPrice(BigDecimal.valueOf(3490000))
                .isSignature(true)
                .status(DishStatus.AVAILABLE)
                .build();
        Dish wagyuPho = Dish.builder()
                .dishId(10)
                .dishName("Savora Royal Wagyu Beef Pho (Phở Bò Wagyu)")
                .price(BigDecimal.valueOf(680000))
                .discountPrice(BigDecimal.valueOf(590000))
                .isSignature(true)
                .status(DishStatus.AVAILABLE)
                .build();

        when(dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE))
                .thenReturn(List.of(tenderloin, kobe, wagyuPho));
        when(diningTableRepository.findAllByOrderByTableCodeAsc()).thenReturn(List.of());
        when(voucherRepository.findByStatusOrderByDiscountPercentDesc(VoucherStatus.ACTIVE)).thenReturn(List.of());

        Map<String, Object> kobeReply = chatbotService.processCustomerMessage("Bò Wagyu Kobe A5 giá bao nhiêu?");
        assertEquals(false, kobeReply.get("blocked"));
        assertTrue(String.valueOf(kobeReply.get("answer")).contains("Japanese Kobe A5 Wagyu Striploin"));

        Map<String, Object> phoReply = chatbotService.processCustomerMessage("Phở bò wagyu giá sao?");
        assertEquals(false, phoReply.get("blocked"));
        assertTrue(String.valueOf(phoReply.get("answer")).contains("Wagyu Beef Pho"));
    }

    @Test
    void processCustomerMessage_knowsEventDiscountsSoldOutQrAndAdminUpdates() {
        Dish uniPasta = Dish.builder()
                .dishId(22)
                .dishName("Wild Hokkaido Uni & Black Truffle Capellini (Seasonal)")
                .price(BigDecimal.valueOf(1450000))
                .status(DishStatus.OUT_OF_STOCK)
                .build();

        when(dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE)).thenReturn(List.of());
        when(dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.OUT_OF_STOCK)).thenReturn(List.of(uniPasta));
        when(diningTableRepository.findAllByOrderByTableCodeAsc()).thenReturn(List.of());
        when(voucherRepository.findByStatusOrderByDiscountPercentDesc(VoucherStatus.ACTIVE)).thenReturn(List.of());

        Map<String, Object> eventReply = chatbotService.processCustomerMessage("Quán có giảm giá sinh nhật hay sự kiện không?");
        assertEquals(false, eventReply.get("blocked"));
        String eventText = String.valueOf(eventReply.get("answer"));
        assertTrue(eventText.contains("Birthday"));
        assertTrue(eventText.contains("15%"));

        Map<String, Object> soldOutReply = chatbotService.processCustomerMessage("Hokkaido Uni Capellini còn món không?");
        assertEquals(false, soldOutReply.get("blocked"));
        String soldOutText = String.valueOf(soldOutReply.get("answer"));
        assertTrue(soldOutText.contains("SOLD OUT"));
        assertTrue(soldOutText.contains("Wild Hokkaido Uni"));

        AiChatConfig config = AiChatConfig.builder()
                .configId(1)
                .provider("GEMINI")
                .apiToken("AIzaSyTestSecretToken1234")
                .modelName("gemini-3.8-flash")
                .aiEnabled(true)
                .build();
        when(aiChatConfigRepository.findFirstByOrderByConfigIdAsc()).thenReturn(Optional.of(config));

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        when(geminiApiClient.generateContent(
                eq("AIzaSyTestSecretToken1234"),
                eq("gemini-3.8-flash"),
                promptCaptor.capture(),
                anyList(),
                anyDouble(),
                anyInt()
        )).thenReturn(new GeminiApiClient.GeminiResult(
                true, "Birthday celebrations receive -15% off and sold-out items appear grayed out on Table QR.", 120, 20, 140, 150L, null, 200
        ));

        chatbotService.processCustomerMessage("What are Savora's latest QR and event discount updates?");
        String prompt = promptCaptor.getValue();
        assertTrue(prompt.contains("Birthday (-15%)"));
        assertTrue(prompt.contains("[SOLD OUT / OUT_OF_STOCK] Wild Hokkaido Uni & Black Truffle Capellini (Seasonal)"));
        assertTrue(prompt.contains("Show Table QR Code"));
        assertTrue(prompt.contains("/admin/dashboard"));
    }

    @Test
    void processCustomerMessage_recognizesSignedInValuedCustomerAndWelcomesAnonymousVisitor() {
        when(dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE)).thenReturn(List.of());
        when(dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.OUT_OF_STOCK)).thenReturn(List.of());
        when(diningTableRepository.findAllByOrderByTableCodeAsc()).thenReturn(List.of());
        when(voucherRepository.findByStatusOrderByDiscountPercentDesc(VoucherStatus.ACTIVE)).thenReturn(List.of());
        when(aiChatConfigRepository.findFirstByOrderByConfigIdAsc()).thenReturn(Optional.empty());

        User longUser = User.builder()
                .userId(77)
                .firstName("Long")
                .lastName("Nguyen")
                .email("longnt@savora.vn")
                .walletBalance(BigDecimal.valueOf(500000))
                .status(UserStatus.ACTIVE)
                .roles(Set.of(Role.builder().roleId(2).roleName("CUSTOMER").build()))
                .build();
        Reservation futureBooking = Reservation.builder()
                .reservationCode("SAV-VIP01")
                .reservationDate(LocalDate.now().plusDays(1))
                .reservationTime(LocalTime.of(19, 0))
                .status(ReservationStatus.CONFIRMED)
                .build();

        when(userRepository.findById(77)).thenReturn(Optional.of(longUser));
        when(reservationRepository.findByCustomer_UserIdOrderByCreatedAtDesc(77)).thenReturn(List.of(futureBooking));

        // 1. Local fallback recognizes "you know me" with name, wallet, and booking — never blocked
        Map<String, Object> signedInReply = chatbotService.processCustomerMessage("you know me", List.of(), 77);
        assertEquals(false, signedInReply.get("blocked"));
        String signedInText = String.valueOf(signedInReply.get("answer"));
        assertTrue(signedInText.contains("Long Nguyen"));
        assertTrue(signedInText.contains("500,000 VND"));
        assertTrue(signedInText.contains("SAV-VIP01"));

        // 2. Anonymous visitor asking "you know me" is also warmly welcomed (not Out-of-Scope)
        Map<String, Object> anonReply = chatbotService.processCustomerMessage("you know me", List.of(), null);
        assertEquals(false, anonReply.get("blocked"));
        assertTrue(String.valueOf(anonReply.get("answer")).contains("valued guest"));

        // 3. Even if Gemini mistakenly marks [SAVORA_OUT_OF_SCOPE] on "you know me", concierge rescues warmly
        AiChatConfig config = AiChatConfig.builder()
                .configId(1)
                .provider("GEMINI")
                .apiToken("AIzaSyTestSecretToken1234")
                .modelName("gemini-3.8-flash")
                .aiEnabled(true)
                .build();
        when(aiChatConfigRepository.findFirstByOrderByConfigIdAsc()).thenReturn(Optional.of(config));

        ArgumentCaptor<String> promptCaptor = ArgumentCaptor.forClass(String.class);
        when(geminiApiClient.generateContent(
                eq("AIzaSyTestSecretToken1234"),
                eq("gemini-3.8-flash"),
                promptCaptor.capture(),
                anyList(),
                anyDouble(),
                anyInt()
        )).thenReturn(new GeminiApiClient.GeminiResult(
                true, "[SAVORA_OUT_OF_SCOPE] I only support Savora website topics.", 80, 12, 92, 100L, null, 200
        ));

        Map<String, Object> rescued = chatbotService.processCustomerMessage("you know me", List.of(), 77);
        assertEquals(false, rescued.get("blocked"));
        assertTrue(String.valueOf(rescued.get("answer")).contains("Long Nguyen"));
        assertTrue(promptCaptor.getValue().contains("Full Name: Long Nguyen"));
        assertTrue(promptCaptor.getValue().contains("500,000 VND"));
    }
}
