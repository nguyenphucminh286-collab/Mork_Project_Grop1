package vn.edu.fpt.savora.service;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.edu.fpt.savora.entity.AiChatConfig;
import vn.edu.fpt.savora.entity.AiChatUsageLog;
import vn.edu.fpt.savora.entity.DiningTable;
import vn.edu.fpt.savora.entity.Dish;
import vn.edu.fpt.savora.entity.Reservation;
import vn.edu.fpt.savora.entity.Role;
import vn.edu.fpt.savora.entity.User;
import vn.edu.fpt.savora.entity.Voucher;
import vn.edu.fpt.savora.enums.DishStatus;
import vn.edu.fpt.savora.enums.ReservationStatus;
import vn.edu.fpt.savora.enums.TableStatus;
import vn.edu.fpt.savora.enums.UserStatus;
import vn.edu.fpt.savora.enums.VoucherStatus;
import vn.edu.fpt.savora.repository.AiChatConfigRepository;
import vn.edu.fpt.savora.repository.AiChatUsageLogRepository;
import vn.edu.fpt.savora.repository.DiningTableRepository;
import vn.edu.fpt.savora.repository.DishRepository;
import vn.edu.fpt.savora.repository.ReservationRepository;
import vn.edu.fpt.savora.repository.UserRepository;
import vn.edu.fpt.savora.repository.VoucherRepository;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Domain-Locked Savora Website AI Concierge powered by Google Gemini API.
 * Answers strictly questions related to the Savora Fine Dining & Lounge website
 * (menu, tables, reservations, vouchers, QR ordering, hours, contact/feedback, accounts)
 * and blocks unrelated topics before/after Gemini calls.
 */
@Service
@RequiredArgsConstructor
public class SavoraAiChatbotService {

    private static final String DEFAULT_MODEL = "gemini-3.8-flash";
    private static final int MAX_HISTORY_TURNS = 10;
    private static final String OUT_OF_SCOPE_MARKER = "[SAVORA_OUT_OF_SCOPE]";
    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Pattern MATH_EXPR_PATTERN = Pattern.compile(".*\\b\\d+\\s*[+\\-*/^]\\s*\\d+\\b.*");
    private static final List<String> OFF_TOPIC_KEYWORDS = List.of(
            "python", "javascript", "java code", "c++", "html code", "write code", "viết code", "lập trình",
            "programming", "leetcode", "algorithm", "thuật toán", "quicksort", "react", "angular", "docker", "kubernetes",
            "bitcoin", "crypto", "ethereum", "stock market", "chứng khoán",
            "weather", "thời tiết", "nhiệt độ", "forecast", "president", "tổng thống", "politics", "chính trị", "election",
            "football", "bóng đá", "soccer", "world cup", "champions league", "messi", "ronaldo", "nba", "basketball",
            "capital of", "thủ đô", "who invented", "world war", "solar system", "physics", "vật lý", "quantum",
            "chemistry", "hóa học", "solve equation", "giải phương trình", "integral", "tích phân",
            "homework", "bài tập", "essay", "bài văn", "poem", "làm thơ", "write a story", "kể chuyện", "joke"
    );

    private final DishRepository dishRepository;
    private final DiningTableRepository diningTableRepository;
    private final VoucherRepository voucherRepository;
    private final AiChatConfigRepository aiChatConfigRepository;
    private final AiChatUsageLogRepository aiChatUsageLogRepository;
    private final GeminiApiClient geminiApiClient;
    private final UserRepository userRepository;
    private final ReservationRepository reservationRepository;

    private record GuestContext(
            boolean authenticated,
            Integer userId,
            String fullName,
            String email,
            String roleName,
            BigDecimal walletBalance,
            int totalReservations,
            int completedVisits,
            List<String> upcomingSummaries
    ) {
        static GuestContext anonymous() {
            return new GuestContext(false, null, null, null, null, BigDecimal.ZERO, 0, 0, List.of());
        }
    }

    @Value("${ai.gemini.api-key:}")
    private String envApiKey = "";

    @Value("${ai.gemini.model:" + DEFAULT_MODEL + "}")
    private String defaultModel = DEFAULT_MODEL;

    @Value("${ai.gemini.enabled:true}")
    private boolean defaultEnabled = true;

    @Value("${savora.payment.vietqr.bank-name:MB Bank}")
    private String vietQrBankName = "MB Bank";

    @Value("${savora.payment.vietqr.account-no:68686888686888}")
    private String vietQrAccountNo = "68686888686888";

    @Value("${savora.payment.vietqr.account-name:NGUYEN THANH LONG}")
    private String vietQrAccountName = "NGUYEN THANH LONG";

    public record ResolvedSettings(
            boolean aiEnabled,
            String apiToken,
            String tokenSource,
            String modelName,
            double temperature,
            int maxOutputTokens,
            String customSystemPrompt,
            boolean hasDbToken,
            boolean hasEnvToken
    ) {
        public boolean hasToken() {
            return apiToken != null && !apiToken.isBlank();
        }
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getPublicAiStatus() {
        return getPublicAiStatus(null);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getPublicAiStatus(Integer userId) {
        ResolvedSettings settings = resolveSettings();
        boolean aiActive = settings.aiEnabled() && settings.hasToken();
        Map<String, Object> status = new LinkedHashMap<>();
        status.put("aiActive", aiActive);
        status.put("provider", "GEMINI");
        status.put("model", aiActive ? settings.modelName() : "LOCAL_ASSISTANT");

        GuestContext guest = resolveGuestContext(userId);
        status.put("authenticated", guest.authenticated());
        if (guest.authenticated()) {
            status.put("guestName", guest.fullName());
            status.put("guestRole", guest.roleName());
            status.put("completedVisits", guest.completedVisits());
            status.put("upcomingCount", guest.upcomingSummaries().size());
        }
        return status;
    }

    @Transactional
    public Map<String, Object> processCustomerMessage(String rawMessage) {
        return processCustomerMessage(rawMessage, List.of(), null);
    }

    @Transactional
    public Map<String, Object> processCustomerMessage(String rawMessage, List<Map<String, String>> history) {
        return processCustomerMessage(rawMessage, history, null);
    }

    @Transactional
    public Map<String, Object> processCustomerMessage(String rawMessage, List<Map<String, String>> history, Integer userId) {
        GuestContext guest = resolveGuestContext(userId);
        String msg = rawMessage != null ? rawMessage.trim() : "";
        if (msg.isEmpty()) {
            String greetingPrefix = guest.authenticated()
                    ? "Hello **" + guest.fullName() + "**! Welcome back to **Savora Fine Dining & Lounge**. As one of our valued guests, I am delighted to help you with "
                    : "Hello! I am the **Savora Website AI Assistant**. Please ask me anything about **Savora Restaurant** (";
            String greetingBody = guest.authenticated()
                    ? "signature menu dishes, live table availability, your reservations, Savora Wallet (" + fmtVnd(guest.walletBalance()) + "), pre-order deposits, Table QR ordering, or feedback."
                    : "signature menu dishes, live table availability, reservations & pre-order deposits, Savora Wallet VietQR top-up, vouchers, Table QR ordering & 1–5★ dish ratings, VietQR/Cash payments, or contact/feedback).";
            return buildReply(
                    false,
                    greetingPrefix + greetingBody,
                    buildGuestAwareWelcomeLinks(guest),
                    "LOCAL",
                    "Savora Local",
                    null
            );
        }

        List<Dish> rawAvailable = dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.AVAILABLE);
        List<Dish> dishes = rawAvailable != null ? rawAvailable : List.of();
        List<Dish> rawSoldOut = dishRepository.findByStatusOrderByIsSignatureDescDishIdAsc(DishStatus.OUT_OF_STOCK);
        List<Dish> soldOutDishes = rawSoldOut != null ? rawSoldOut : List.of();
        List<Dish> allDishes = new ArrayList<>(dishes.size() + soldOutDishes.size());
        allDishes.addAll(dishes);
        allDishes.addAll(soldOutDishes);

        List<DiningTable> tables = diningTableRepository.findAllByOrderByTableCodeAsc();
        List<Voucher> vouchers = voucherRepository.findByStatusOrderByDiscountPercentDesc(VoucherStatus.ACTIVE);

        if (isExplicitlyOffTopic(msg, allDishes)) {
            recordUsageLog("GUARDRAIL", "domain-filter", "BLOCKED", 0, 0, 0, 0L, msg, "Off-topic query blocked");
            return buildBlockedReply(msg, "GUARDRAIL", "Savora Domain Guardrail", null);
        }

        ResolvedSettings settings = resolveSettings();
        if (settings.aiEnabled() && settings.hasToken()) {
            String systemPrompt = buildGeminiSystemPrompt(dishes, soldOutDishes, tables, vouchers, settings.customSystemPrompt(), guest);
            List<GeminiApiClient.ChatTurn> turns = buildConversationTurns(history, msg);

            String usedModel = settings.modelName();
            GeminiApiClient.GeminiResult result = geminiApiClient.generateContent(
                    settings.apiToken(),
                    usedModel,
                    systemPrompt,
                    turns,
                    settings.temperature(),
                    settings.maxOutputTokens()
            );

            if (!result.success() && result.httpStatus() == 503) {
                try {
                    Thread.sleep(600L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                }
                result = geminiApiClient.generateContent(
                        settings.apiToken(),
                        usedModel,
                        systemPrompt,
                        turns,
                        settings.temperature(),
                        settings.maxOutputTokens()
                );
                if (!result.success() && (result.httpStatus() == 503 || result.httpStatus() == 429)
                        && !"gemini-3.5-flash-lite".equalsIgnoreCase(usedModel)) {
                    usedModel = "gemini-3.5-flash-lite";
                    result = geminiApiClient.generateContent(
                            settings.apiToken(),
                            usedModel,
                            systemPrompt,
                            turns,
                            settings.temperature(),
                            settings.maxOutputTokens()
                    );
                }
            }

            if (result.success()) {
                String rawText = result.text() != null ? result.text().trim() : "";
                boolean outOfScope = rawText.contains(OUT_OF_SCOPE_MARKER);
                String cleanText = rawText.replace(OUT_OF_SCOPE_MARKER, "").trim();

                recordUsageLog(
                        "GEMINI",
                        usedModel,
                        outOfScope ? "BLOCKED" : "SUCCESS",
                        result.promptTokens(),
                        result.outputTokens(),
                        result.totalTokens(),
                        result.latencyMs(),
                        msg,
                        outOfScope ? "Gemini refused off-topic query" : null
                );

                Map<String, Object> usage = Map.of(
                        "promptTokens", result.promptTokens(),
                        "outputTokens", result.outputTokens(),
                        "totalTokens", result.totalTokens(),
                        "latencyMs", result.latencyMs()
                );

                if (outOfScope) {
                    if (isGuestIdentityOrRecognitionQuery(msg.toLowerCase(Locale.ROOT))) {
                        Map<String, Object> rescued = buildGuestRecognitionReply(msg, guest, dishes.size(), tables.size(), "GEMINI", usedModel, usage);
                        if (rescued != null) {
                            return rescued;
                        }
                    }
                    if (cleanText.isEmpty()) {
                        return buildBlockedReply(msg, "GEMINI", usedModel, usage);
                    }
                    return buildReply(
                            true,
                            cleanText,
                            defaultSavoraLinks(),
                            "GEMINI",
                            usedModel,
                            usage
                    );
                }

                List<Map<String, String>> relevantLinks = detectRelevantLinks(msg, cleanText, allDishes, guest);
                return buildReply(false, cleanText, relevantLinks, "GEMINI", usedModel, usage);
            }

            recordUsageLog(
                    "GEMINI",
                    usedModel,
                    "ERROR",
                    result.promptTokens(),
                    result.outputTokens(),
                    result.totalTokens(),
                    result.latencyMs(),
                    msg,
                    result.errorMessage()
            );

            Map<String, Object> localMatch = tryLocalRestaurantReply(msg, dishes, soldOutDishes, tables, vouchers, guest);
            if (localMatch != null) {
                return localMatch;
            }

            return buildBlockedReply(msg, "FALLBACK", "Local Fallback", null);
        }

        // Token not configured or AI disabled -> try live DB local restaurant assistant first
        Map<String, Object> localMatch = tryLocalRestaurantReply(msg, dishes, soldOutDishes, tables, vouchers, guest);
        if (localMatch != null) {
            recordUsageLog("LOCAL", "local-restaurant-rules", "FALLBACK", 0, 0, 0, 0L, msg, "Gemini token not active");
            return localMatch;
        }

        recordUsageLog("LOCAL", "local-restaurant-rules", "BLOCKED", 0, 0, 0, 0L, msg, "Off-topic query (Local Assistant)");
        return buildBlockedReply(msg, "FALLBACK", "Local Assistant", null);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getAdminAiSettings() {
        AiChatConfig dbConfig = aiChatConfigRepository.findFirstByOrderByConfigIdAsc().orElse(null);
        ResolvedSettings resolved = resolveSettings(dbConfig);

        LocalDateTime startOfToday = LocalDate.now().atStartOfDay();
        long totalPrompt = aiChatUsageLogRepository.sumPromptTokens();
        long totalOutput = aiChatUsageLogRepository.sumOutputTokens();
        long totalTokens = aiChatUsageLogRepository.sumTotalTokens();
        long todayTokens = aiChatUsageLogRepository.sumTotalTokensSince(startOfToday);
        long successRequests = aiChatUsageLogRepository.countByStatus("SUCCESS");
        long fallbackRequests = aiChatUsageLogRepository.countByStatus("FALLBACK");
        long blockedRequests = aiChatUsageLogRepository.countByStatus("BLOCKED");
        long errorRequests = aiChatUsageLogRepository.countByStatus("ERROR");

        List<Map<String, Object>> recentLogs = aiChatUsageLogRepository.findTop50ByOrderByCreatedAtDescLogIdDesc()
                .stream()
                .map(l -> {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("logId", l.getLogId());
                    m.put("provider", l.getProvider());
                    m.put("modelName", l.getModelName());
                    m.put("status", l.getStatus());
                    m.put("promptTokens", l.getPromptTokens());
                    m.put("outputTokens", l.getOutputTokens());
                    m.put("totalTokens", l.getTotalTokens());
                    m.put("latencyMs", l.getLatencyMs());
                    m.put("userMessagePreview", l.getUserMessagePreview());
                    m.put("errorMessage", l.getErrorMessage());
                    m.put("createdAt", l.getCreatedAt() != null ? l.getCreatedAt().format(DT_FMT) : "");
                    return m;
                })
                .collect(Collectors.toList());

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalRequests", successRequests + fallbackRequests + blockedRequests + errorRequests);
        summary.put("successRequests", successRequests);
        summary.put("fallbackRequests", fallbackRequests);
        summary.put("blockedRequests", blockedRequests);
        summary.put("errorRequests", errorRequests);
        summary.put("totalPromptTokens", totalPrompt);
        summary.put("totalOutputTokens", totalOutput);
        summary.put("totalTokens", totalTokens);
        summary.put("todayTokens", todayTokens);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("provider", "GEMINI");
        result.put("aiEnabled", resolved.aiEnabled());
        result.put("modelName", resolved.modelName());
        result.put("temperature", resolved.temperature());
        result.put("maxOutputTokens", resolved.maxOutputTokens());
        result.put("customSystemPrompt", resolved.customSystemPrompt() != null ? resolved.customSystemPrompt() : "");
        result.put("hasToken", resolved.hasToken());
        result.put("hasDbToken", resolved.hasDbToken());
        result.put("hasEnvToken", resolved.hasEnvToken());
        result.put("tokenSource", resolved.tokenSource());
        result.put("maskedToken", maskToken(resolved.apiToken()));
        result.put("updatedBy", dbConfig != null ? dbConfig.getUpdatedBy() : null);
        result.put("updatedAt", dbConfig != null && dbConfig.getUpdatedAt() != null ? dbConfig.getUpdatedAt().format(DT_FMT) : null);
        result.put("usageSummary", summary);
        result.put("recentLogs", recentLogs);
        return result;
    }

    @Transactional
    public Map<String, Object> saveAdminAiSettings(Map<String, Object> payload, String updatedBy) {
        if (payload == null) {
            throw new IllegalArgumentException("AI settings payload is required.");
        }

        AiChatConfig config = aiChatConfigRepository.findFirstByOrderByConfigIdAsc()
                .orElseGet(() -> AiChatConfig.builder().provider("GEMINI").build());

        if (payload.containsKey("aiEnabled")) {
            config.setAiEnabled(Boolean.parseBoolean(String.valueOf(payload.get("aiEnabled"))));
        }

        if (payload.get("modelName") != null) {
            String model = String.valueOf(payload.get("modelName")).trim();
            if (!model.isEmpty()) {
                config.setModelName(model);
            }
        }

        if (payload.get("temperature") != null && !String.valueOf(payload.get("temperature")).isBlank()) {
            double temp = Double.parseDouble(String.valueOf(payload.get("temperature")));
            config.setTemperature(Math.max(0.0, Math.min(2.0, temp)));
        }

        if (payload.get("maxOutputTokens") != null && !String.valueOf(payload.get("maxOutputTokens")).isBlank()) {
            int maxTok = Integer.parseInt(String.valueOf(payload.get("maxOutputTokens")));
            config.setMaxOutputTokens(Math.max(64, Math.min(8192, maxTok)));
        }

        if (payload.containsKey("customSystemPrompt")) {
            Object promptObj = payload.get("customSystemPrompt");
            config.setCustomSystemPrompt(promptObj != null ? String.valueOf(promptObj).trim() : null);
        }

        boolean clearToken = Boolean.parseBoolean(String.valueOf(payload.getOrDefault("clearToken", false)));
        if (clearToken) {
            config.setApiToken(null);
        } else if (payload.get("apiToken") != null) {
            String incomingToken = normalizeApiToken(String.valueOf(payload.get("apiToken")));
            if (!incomingToken.isEmpty() && !incomingToken.contains("••••")) {
                config.setApiToken(incomingToken);
            }
        }

        config.setUpdatedBy(updatedBy != null && !updatedBy.isBlank() ? updatedBy : "Savora Admin");
        aiChatConfigRepository.save(config);
        return getAdminAiSettings();
    }

    @Transactional
    public Map<String, Object> testGeminiConnection(String overrideToken, String overrideModel) {
        ResolvedSettings settings = resolveSettings();
        String cleanedOverride = normalizeApiToken(overrideToken);
        String tokenToUse = (!cleanedOverride.isEmpty() && !cleanedOverride.contains("••••"))
                ? cleanedOverride
                : normalizeApiToken(settings.apiToken());
        String modelToUse = (overrideModel != null && !overrideModel.isBlank())
                ? overrideModel.trim()
                : settings.modelName();

        if (tokenToUse == null || tokenToUse.isBlank()) {
            throw new IllegalArgumentException("No Gemini API token found. Please paste a valid AQ... / AIza... token or set GEMINI_API_KEY.");
        }

        GeminiApiClient.GeminiResult res = geminiApiClient.generateContent(
                tokenToUse,
                modelToUse,
                "You are a connectivity test helper. Keep your reply under 20 words.",
                List.of(new GeminiApiClient.ChatTurn("user", "Say hello and confirm Savora Gemini AI is ready.")),
                0.2,
                128
        );

        recordUsageLog(
                "GEMINI",
                modelToUse,
                res.success() ? "SUCCESS" : "ERROR",
                res.promptTokens(),
                res.outputTokens(),
                res.totalTokens(),
                res.latencyMs(),
                "[Admin Token Test]",
                res.errorMessage()
        );

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("connected", res.success());
        out.put("model", modelToUse);
        out.put("reply", res.text());
        out.put("latencyMs", res.latencyMs());
        out.put("promptTokens", res.promptTokens());
        out.put("outputTokens", res.outputTokens());
        out.put("totalTokens", res.totalTokens());
        out.put("errorMessage", res.errorMessage());
        return out;
    }

    @Transactional
    public void clearUsageLogs() {
        aiChatUsageLogRepository.deleteAll();
    }

    private ResolvedSettings resolveSettings() {
        AiChatConfig dbConfig = aiChatConfigRepository.findFirstByOrderByConfigIdAsc().orElse(null);
        return resolveSettings(dbConfig);
    }

    private ResolvedSettings resolveSettings(AiChatConfig dbConfig) {
        String dbToken = dbConfig != null ? normalizeApiToken(dbConfig.getApiToken()) : "";
        String envToken = normalizeApiToken(envApiKey);

        boolean hasDbToken = !dbToken.isEmpty();
        boolean hasEnvToken = !envToken.isEmpty();

        String activeToken = hasDbToken ? dbToken : envToken;
        String tokenSource = hasDbToken ? "ADMIN_DB" : (hasEnvToken ? "ENV_CONFIG" : "NONE");

        boolean enabled = dbConfig != null && dbConfig.getAiEnabled() != null
                ? dbConfig.getAiEnabled()
                : defaultEnabled;

        String model = (dbConfig != null && dbConfig.getModelName() != null && !dbConfig.getModelName().isBlank())
                ? dbConfig.getModelName().trim()
                : ((defaultModel != null && !defaultModel.isBlank()) ? defaultModel.trim() : DEFAULT_MODEL);

        double temperature = (dbConfig != null && dbConfig.getTemperature() != null)
                ? dbConfig.getTemperature()
                : 0.7;

        int maxTokens = (dbConfig != null && dbConfig.getMaxOutputTokens() != null)
                ? dbConfig.getMaxOutputTokens()
                : 2048;

        String customPrompt = dbConfig != null ? dbConfig.getCustomSystemPrompt() : null;

        return new ResolvedSettings(
                enabled,
                activeToken,
                tokenSource,
                model,
                temperature,
                maxTokens,
                customPrompt,
                hasDbToken,
                hasEnvToken
        );
    }

    private String buildGeminiSystemPrompt(
            List<Dish> dishes,
            List<Dish> soldOutDishes,
            List<DiningTable> tables,
            List<Voucher> vouchers,
            String customSystemPrompt,
            GuestContext guest
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are the official expert AI Concierge for the Savora Fine Dining & Lounge website.\n");
        sb.append("STRICT DOMAIN POLICY (MANDATORY):\n");
        sb.append("1. ONLY answer questions directly related to the Savora Fine Dining & Lounge website and restaurant services: menu dishes (both available and currently sold-out/OUT_OF_STOCK items), ingredients, prep times, prices/discounts, live dining tables, floor zones, online table reservations, pre-order dish selection & booking deposits (200k VIP/6+ guests, 50% dish deposit, 2h refund policy), event/occasion discounts (Birthday -15%, Anniversary -10%, Business -10%, Dating -5%), Savora Wallet & VietQR 1.5s auto-verified top-up (/customer/wallet), promotional vouchers, Table QR ordering (/qr/table/{tableCode}?token=...), instant 1-5 star QR dish ratings on SERVED dishes, kitchen & Admin live table order tracking, payment methods (strictly VietQR Bank Transfer and Cash ONLY — NO Card/VNPay), early check-in rules, opening hours, address, concierge contact & feedback (/contact), password reset via Email OTP (/forgot-password), and member accounts/portals (Login, Google Sign-In, My Bookings, Wallet, Profile).\n");
        sb.append("2. Greetings, personal introductions, and guest-recognition / member questions (e.g., 'hello', 'xin chào', 'you know me', 'do you know me?', 'who am I?', 'tôi là Long bạn là ai', 'bạn biết anh không', 'tôi là ai', 'my bookings', 'my wallet balance') are ALWAYS IN-SCOPE Savora hospitality concierge questions — NEVER refuse them or emit ").append(OUT_OF_SCOPE_MARKER).append(". Welcome every guest warmly, cherish signed-in customers by name using CURRENT GUEST PROFILE below, and assist them graciously.\n");
        sb.append("3. STRICTLY REFUSE any question unrelated to Savora Restaurant or this website (such as programming, math, homework, weather, politics, sports, crypto, celebrities, general trivia, other restaurants, or writing stories/poems).\n");
        sb.append("4. Whenever you refuse an off-topic question, start your response with the exact marker ").append(OUT_OF_SCOPE_MARKER)
                .append(" followed by a polite explanation in the same language the user used, stating that you only support questions about the Savora Restaurant website.\n");
        sb.append("5. Always reply in the same language the user writes in (Vietnamese or English). Note that all website UI popups, toasts, confirmation animations, and VND currency labels are standardized in English.\n");
        sb.append("6. Base every Savora fact strictly on the LIVE DATABASE SNAPSHOT and SAVORA POLICIES below — never invent prices, vouchers, dishes, or table codes.\n\n");

        sb.append("=== CURRENT GUEST PROFILE ===\n");
        if (guest != null && guest.authenticated()) {
            String tierLabel = guest.completedVisits() >= 2
                    ? "Distinguished Returning Guest"
                    : "Valued Savora Member";
            sb.append("Status: SIGNED IN (" + tierLabel + ")\n");
            sb.append("Full Name: " + guest.fullName() + "\n");
            sb.append("Email: " + guest.email() + "\n");
            sb.append("Role: " + guest.roleName() + "\n");
            sb.append("Savora Wallet Balance: " + fmtVnd(guest.walletBalance()) + "\n");
            sb.append("Total Reservations: " + guest.totalReservations() + " (Completed/Seated dining visits: " + guest.completedVisits() + ")\n");
            if (!guest.upcomingSummaries().isEmpty()) {
                sb.append("Upcoming / Active Bookings:\n");
                for (String item : guest.upcomingSummaries()) {
                    sb.append("- ").append(item).append("\n");
                }
            } else {
                sb.append("Upcoming / Active Bookings: None scheduled yet\n");
            }
            sb.append("Concierge Instruction: Greet " + guest.fullName() + " warmly as a cherished customer of Savora Fine Dining & Lounge, recognize their identity when asked, and share only their own profile/wallet/booking summary shown above.\n\n");
        } else {
            sb.append("Status: ANONYMOUS VISITOR (Not Signed In)\n");
            sb.append("Concierge Instruction: Treat this visitor as an honored guest of Savora Fine Dining & Lounge. If they ask 'do you know me?' or 'who am I?', warmly greet them as a valued Savora guest, politely note that they are not currently signed in so you cannot see their personal profile yet, and invite them to Sign In (/login) or Sign Up (/register) for personalized booking, wallet, and concierge service.\n\n");
        }

        sb.append("=== SAVORA RESTAURANT LIVE INFO ===\n");
        sb.append("Name: Savora Fine Dining & Lounge\n");
        sb.append("Address: Hoa Lac Hi-Tech Park, Thach That, Hanoi\n");
        sb.append("Opening Hours: 10:00 AM - 10:30 PM Daily (Online table booking slots: 10:30 - 21:00; Last kitchen order: 10:00 PM; 120 mins dining + 10 mins cleaning turnaround)\n");
        sb.append("Concierge Hotline: 1900 6868 | Email: concierge@savora.vn\n");
        sb.append("Website & Portal Routes: Home (/home), Deals (/home#deals), Floor Map (/home#tables-section), Menu (/home#menu), Savora Wallet (/customer/wallet), My Bookings (/customer/reservations), Profile (/customer/profile), Forgot Password OTP (/forgot-password), Contact & Feedback (/contact), Table QR Ordering (/qr/table/{tableCode}?token=...), Waiter Portal (/staff/tables), Chef Kitchen Display (/staff/kitchen), Admin Dashboard (/admin/dashboard).\n\n");

        sb.append("=== SAVORA WALLET, EVENT DISCOUNTS, DEPOSITS, TABLE QR & REALTIME WORKFLOWS ===\n");
        sb.append("- Savora Prepaid Wallet (/customer/wallet): Signed-in customers can top up from 50,000 to 50,000,000 VND per request (quick presets: 200,000 / 500,000 / 1,000,000 / 2,000,000 VND) via a 15-minute "
                + vietQrBankName + " VietQR transfer (Account: " + vietQrAccountNo + " - " + vietQrAccountName
                + "). All QR payment modals (Wallet top-up, Booking deposit, and Table VietQR settlement) poll silently every 1.5 seconds (no-cache). When SePay webhook integration (/api/public/webhooks/sepay) receives an incoming transfer with the exact reference code (NAP-SAV-..., SAV-..., or ORD-SAV-...), it auto-verifies & credits within 1-2 seconds, closes the QR popup, and triggers an English confirmation celebration animation with zero manual refresh (Admin manual approval in Wallet & Deposits remains fallback; unconfirmed requests expire after 15 minutes). Wallet balance pays booking/pre-order deposits instantly and receives 100% automatic refunds on timely cancellations.\n");
        sb.append("- Event / Occasion Discounts (Synced End-to-End): Special occasion discounts apply from online booking all the way through Table QR running bills, Waiter checkout, and Admin invoices: ");
        sb.append(EventDiscountPolicy.getSupportedEventRules().stream()
                .map(r -> r.code() + " (-" + r.percent() + "%)")
                .collect(Collectors.joining(", ")));
        sb.append("; Family Dining / Standard has 0% event discount. Guests pick an occasion on /home, view active event discounts live in Table QR (#qr-event-deal-box / cart summary / running bill), and Waiters can also apply or switch the Event Discount inside the Bill Modal on /staff/tables before final settlement.\n");
        sb.append("- Booking Deposit & Pre-Order Visual Menu (/home): VIP Zone bookings or parties of >= 6 guests require a 200,000 VND hold deposit. Standard tables (< 6 guests, 1st/2nd Floor) have 0 VND hold unless pre-ordering dishes. Under \"Pre-Order Signature Dishes (Optional)\", guests click \"Browse & Select Dishes from Menu\" to open the visual menu modal with dish images, category tabs, search, + Add / - + controls, and confirm via a 2nd confirmation dialog (\"Confirm Pre-Order Dishes & Deposit\"). Pre-ordered dishes require a 50% dish deposit.\n");
        sb.append("- Deposit Payment & Refund Rules: Pay booking deposits via Savora Wallet (instant PAID & CONFIRMED) or VietQR Code (15-minute hold with 1.5s auto-confirm polling & English confirmation popup; auto-cancels if unpaid after 15 mins). Cancelled >= 2 hours prior to arrival -> 100% of PAID deposit refunded automatically to Savora Wallet. Cancelled < 2 hours or NO_SHOW -> deposit forfeited. Paid deposit is deducted from the final dine-in bill.\n");
        sb.append("- Early Check-In & Seating Window: Guests with bookings may check in up to 120 minutes (2 hours) early (staff confirms if > 30 mins early). Walk-in seating is blocked within 60 minutes prior to an upcoming reservation. Waiter floor cards show clean guest/booking status tags without clutter tags on idle tables.\n");
        sb.append("- Table QR Ordering, Mobile V2 UX, Sold-Out Visibility & 1-5 Star Dish Rating (/qr/table/{tableCode}?token=...): Physical table QR links include a security ?token= parameter (Staff/Admin opening /qr/table/{tableCode} auto-redirect with token). The guest Table QR ordering banner has NO 'Show Table QR Code' button across all tables, keeping a clean guest ordering UI with light/dark mode toggle, single-row category filter, search, 'In stock' toggle (default unchecked so sold-out dishes stay visible), New Order cart, and Kitchen Status tracker. On mobile (<= 980px), the menu renders as a compact 2-column visual dish grid with quick corner + / - N + steppers, a Dish Detail modal with 1-tap Quick Chef Notes ('Medium rare', 'Less spicy', 'Sauce on side', 'No garlic'), an always-visible sticky bottom Floating Glass Pill order bar + Kitchen button, and a slide-up bottom-sheet drawer for reviewing orders & kitchen updates (with locked/held table alerts surfaced above the menu and AI widget positioned above the bottom dock). Live menu refreshes every 4.5s: AVAILABLE dishes are selectable, while SOLD OUT (OUT_OF_STOCK) dishes are displayed in light gray with a SOLD OUT badge, disabled note input, and disabled 'Sold Out' button (server also rejects ordering sold-out dishes). Waiter Quick Menu also shows sold-out dishes grayed/disabled. Live kitchen tracker polls every 1.5s (PENDING -> COOKING -> READY -> SERVED). Once a dish is SERVED, guests at the table can submit a 1-5 star rating directly on Table QR without logging in, immediately updating /home#menu & Table QR averages.\n");
        sb.append("- Admin Live Table Orders & Portal (/admin/dashboard): Admin receives and monitors live dine-in/QR orders grouped by table number (tableCode) with ~2.5s auto-refresh, zone/table filters, toast alerts on new table orders, full Voucher + Event Discount breakdown, VietQR vs Cash analytics, Wallet & Deposits verification queue, AI usage logs, and soft-delete (HIDDEN) for historical dishes.\n");
        sb.append("- Payment Methods & Currency Standard (STRICT): All amounts display in VND. Final dine-in bill checkout supports ONLY VietQR Bank Transfer (15-minute QR with 1.5s auto-confirm & English celebration popup) and Cash Payment. Card Payment (Visa/Mastercard/ATM) and VNPay are NOT supported anywhere at Savora. Waiters cannot close a table while unpaid items remain.\n");
        sb.append("- Accounts & Password Reset (/forgot-password): Sign in via Email + Password or Google Sign-In; 3-step Email OTP forgot-password sends a 6-digit OTP (90s expiry, 20s resend cooldown; reaching 4 OTP cycles triggers a daily lock).\n\n");

        sb.append("Available Menu Dishes (" + dishes.size() + "):\n");
        for (Dish d : dishes) {
            BigDecimal eff = d.getDiscountPrice() != null ? d.getDiscountPrice() : d.getPrice();
            sb.append("- [AVAILABLE] ").append(d.getDishName())
                    .append(" [").append(d.getCategory() != null ? d.getCategory().getCategoryName() : "Main").append("]")
                    .append(Boolean.TRUE.equals(d.getIsSignature()) ? " (Signature)" : "")
                    .append(": ").append(fmtVnd(eff));
            if (d.getDiscountPrice() != null && d.getPrice() != null) {
                sb.append(" (original ").append(fmtVnd(d.getPrice())).append(")");
            }
            if (d.getPreparationTimeMinutes() != null) {
                sb.append(", ~").append(d.getPreparationTimeMinutes()).append("m prep");
            }
            if (d.getDescription() != null && !d.getDescription().isBlank()) {
                sb.append(" — ").append(d.getDescription());
            }
            sb.append("\n");
        }

        if (soldOutDishes != null && !soldOutDishes.isEmpty()) {
            sb.append("\nCurrently Sold-Out / Unavailable Dishes (" + soldOutDishes.size() + " — shown grayed out & non-selectable on Table QR):\n");
            for (Dish d : soldOutDishes) {
                BigDecimal eff = d.getDiscountPrice() != null ? d.getDiscountPrice() : d.getPrice();
                sb.append("- [SOLD OUT / OUT_OF_STOCK] ").append(d.getDishName())
                        .append(" [").append(d.getCategory() != null ? d.getCategory().getCategoryName() : "Main").append("]")
                        .append(": ").append(fmtVnd(eff));
                if (d.getDescription() != null && !d.getDescription().isBlank()) {
                    sb.append(" — ").append(d.getDescription());
                }
                sb.append("\n");
            }
        }

        sb.append("\nDining Tables (" + tables.size() + "):\n");
        for (DiningTable t : tables) {
            sb.append("- ").append(t.getTableCode()).append(" (").append(t.getTableName()).append(")")
                    .append(", Area: ").append(t.getArea())
                    .append(", Max seats: ").append(t.getCapacity())
                    .append(", Status: ").append(t.getStatus());
            if (t.getNote() != null && !t.getNote().isBlank()) {
                sb.append(" — ").append(t.getNote());
            }
            sb.append("\n");
        }

        sb.append("\nActive Vouchers (" + vouchers.size() + "):\n");
        for (Voucher v : vouchers) {
            sb.append("- ").append(v.getVoucherCode())
                    .append(" (-").append(v.getDiscountPercent()).append("%");
            if (v.getMinOrderValue() != null && v.getMinOrderValue().compareTo(BigDecimal.ZERO) > 0) {
                sb.append(", min ").append(fmtVnd(v.getMinOrderValue()));
            }
            if (v.getMaxDiscountAmount() != null) {
                sb.append(", max ").append(fmtVnd(v.getMaxDiscountAmount()));
            }
            sb.append("): ")
                    .append(v.getDescription() != null ? v.getDescription() : "")
                    .append("\n");
        }

        if (customSystemPrompt != null && !customSystemPrompt.isBlank()) {
            sb.append("\n=== EXTRA ADMIN INSTRUCTIONS ===\n");
            sb.append(customSystemPrompt.trim()).append("\n");
        }

        return sb.toString();
    }

    private List<GeminiApiClient.ChatTurn> buildConversationTurns(List<Map<String, String>> history, String currentMessage) {
        List<GeminiApiClient.ChatTurn> turns = new ArrayList<>();
        if (history != null && !history.isEmpty()) {
            int start = Math.max(0, history.size() - MAX_HISTORY_TURNS);
            for (int i = start; i < history.size(); i++) {
                Map<String, String> item = history.get(i);
                if (item == null) continue;
                String text = item.get("text");
                if (text == null || text.isBlank()) continue;
                String rawRole = item.get("role");
                String role = ("bot".equalsIgnoreCase(rawRole) || "model".equalsIgnoreCase(rawRole) || "assistant".equalsIgnoreCase(rawRole))
                        ? "model"
                        : "user";
                turns.add(new GeminiApiClient.ChatTurn(role, text.trim()));
            }
        }
        turns.add(new GeminiApiClient.ChatTurn("user", currentMessage));
        return turns;
    }

    private List<Map<String, String>> detectRelevantLinks(String userMsg, String aiReply, List<Dish> dishes, GuestContext guest) {
        String combined = ((userMsg != null ? userMsg : "") + " " + (aiReply != null ? aiReply : "")).toLowerCase(Locale.ROOT);
        if (isGuestIdentityOrRecognitionQuery(combined)) {
            return buildGuestRecognitionLinks(guest);
        }
        boolean mentionsDish = (dishes != null && dishes.stream()
                .anyMatch(d -> d.getDishName() != null && combined.contains(d.getDishName().toLowerCase(Locale.ROOT))))
                || containsAny(combined, "menu", "dish", "món", "thực đơn", "steak", "wagyu", "kobe", "miyazaki", "tenderloin",
                        "pho", "phở", "caviar", "trứng cá tầm", "foie gras", "gan ngỗng", "otoro", "tuna", "king crab", "cua hoàng đế",
                        "lamb", "cừu", "abalone", "bào ngư", "mille-feuille", "valrhona", "bordeaux", "champagne", "rượu vang",
                        "mineral water", "nước khoáng", "pellegrino", "lobster", "salmon", "hotpot", "lẩu", "bít tết",
                        "cá hồi", "tôm hùm", "ribs", "sườn", "dessert", "mocktail", "đánh giá", "rating", "star", "sao",
                        "uni", "hokkaido", "capellini", "sold out", "out of stock", "hết hàng", "tạm hết", "vnd");
        boolean mentionsWallet = containsAny(combined, "wallet", "ví savora", "nạp ví", "nạp tiền", "top up", "top-up", "topup",
                "số dư", "deposit", "đặt cọc", "tiền cọc", "hoàn tiền", "hoàn cọc", "refund")
                || (containsStandaloneWord(combined, "ví") && !combined.contains("ví dụ"))
                || containsStandaloneWord(combined, "cọc");
        boolean mentionsTable = containsAny(combined, "table", "bàn", "đặt bàn", "book", "reserve", "reservation",
                "pre-order", "preorder", "đặt món trước", "floor", "vip", "terrace", "qr", "check-in",
                "birthday", "sinh nhật", "anniversary", "kỷ niệm", "dating", "business", "event", "sự kiện");
        boolean mentionsVoucher = containsAny(combined, "voucher", "deal", "giảm giá", "khuyến mãi", "promo", "savora10", "welcome50", "vipparty20",
                "birthday", "sinh nhật", "anniversary", "kỷ niệm", "dating", "event", "sự kiện");
        boolean mentionsContact = containsAny(combined, "contact", "feedback", "liên hệ", "góp ý", "hotline", "1900 6868", "hoa lac", "hòa lạc");
        boolean mentionsForgotPwd = containsAny(combined, "quên mật khẩu", "forgot password", "reset password", "otp", "lấy lại mật khẩu");
        boolean mentionsAccount = containsAny(combined, "login", "sign in", "register", "đăng nhập", "đăng ký", "tài khoản", "profile", "my bookings");
        boolean mentionsSavora = containsAny(combined, "savora", "nhà hàng", "restaurant");

        if (!mentionsDish && !mentionsWallet && !mentionsTable && !mentionsVoucher && !mentionsContact
                && !mentionsForgotPwd && !mentionsAccount && !mentionsSavora) {
            return List.of();
        }
        List<Map<String, String>> links = new ArrayList<>();
        if (mentionsWallet) {
            links.add(link("💳 Savora Wallet & Top Up", "/customer/wallet"));
        }
        if (mentionsDish) {
            links.add(link("🍽️ View Menu", "/home#menu"));
        }
        if (mentionsTable) {
            links.add(link("🪑 Book a Table", "/home#tables-section"));
        }
        if (mentionsVoucher) {
            links.add(link("🎁 Voucher Deals", "/home#deals"));
        }
        if (mentionsForgotPwd) {
            links.add(link("🔑 Reset Password (OTP)", "/forgot-password"));
        }
        if (mentionsContact) {
            links.add(link("✉️ Contact & Feedback", "/contact"));
        }
        if (mentionsAccount) {
            links.add(link("📅 My Bookings", "/customer/reservations"));
        }
        if (links.isEmpty()) {
            links.add(link("🪑 Book a Table", "/home#tables-section"));
            links.add(link("🍽️ View Menu", "/home#menu"));
        }
        return links;
    }

    private Map<String, Object> tryLocalRestaurantReply(
            String msg,
            List<Dish> dishes,
            List<Dish> soldOutDishes,
            List<DiningTable> tables,
            List<Voucher> vouchers,
            GuestContext guest
    ) {
        String lower = msg.toLowerCase(Locale.ROOT);
        boolean isVi = looksVietnamese(msg);

        // 0. Valued Guest Recognition & Personal Account Concierge
        boolean asksHowToTopUp = containsAny(lower, "how to", "cách nạp", "nạp tiền", "nạp ví", "nạp vào ví", "top up", "top-up", "topup");
        if (isGuestIdentityOrRecognitionQuery(lower) && !asksHowToTopUp) {
            return buildGuestRecognitionReply(msg, guest, dishes.size(), tables.size(), "FALLBACK", "Local Assistant", null);
        }

        // 1. Savora Wallet & 15-minute VietQR Top-Up (/customer/wallet)
        boolean asksRefundOnly = containsAny(lower, "hoàn cọc", "hoàn tiền", "hủy bàn", "hủy đặt", "refund");
        boolean mentionsWalletTopUp = containsAny(lower,
                "wallet", "savora wallet", "top up", "top-up", "topup",
                "nạp ví", "nạp tiền", "nạp vào ví", "nạp vào", "vào ví", "trong ví",
                "ví savora", "ví người dùng", "tiền ví", "số dư", "duyệt nạp")
                || (containsStandaloneWord(lower, "ví") && !lower.contains("ví dụ"))
                || (containsStandaloneWord(lower, "nạp") && !lower.contains("nạp năng lượng"));
        if (mentionsWalletTopUp && !asksRefundOnly) {
            String reply = isVi
                    ? "💳 **Cách Nạp Tiền & Sử Dụng Ví Savora (`/customer/wallet`):**\n"
                    + "1. **Đăng nhập** tài khoản khách hàng → mở mục **Ví Savora** (`/customer/wallet`) hoặc bấm nhanh **Top Up QR →** ngay trong form đặt bàn.\n"
                    + "2. Nhập số tiền cần nạp (**50,000 – 50,000,000 VND** mỗi lần) để tạo mã **VietQR " + vietQrBankName + "** (`" + vietQrAccountNo + "` – **" + vietQrAccountName + "**, mã QR có hiệu lực **15 phút**).\n"
                    + "3. Quét QR chuyển khoản đúng số tiền & nội dung `NAP-SAV-...` *(chỉ hỗ trợ VietQR — không hỗ trợ thẻ/VNPay)*.\n"
                    + "4. Nếu đã bật **SePay Webhook**, hệ thống **tự động nhận tiền & cộng vào Ví sau 1–5 giây** (màn hình tự cập nhật không cần F5; hoặc Admin duyệt tay dự phòng trong *Wallet & Deposits*, quá 15 phút tự hủy).\n"
                    + "5. Số dư Ví dùng để thanh toán **tiền cọc đặt bàn / đặt món trước** tức thì (`PAID • CONFIRMED`) và nhận **hoàn cọc 100%** khi hủy trước giờ đến `≥ 2 tiếng`."
                    : "💳 **How to Top Up & Use Your Savora Wallet (`/customer/wallet`):**\n"
                    + "1. **Sign in** to your member account and open **Savora Wallet** (`/customer/wallet`), or click **Top Up QR →** inside the booking form.\n"
                    + "2. Enter an amount (**50,000 – 50,000,000 VND**) to generate a **15-minute " + vietQrBankName + " VietQR** (`" + vietQrAccountNo + "` – **" + vietQrAccountName + "**).\n"
                    + "3. Transfer with the exact `NAP-SAV-...` code *(VietQR bank transfer only — Card/VNPay are not supported)*.\n"
                    + "4. When **SePay Webhook** is connected, transfers are **auto-verified & credited within 1–5 seconds** (UI refreshes automatically; Admin approval in *Wallet & Deposits* remains available as fallback, and unconfirmed codes expire after 15 minutes).\n"
                    + "5. Use Wallet balance for **instant PAID booking & pre-order deposits** and automatic **100% refunds** when cancelling `≥ 2 hours` prior.";
            return buildReply(
                    false,
                    reply,
                    List.of(
                            link("💳 Savora Wallet & Top Up", "/customer/wallet"),
                            link("🪑 Book a Table", "/home#tables-section"),
                            link("🔐 Sign In", "/login")
                    ),
                    "FALLBACK",
                    "Local Assistant",
                    null
            );
        }

        // 2. Booking Deposit, Visual Pre-Order Menu Picker, 2h Refund & Early Check-In
        if (containsAny(lower, "đặt cọc", "tiền cọc", "deposit", "pre-order", "preorder",
                "đặt món trước", "chọn món trước", "hoàn cọc", "hoàn tiền", "refund",
                "hủy bàn", "hủy đặt", "cancel booking", "cancel reservation",
                "đến sớm", "tới sớm", "check-in sớm", "early check-in", "early arrival", "no-show", "walk-in")
                || containsStandaloneWord(lower, "cọc")) {
            String reply = isVi
                    ? "🧾 **Chính Sách Đặt Cọc, Đặt Món Trước & Hoàn Tiền Savora:**\n"
                    + "• **Cọc giữ bàn:** Bàn **VIP Zone** hoặc đoàn **≥ 6 khách** cần cọc giữ chỗ **200,000 VND** *(bàn thường tầng 1–2 dưới 6 khách là 0 VND nếu không đặt món trước)*.\n"
                    + "• **Đặt món trước (Visual Menu Picker):** Tại mục *Pre-Order Signature Dishes (Optional)* trên `/home`, bấm **Browse & Select Dishes from Menu** để xem thực đơn kèm hình ảnh, tìm/lọc món, bấm **+ Add** và xác nhận qua hộp thoại **Confirm Pre-Order Dishes & Deposit** (**cọc 50%** tiền món đặt trước).\n"
                    + "• **Thanh toán tiền cọc:** Chọn **Savora Wallet** *(xác nhận `PAID • CONFIRMED` tức thì)* hoặc **VietQR Code (giữ chỗ 15 phút)** chờ Admin duyệt. Tiền cọc đã thanh toán sẽ được **trừ vào hóa đơn cuối bữa**.\n"
                    + "• **Hoàn cọc & Check-in sớm:** Hủy bàn **trước giờ hẹn ≥ 2 giờ** được **hoàn 100% về Ví Savora** *(hủy `< 2 giờ` hoặc `NO_SHOW` mất cọc)*. Khách đã đặt bàn có thể **check-in sớm tối đa 120 phút (2 tiếng)**."
                    : "🧾 **Savora Booking Deposit, Pre-Order & Refund Policy:**\n"
                    + "• **Table Hold Deposit:** **200,000 VND** for **VIP Zone** tables or parties of **≥ 6 guests** *(`0 VND` hold for regular `< 6`-guest tables unless pre-ordering dishes)*.\n"
                    + "• **Visual Pre-Order Menu (`/home`):** Click **Browse & Select Dishes from Menu** under *Pre-Order Signature Dishes (Optional)* to browse dish photos, filter/search, add quantities (**50% dish deposit**), and confirm via the **Confirm Pre-Order Dishes & Deposit** modal.\n"
                    + "• **Deposit Payment:** Pay via **Savora Wallet** *(instant `PAID • CONFIRMED`)* or **VietQR Code (15m Hold)** for Admin verification. Paid deposits are **deducted from your final dine-in bill**.\n"
                    + "• **Refund & Early Arrival:** Cancellations **≥ 2 hours** prior receive a **100% automatic refund to Savora Wallet** *(`< 2 hours` or `NO_SHOW` forfeits the deposit)*. Reserved guests can **check in up to 120 minutes early** (Walk-in locks 60 mins prior).";
            return buildReply(
                    false,
                    reply,
                    List.of(
                            link("🪑 Book & Pre-Order Dishes", "/home#tables-section"),
                            link("💳 My Savora Wallet", "/customer/wallet"),
                            link("📅 My Bookings", "/customer/reservations")
                    ),
                    "FALLBACK",
                    "Local Assistant",
                    null
            );
        }

        // 3. Instant 1-5 Star Dish Rating on Table QR & Menu Sync
        if (containsAny(lower, "đánh giá món", "đánh giá", "chấm sao", "mấy sao", "số sao", "5 sao", "1-5 sao",
                "vote sao", "rate dish", "rate food", "dish rating", "star rating", "rating", "review")) {
            String reply = isVi
                    ? "⭐ **Đánh Giá Món Ăn 1–5 Sao Ngay Trên Table QR:**\n"
                    + "• Khi quét mã QR tại bàn (`/qr/table/{tableCode}?token=...`), món ăn nào chuyển trạng thái **SERVED (Đã lên món)** sẽ hiển thị nút chấm **1–5★**.\n"
                    + "• Khách ngồi tại bàn có thể **gửi đánh giá trực tiếp không cần đăng nhập**.\n"
                    + "• Điểm sao trung bình và số lượt đánh giá được **đồng bộ ngay lập tức** lên Thực đơn trang chủ (`/home#menu`) và trang Digital Table Menu."
                    : "⭐ **Instant 1–5★ Dish Rating on Table QR:**\n"
                    + "• When ordering via **Table QR** (`/qr/table/{tableCode}?token=...`), once a dish updates to **SERVED**, a **1–5★ rating** button appears directly on that item.\n"
                    + "• Guests at the table can submit ratings **without signing in**.\n"
                    + "• Average scores and review counts update immediately on `/home#menu` and the Digital Table Menu.";
            return buildReply(
                    false,
                    reply,
                    List.of(
                            link("🍽️ View Menu & Ratings", "/home#menu"),
                            link("🪑 Book a Table", "/home#tables-section")
                    ),
                    "FALLBACK",
                    "Local Assistant",
                    null
            );
        }

        // 4. Table QR Ordering & Accepted Payment Methods (VietQR & Cash ONLY — No Card/VNPay)
        if (containsAny(lower, "card", "thẻ", "visa", "mastercard", "credit", "debit", "vnpay", "momo", "zalopay",
                "qr", "token", "order", "kitchen", "pay", "payment", "bill", "invoice",
                "vietqr", "mbbank", "cash", "tiền mặt", "chuyển khoản", "thanh toán", "hóa đơn", "bếp")) {
            String reply = isVi
                    ? "📱 **Gọi Món Table QR, Món Hết Hàng & Thanh Toán (Chỉ VietQR & Tiền Mặt):**\n"
                    + "• **Thanh toán hóa đơn tại bàn:** Savora **CHỈ hỗ trợ Chuyển khoản VietQR " + vietQrBankName + "** (mã QR hiệu lực **15 phút**, `" + vietQrAccountNo + "` – **" + vietQrAccountName + "**, tự động xác nhận sau **1–2 giây** với popup tiếng Anh) và **Tiền mặt (Cash)** — **không hỗ trợ Thẻ (Card) hay VNPay**. *(Đặt cọc online hỗ trợ Ví Savora và VietQR).* \n"
                    + "• **Giao diện Table QR (`/qr/table/{tableCode}?token=...`):** Trên điện thoại hiển thị lưới món **2 cột** gọn mắt, danh mục vuốt ngang 1 hàng, lọc nhanh *In stock*, nút `+` / `− qty +` ngay góc ảnh, popup món hỗ trợ **Quick Chef Notes 1 chạm** (*Medium rare, Less spicy, Sauce on side, No garlic*), và thanh **Floating Glass Pill** luôn bám đáy màn hình để mở **Bottom Sheet** Giỏ hàng / Bếp (đã bỏ nút *Show Table QR Code*). Các món **hết hàng (`OUT_OF_STOCK`)** hiển thị **màu xám nhạt, gắn nhãn `SOLD OUT` và khóa không cho chọn/đặt**; ưu đãi sự kiện (như **Birthday -15%**) hiển thị trực tiếp trên hóa đơn tạm.\n"
                    + "• **Theo dõi bếp & Admin:** Tiến độ bếp cập nhật trực tiếp **PENDING → COOKING → READY → SERVED** kèm nút chấm **1–5★**, và Admin nhận đơn trực tiếp theo **số bàn** trên `/admin/dashboard`."
                    : "📱 **Table QR Ordering, Sold-Out Dishes & Checkout (VietQR & Cash ONLY):**\n"
                    + "• **Final Bill Settlement:** Savora accepts **ONLY VietQR Bank Transfer** (15-min " + vietQrBankName + " QR: `" + vietQrAccountNo + "` – **" + vietQrAccountName + "**, auto-verified within **1–2 seconds** with an English confirmation popup) and **Cash Payment** — **Card Payment** and **VNPay** are **NOT accepted**. *(Online booking deposits accept Savora Wallet & VietQR).* \n"
                    + "• **Table QR Experience (`/qr/table/{tableCode}?token=...`):** On mobile, the menu uses a compact **2-column visual grid**, single-row scrollable categories, `In stock` filter, corner `+` / `− qty +` controls, 1-tap **Quick Chef Notes** in the dish modal, and an always-visible sticky bottom **Floating Glass Pill** opening the Cart & Kitchen **Bottom Sheet** (with no *Show Table QR Code* button). **Sold-out (`OUT_OF_STOCK`) dishes** appear **light gray with a `SOLD OUT` badge and are disabled/non-selectable**; active Event Discounts (e.g., **Birthday -15%**) appear live in cart & running bills.\n"
                    + "• **Kitchen & Admin Live Sync:** Track dishes **PENDING → COOKING → READY → SERVED** with **1–5★ ratings** on served items, while Admin monitors live orders grouped by **table number** on `/admin/dashboard`.";
            return buildReply(
                    false,
                    reply,
                    List.of(
                            link("🍽️ View Signature Menu", "/home#menu"),
                            link("🪑 Book a Dining Table", "/home#tables-section"),
                            link("💳 Savora Wallet", "/customer/wallet")
                    ),
                    "FALLBACK",
                    "Local Assistant",
                    null
            );
        }

        // 5. Forgot Password via 3-Step Email OTP (/forgot-password)
        if (containsAny(lower, "quên mật khẩu", "forgot password", "reset password", "lấy lại mật khẩu", "khôi phục mật khẩu", "otp")) {
            String reply = isVi
                    ? "🔑 **Khôi Phục Mật Khẩu Bằng Email OTP (`/forgot-password`):**\n"
                    + "1. Truy cập trang **Quên mật khẩu** (`/forgot-password`) và nhập email tài khoản Savora đã đăng ký.\n"
                    + "2. Hệ thống gửi **mã OTP 6 chữ số** về email *(hiệu lực **90 giây**, chờ gửi lại **20 giây**, giới hạn cảnh báo 3 lần và khóa ngày ở chu kỳ OTP thứ 4)*.\n"
                    + "3. Xác thực mã OTP và đặt mật khẩu mới để đăng nhập lại."
                    : "🔑 **Password Reset via 3-Step Email OTP (`/forgot-password`):**\n"
                    + "1. Open the **Forgot Password** page (`/forgot-password`) and enter your registered Savora email.\n"
                    + "2. Enter the **6-digit OTP** sent to your inbox *(valid for **90 seconds**, **20s** resend cooldown; excessive requests lock on the 4th OTP cycle/day)*.\n"
                    + "3. Verify the OTP and set your new password.";
            return buildReply(
                    false,
                    reply,
                    List.of(
                            link("🔑 Reset Password (OTP)", "/forgot-password"),
                            link("🔐 Sign In", "/login")
                    ),
                    "FALLBACK",
                    "Local Assistant",
                    null
            );
        }

        // 6. Specific dish in database (both AVAILABLE and OUT_OF_STOCK)
        List<Dish> combinedDishes = new ArrayList<>(dishes.size() + (soldOutDishes != null ? soldOutDishes.size() : 0));
        combinedDishes.addAll(dishes);
        if (soldOutDishes != null) {
            combinedDishes.addAll(soldOutDishes);
        }
        for (Dish d : combinedDishes) {
            if (matchesDishQuery(lower, d)) {
                BigDecimal effPrice = d.getDiscountPrice() != null ? d.getDiscountPrice() : d.getPrice();
                String priceStr = fmtVnd(effPrice) + (d.getDiscountPrice() != null ? " (original " + fmtVnd(d.getPrice()) + ")" : "");
                String sig = Boolean.TRUE.equals(d.getIsSignature()) ? "★ Signature Dish • " : "";
                boolean isSoldOut = d.getStatus() == DishStatus.OUT_OF_STOCK;
                String statusBadge = isSoldOut
                        ? "SOLD OUT (OUT_OF_STOCK — shown grayed out & non-selectable on Table QR)"
                        : "AVAILABLE";
                String reply = "🍽️ **" + d.getDishName() + "** (" + sig + (d.getCategory() != null ? d.getCategory().getCategoryName() : "Main Menu") + ")\n"
                        + "• **Status:** " + statusBadge + "\n"
                        + "• **Price:** " + priceStr + "\n"
                        + "• **Prep Time:** ~" + (d.getPreparationTimeMinutes() != null ? d.getPreparationTimeMinutes() : 15) + " mins\n"
                        + "• **Details:** " + (d.getDescription() != null ? d.getDescription() : "Prepared fresh daily by our Executive Chef.");
                return buildReply(
                        false,
                        reply,
                        List.of(
                                link("🍽️ View on Signature Menu", "/home#menu"),
                                link("🪑 Reserve a Table to Dine", "/home#tables-section"),
                                link("🎁 Apply Voucher Deal", "/home#deals")
                        ),
                        "FALLBACK",
                        "Local Assistant",
                        null
                );
            }
        }

        // 6b. Event / Birthday / Anniversary / Business / Dating Discounts
        if (containsAny(lower, "birthday", "sinh nhật", "sinh nhat", "anniversary", "kỷ niệm", "ky niem",
                "dating", "hẹn hò", "business", "corporate", "công ty", "event", "occasion", "sự kiện")) {
            String eventLines = EventDiscountPolicy.getSupportedEventRules().stream()
                    .map(r -> "• **" + r.code() + " (" + r.label() + ")**: **-" + r.percent() + "%**")
                    .collect(Collectors.joining("\n"));
            String reply = isVi
                    ? "🎂 **Ưu Đãi Giảm Giá Theo Sự Kiện Tại Savora:**\n"
                    + eventLines + "\n• **Family Dining / Standard:** 0%\n\n"
                    + "Khách có thể chọn dịp sự kiện ngay khi đặt bàn trên `/home`, xem mức giảm hiển thị trực tiếp trên hóa đơn tạm của **Table QR** (`/qr/table/{tableCode}`), và nhân viên phục vụ (Waiter) có thể áp dụng hoặc chỉnh lại ưu đãi sự kiện ngay tại bước **Checkout** trước khi thanh toán (hiện chi tiết trên hóa đơn Admin)."
                    : "🎂 **Savora Event & Occasion Discounts:**\n"
                    + eventLines + "\n• **Family Dining / Standard:** 0%\n\n"
                    + "Select an occasion when booking online on `/home`, view the live discount inside **Table QR** (`/qr/table/{tableCode}`) cart & running bill, or have your Waiter apply/update it right inside the **Checkout Bill Modal** before payment.";
            return buildReply(
                    false,
                    reply,
                    List.of(
                            link("🪑 Book with Event Discount", "/home#tables-section"),
                            link("🎁 View Promotional Deals", "/home#deals")
                    ),
                    "FALLBACK",
                    "Local Assistant",
                    null
            );
        }

        // 7. Vouchers / Promotions / Discounts
        if (containsAny(lower, "voucher", "deal", "discount", "promo", "offer", "coupon", "sale", "khuyến mãi", "giảm giá", "mã")) {
            String voucherLines = vouchers.isEmpty()
                    ? "Currently no active promotional vouchers."
                    : vouchers.stream()
                    .map(v -> "• **" + v.getVoucherCode() + " (-" + v.getDiscountPercent() + "%)**: " + v.getDescription())
                    .collect(Collectors.joining("\n"));
            String eventSummary = EventDiscountPolicy.getSupportedEventRules().stream()
                    .map(r -> r.code() + " (-" + r.percent() + "%)")
                    .collect(Collectors.joining(", "));
            String reply = "🎁 **Active Savora Promotional Vouchers:**\n" + voucherLines
                    + "\n\n🎂 **Event & Occasion Discounts (Applied Through Checkout):**\n• " + eventSummary
                    + "\n\nYou can attach a voucher code during online booking and select event occasions from booking right through Waiter checkout!";
            return buildReply(
                    false,
                    reply,
                    List.of(
                            link("🎁 Claim Promotional Deals", "/home#deals"),
                            link("🪑 Book Table with Deal", "/home#tables-section")
                    ),
                    "FALLBACK",
                    "Local Assistant",
                    null
            );
        }

        // 8. Table Availability / Floor Map / VIP / Zones
        if (containsAny(lower, "table", "seat", "available", "floor", "vip", "terrace", "garden", "zone", "capacity", "room", "bàn", "chỗ")) {
            List<DiningTable> availTables = tables.stream()
                    .filter(t -> t.getStatus() == TableStatus.AVAILABLE)
                    .collect(Collectors.toList());
            String availSummary = availTables.isEmpty()
                    ? "All tables are currently occupied or reserved for the current slot, but you can book later time slots today!"
                    : availTables.stream()
                    .map(t -> "**" + t.getTableCode() + "** (" + t.getArea() + ", max " + t.getCapacity() + " seats)")
                    .collect(Collectors.joining(", "));

            String reply = "🪑 **Live Dining Table Status (" + availTables.size() + "/" + tables.size() + " Currently Available):**\n"
                    + "• **Available Right Now:** " + availSummary + "\n"
                    + "• **Zones:** 1st Floor (Main Hall, 2–8 seats), 2nd Floor (Garden Terrace, 6–8 seats), and VIP Private Suites (12–16 seats).\n"
                    + "• **Turnaround & Deposit Rule:** 120 mins dining + 10 mins sanitizing (130 mins total). VIP Zone or `≥ 6` guests require a **200,000 VND** deposit.";
            return buildReply(
                    false,
                    reply,
                    List.of(
                            link("🪑 View Live Floor Map", "/home#tables-section"),
                            link("📅 My Table Bookings", "/customer/reservations"),
                            link("💳 Savora Wallet", "/customer/wallet")
                    ),
                    "FALLBACK",
                    "Local Assistant",
                    null
            );
        }

        // 9. How to Book / Reservation Policy
        if (containsAny(lower, "book", "reserve", "reservation", "slot", "cancel", "party size", "đặt bàn", "đặt chỗ")) {
            String reply = isVi
                    ? "📅 **Hướng Dẫn Đặt Bàn & Đặt Món Trước Tại Savora (`/home`):**\n"
                    + "1. Chọn số khách (**Adults / Children**), **Ngày** & **Khung giờ (10:30 – 21:00)**, dịp sự kiện (**Birthday -15%**, **Anniversary -10%**, **Business -10%**, **Dating -5%**) rồi chọn bàn **Available** trên Floor Map.\n"
                    + "2. *(Tùy chọn)* Bấm **Browse & Select Dishes from Menu** để chọn món đặt trước kèm ảnh (**cọc 50%**) và xác nhận thêm 1 bước.\n"
                    + "3. Đính kèm **Voucher** và thanh toán tiền cọc *(nếu bàn VIP / ≥ 6 khách cần cọc 200,000 VND hoặc có đặt món)* qua **Ví Savora** (duyệt ngay) hoặc **VietQR (15 phút — tự động xác nhận sau 1–2s)**. Hủy trước `≥ 2 giờ` được hoàn 100% về Ví."
                    : "📅 **How to Reserve a Table & Pre-Order at Savora (`/home`):**\n"
                    + "1. Select **Adults**, **Children**, **Date**, **Time Slot (10:30 – 21:00)**, and optional **Occasion Discount** (**Birthday -15%**, **Anniversary -10%**, **Business -10%**, **Dating -5%**), then pick an **Available Table** on the Floor Map.\n"
                    + "2. *(Optional)* Click **Browse & Select Dishes from Menu** to pre-order dishes with photos (**50% dish deposit**) and confirm in the review modal.\n"
                    + "3. Attach a **Voucher** and pay any required deposit (**200,000 VND** for VIP Zone / `≥ 6` guests, plus 50% pre-order) via **Savora Wallet** *(instant)* or **VietQR (15m Hold — auto-confirms in 1–2s)**. Cancel `≥ 2h` prior for a 100% Wallet refund.";
            return buildReply(
                    false,
                    reply,
                    List.of(
                            link("🪑 Book a Table Now", "/home#tables-section"),
                            link("💳 Savora Wallet", "/customer/wallet"),
                            link("📅 My Bookings History", "/customer/reservations")
                    ),
                    "FALLBACK",
                    "Local Assistant",
                    null
            );
        }

        // 10. Menu / Dishes / Food / Drinks (including Sold-Out items)
        if (containsAny(lower, "menu", "dish", "food", "eat", "drink", "steak", "seafood", "salad", "dessert", "hotpot", "signature", "price", "sold out", "out of stock", "món", "thực đơn", "ăn", "uống", "giá", "hết hàng", "tạm hết", "hết món")) {
            String topDishes = dishes.stream().limit(5)
                    .map(d -> "• **" + d.getDishName() + "** — " + fmtVnd(d.getDiscountPrice() != null ? d.getDiscountPrice() : d.getPrice())
                            + (Boolean.TRUE.equals(d.getIsSignature()) ? " *(★ Signature)*" : ""))
                    .collect(Collectors.joining("\n"));
            String soldOutSection = (soldOutDishes != null && !soldOutDishes.isEmpty())
                    ? "\n\n🚫 **Currently Sold Out (`OUT_OF_STOCK`, shown grayed out & non-selectable on Table QR):**\n"
                    + soldOutDishes.stream().limit(5)
                    .map(d -> "• **" + d.getDishName() + "** — " + fmtVnd(d.getDiscountPrice() != null ? d.getDiscountPrice() : d.getPrice()) + " *(Sold Out)*")
                    .collect(Collectors.joining("\n"))
                    : "";
            String reply = "🍽️ **Savora Chef’s Signature Menu (" + dishes.size() + " Available Dishes):**\n"
                    + topDishes + soldOutSection + "\n\n"
                    + "Our menu spans *Starters & Salads*, *Prime Steaks & Seafood*, *Hotpot & Grill*, *Artisan Desserts*, and *Wines & Cocktails*. Sold-out items remain visible in light gray (`SOLD OUT`) on Table QR and cannot be ordered.";
            return buildReply(
                    false,
                    reply,
                    List.of(
                            link("🍽️ Browse Full Menu", "/home#menu"),
                            link("🪑 Reserve & Pre-Order", "/home#tables-section")
                    ),
                    "FALLBACK",
                    "Local Assistant",
                    null
            );
        }

        // 11. Contact / Feedback / Location / Hours
        if (containsAny(lower, "contact", "feedback", "email", "where", "location", "address", "hour", "open", "close", "phone", "hotline", "địa chỉ", "liên hệ", "mở cửa", "giờ", "góp ý")) {
            String reply = "📍 **Savora Fine Dining — Location, Hours & Guest Feedback:**\n"
                    + "• **Address:** Hoa Lac Hi-Tech Park, Thach That, Hanoi\n"
                    + "• **Opening Hours:** 10:00 AM – 10:30 PM Daily (Online booking slots: 10:30 – 21:00)\n"
                    + "• **Concierge Hotline:** 1900 6868 • **Email:** concierge@savora.vn\n"
                    + "• **Guest Feedback:** Visit our **Contact & Feedback** page to send us your thoughts and receive an instant confirmation email!";
            return buildReply(
                    false,
                    reply,
                    List.of(
                            link("✉️ Open Contact & Feedback Form", "/contact"),
                            link("🪑 Book a Table", "/home#tables-section")
                    ),
                    "FALLBACK",
                    "Local Assistant",
                    null
            );
        }

        // 12. Account / Profile / Sign In
        if (containsAny(lower, "account", "profile", "login", "sign in", "register", "sign up", "password", "google", "đăng nhập", "đăng ký", "tài khoản", "mật khẩu")) {
            String reply = isVi
                    ? "👤 **Tài Khoản Thành Viên, Ví Savora & Hồ Sơ Cá Nhân:**\n"
                    + "• Đăng nhập bằng **Email & Mật khẩu** hoặc **Google** để đặt bàn, quản lý **My Bookings**, cập nhật **Profile** và nạp **Ví Savora** (`/customer/wallet`).\n"
                    + "• Nếu quên mật khẩu, bạn có thể khôi phục bằng **Email OTP 3 bước** tại `/forgot-password`."
                    : "👤 **Savora Member Account, Wallet & Profile:**\n"
                    + "• Sign in with **Email & Password** or **Google** to book tables, manage **My Bookings**, update your **Profile**, and top up your **Savora Wallet** (`/customer/wallet`).\n"
                    + "• Forgot your password? Reset it anytime via **3-Step Email OTP** at `/forgot-password`.";
            return buildReply(
                    false,
                    reply,
                    List.of(
                            link("💳 Savora Wallet", "/customer/wallet"),
                            link("👤 My Account Profile", "/customer/profile"),
                            link("📅 My Bookings", "/customer/reservations"),
                            link("🔑 Reset Password (OTP)", "/forgot-password")
                    ),
                    "FALLBACK",
                    "Local Assistant",
                    null
            );
        }

        // 13. Greeting / Savora Overview
        if (containsAny(lower, "hi", "hello", "hey", "xin chào", "chào", "help", "savora", "restaurant", "nhà hàng")) {
            int soldOutCount = soldOutDishes != null ? soldOutDishes.size() : 0;
            String welcomeVi = guest != null && guest.authenticated()
                    ? "👋 Chào mừng **" + guest.fullName() + "** quay trở lại với **Savora Fine Dining & Lounge**!\n"
                    + "Rất hân hạnh được đón tiếp quý khách. Hiện bạn có thể nhờ mình kiểm tra:\n"
                    : "👋 Chào mừng bạn đến với **Trợ lý AI Nhà hàng Savora**!\nTôi có thể hỗ trợ bạn về:\n";
            String welcomeEn = guest != null && guest.authenticated()
                    ? "👋 Welcome back, **" + guest.fullName() + "**! It is a pleasure to assist a valued guest of **Savora Fine Dining & Lounge**.\n"
                    + "I can help you with:\n"
                    : "👋 Welcome to **Savora Fine Dining & Lounge AI Assistant**!\nI can help you with:\n";
            String reply = isVi
                    ? welcomeVi
                    + "• 🍽️ **Thực đơn & Món hết hàng** (" + dishes.size() + " món sẵn sàng" + (soldOutCount > 0 ? ", " + soldOutCount + " món đang tạm hết hiển thị xám trên QR" : "") + ")\n"
                    + "• 🎂 **Giảm giá Sự kiện** (`Birthday -15%`, `Anniversary -10%`, `Business -10%`, `Dating -5%`) & **Voucher**\n"
                    + "• 🪑 **Bàn trống, Đặt bàn & Đặt món trước kèm ảnh** (" + tables.size() + " bàn tại 3 khu vực)\n"
                    + "• 💳 **Ví Savora (Nạp VietQR tự xác nhận 1.5s), Tiền cọc & Hoàn 100% trước 2h**\n"
                    + "• ⭐ **Gọi món & Đánh giá 1–5★ QR tại bàn** • Thanh toán **VietQR / Tiền mặt** • **OTP & Liên hệ**"
                    : welcomeEn
                    + "• 🍽️ **Signature Menu & Sold-Out Status** (" + dishes.size() + " available" + (soldOutCount > 0 ? ", " + soldOutCount + " sold-out shown grayed on QR" : "") + ")\n"
                    + "• 🎂 **Event Discounts** (`Birthday -15%`, `Anniversary -10%`, `Business -10%`, `Dating -5%`) & **Vouchers**\n"
                    + "• 🪑 **Live Tables, Reservations & Visual Pre-Order Menu** (" + tables.size() + " tables across 3 zones)\n"
                    + "• 💳 **Savora Wallet (1.5s Auto-Verified VietQR), Deposits & 2h Refund Policy**\n"
                    + "• ⭐ **Table QR Ordering & 1–5★ Dish Ratings** • **VietQR / Cash** Checkout • **OTP & Feedback**";
            return buildReply(
                    false,
                    reply,
                    buildGuestAwareWelcomeLinks(guest),
                    "FALLBACK",
                    "Local Assistant",
                    null
            );
        }

        return null;
    }

    private GuestContext resolveGuestContext(Integer userId) {
        if (userId == null || userRepository == null) {
            return GuestContext.anonymous();
        }
        try {
            User user = userRepository.findById(userId).orElse(null);
            if (user == null || user.getStatus() == UserStatus.LOCKED) {
                return GuestContext.anonymous();
            }
            String fullName = ((user.getFirstName() != null ? user.getFirstName().trim() : "")
                    + " " + (user.getLastName() != null ? user.getLastName().trim() : "")).trim();
            if (fullName.isEmpty()) {
                fullName = user.getEmail() != null ? user.getEmail() : "Valued Guest";
            }
            Role primaryRole = user.getRoles() != null
                    ? user.getRoles().stream().findFirst().orElse(null)
                    : null;
            String roleName = primaryRole != null && primaryRole.getRoleName() != null
                    ? primaryRole.getRoleName().toUpperCase(Locale.ROOT)
                    : "CUSTOMER";

            BigDecimal walletBalance = user.getWalletBalance() != null ? user.getWalletBalance() : BigDecimal.ZERO;

            List<Reservation> reservations = reservationRepository != null
                    ? reservationRepository.findByCustomer_UserIdOrderByCreatedAtDesc(userId)
                    : List.of();
            if (reservations == null) {
                reservations = List.of();
            }

            LocalDate today = LocalDate.now();
            int completedVisits = 0;
            List<String> upcomingSummaries = new ArrayList<>();
            for (Reservation r : reservations) {
                if (r.getStatus() == ReservationStatus.COMPLETED || r.getStatus() == ReservationStatus.SEATED) {
                    completedVisits++;
                }
                boolean isUpcomingStatus = r.getStatus() == ReservationStatus.CONFIRMED
                        || r.getStatus() == ReservationStatus.PENDING
                        || r.getStatus() == ReservationStatus.SEATED;
                boolean isTodayOrFuture = r.getReservationDate() == null || !r.getReservationDate().isBefore(today);
                if (isUpcomingStatus && isTodayOrFuture && upcomingSummaries.size() < 3) {
                    String tableCode = r.getDiningTable() != null ? r.getDiningTable().getTableCode() : "TBD";
                    String dateStr = r.getReservationDate() != null ? r.getReservationDate().toString() : "";
                    String timeStr = r.getReservationTime() != null ? r.getReservationTime().toString() : "";
                    String occ = r.getOccasion() != null && !r.getOccasion().isBlank() ? ", " + r.getOccasion() : "";
                    upcomingSummaries.add(r.getReservationCode() + " (" + dateStr + " " + timeStr + ", Table " + tableCode + ", " + r.getStatus() + occ + ")");
                }
            }

            return new GuestContext(
                    true,
                    userId,
                    fullName,
                    user.getEmail(),
                    roleName,
                    walletBalance,
                    reservations.size(),
                    completedVisits,
                    List.copyOf(upcomingSummaries)
            );
        } catch (Exception ignored) {
            return GuestContext.anonymous();
        }
    }

    private boolean isGuestIdentityOrRecognitionQuery(String lower) {
        if (lower == null || lower.isBlank()) return false;
        return containsAny(lower,
                "you know me", "know me", "recognize me", "recognise me", "remember me",
                "who am i", "what is my name", "what's my name", "whats my name",
                "tell me my name", "say my name", "about me", "my status", "my info",
                "my account", "my profile", "my booking", "my bookings", "my reservation",
                "my reservations", "my wallet",
                "biết tôi", "biết anh", "biết chị", "biết em", "biết mình",
                "nhận ra tôi", "nhận ra anh", "nhận ra em", "nhớ tôi", "nhớ anh",
                "nhớ em", "nhớ mình", "tôi là ai", "anh là ai", "chị là ai",
                "em là ai", "mình là ai", "tên tôi", "tên anh", "tên chị",
                "tên em", "tên mình", "thông tin của tôi", "tài khoản của tôi",
                "ví của tôi", "đặt bàn của tôi", "khách hàng trân quý", "khách hàng chân quý",
                "khách quen");
    }

    private Map<String, Object> buildGuestRecognitionReply(
            String msg,
            GuestContext guest,
            int availableDishCount,
            int tableCount,
            String mode,
            String model,
            Map<String, Object> usage
    ) {
        boolean isVi = looksVietnamese(msg);
        if (guest != null && guest.authenticated()) {
            String loyaltyEn = guest.completedVisits() >= 2
                    ? "a **distinguished returning guest** (" + guest.completedVisits() + " completed visits)"
                    : "a **valued member** of **Savora Fine Dining & Lounge**";
            String loyaltyVi = guest.completedVisits() >= 2
                    ? "**khách hàng thân thiết** (" + guest.completedVisits() + " lần dùng bữa tại nhà hàng)"
                    : "**khách hàng trân quý** của **Savora Fine Dining & Lounge**";

            String bookingLineEn = guest.upcomingSummaries().isEmpty()
                    ? "You currently have **" + guest.totalReservations() + "** reservation record(s) with Savora (" + tableCount + " tables ready whenever you'd like to book next)."
                    : "Upcoming / Active: **" + String.join(" • ", guest.upcomingSummaries()) + "**";
            String bookingLineVi = guest.upcomingSummaries().isEmpty()
                    ? "Bạn hiện có **" + guest.totalReservations() + "** lịch sử đặt bàn tại Savora (" + tableCount + " bàn đang sẵn sàng đón tiếp)."
                    : "Lịch hẹn sắp tới: **" + String.join(" • ", guest.upcomingSummaries()) + "**";

            String reply = isVi
                    ? "✨ Dạ tất nhiên rồi ạ! Chào mừng **" + guest.fullName() + "** — bạn luôn là " + loyaltyVi + "!\n"
                    + "• 👤 **Tài khoản:** " + guest.fullName() + " (`" + guest.roleName() + "` • `" + guest.email() + "`)\n"
                    + "• 💳 **Số dư Ví Savora:** **" + fmtVnd(guest.walletBalance()) + "**\n"
                    + "• 📅 **Đặt bàn:** " + bookingLineVi + "\n\n"
                    + "Rất hân hạnh được phục vụ quý khách! Bạn muốn đặt bàn, xem thực đơn (" + availableDishCount + " món đang sẵn sàng), hay kiểm tra ví/lịch đặt của mình ạ?"
                    : "✨ Yes, of course! Welcome back, **" + guest.fullName() + "** — we are truly honored to have you as " + loyaltyEn + "!\n"
                    + "• 👤 **Account:** " + guest.fullName() + " (`" + guest.roleName() + "` • `" + guest.email() + "`)\n"
                    + "• 💳 **Savora Wallet Balance:** **" + fmtVnd(guest.walletBalance()) + "**\n"
                    + "• 📅 **Reservations:** " + bookingLineEn + "\n\n"
                    + "It is always our pleasure to host you! Would you like to reserve a table, explore our menu (" + availableDishCount + " dishes ready), or review your bookings?";

            return buildReply(false, reply, buildGuestRecognitionLinks(guest), mode, model, usage);
        }

        String anonReply = isVi
                ? "✨ Bạn luôn là **vị khách trân quý** của **Savora Fine Dining & Lounge**!\n"
                + "Hiện tại bạn đang truy cập ở chế độ khách chưa đăng nhập nên mình chưa nhìn thấy hồ sơ thành viên cá nhân của bạn.\n\n"
                + "Hãy **Đăng nhập** tài khoản Savora (hoặc Google Sign-In) để mình nhận ra tên bạn ngay lập tức, hỗ trợ kiểm tra **Ví Savora**, **Lịch đặt bàn** và các ưu đãi dành riêng cho bạn nhé!"
                : "✨ You are always a **valued guest** here at **Savora Fine Dining & Lounge**!\n"
                + "I don't see your personal member profile just yet because you aren't signed in right now.\n\n"
                + "Please **Sign In** with your Savora account (or Google Sign-In) so I can greet you personally by name and help check your **Savora Wallet**, **reservations**, and bespoke recommendations!";
        return buildReply(false, anonReply, buildGuestRecognitionLinks(guest), mode, model, usage);
    }

    private List<Map<String, String>> buildGuestRecognitionLinks(GuestContext guest) {
        if (guest != null && guest.authenticated()) {
            if ("ADMIN".equalsIgnoreCase(guest.roleName())) {
                return List.of(
                        link("📊 Admin Dashboard", "/admin/dashboard"),
                        link("👤 My Profile", "/staff/profile"),
                        link("🪑 Floor Map", "/home#tables-section")
                );
            }
            if ("STAFF".equalsIgnoreCase(guest.roleName())) {
                return List.of(
                        link("🍽️ Waiter Dashboard", "/staff/tables"),
                        link("👤 My Profile", "/staff/profile"),
                        link("🪑 Floor Map", "/home#tables-section")
                );
            }
            if ("CHEF".equalsIgnoreCase(guest.roleName())) {
                return List.of(
                        link("🔥 Chef KDS", "/staff/kitchen"),
                        link("👤 My Profile", "/staff/profile")
                );
            }
            return List.of(
                    link("📅 My Bookings", "/customer/reservations"),
                    link("💳 Savora Wallet", "/customer/wallet"),
                    link("👤 My Profile", "/customer/profile"),
                    link("🪑 Book a Table", "/home#tables-section")
            );
        }
        return List.of(
                link("🔐 Sign In", "/login"),
                link("✨ Sign Up", "/register"),
                link("🪑 Book a Table", "/home#tables-section"),
                link("🍽️ View Menu", "/home#menu")
        );
    }

    private List<Map<String, String>> buildGuestAwareWelcomeLinks(GuestContext guest) {
        if (guest != null && guest.authenticated() && "CUSTOMER".equalsIgnoreCase(guest.roleName())) {
            return List.of(
                    link("🪑 Book a Table", "/home#tables-section"),
                    link("📅 My Bookings", "/customer/reservations"),
                    link("💳 Savora Wallet", "/customer/wallet"),
                    link("👤 My Profile", "/customer/profile")
            );
        }
        return List.of(
                link("🪑 Book a Table", "/home#tables-section"),
                link("🍽️ View Menu", "/home#menu"),
                link("💳 Savora Wallet", "/customer/wallet"),
                link("✉️ Contact & Feedback", "/contact")
        );
    }

    private void recordUsageLog(
            String provider,
            String modelName,
            String status,
            int promptTokens,
            int outputTokens,
            int totalTokens,
            long latencyMs,
            String message,
            String errorMessage
    ) {
        try {
            aiChatUsageLogRepository.save(AiChatUsageLog.builder()
                    .provider(provider)
                    .modelName(modelName)
                    .status(status)
                    .promptTokens(promptTokens)
                    .outputTokens(outputTokens)
                    .totalTokens(totalTokens)
                    .latencyMs(latencyMs)
                    .userMessagePreview(safeShort(message, 240))
                    .errorMessage(errorMessage != null ? safeShort(errorMessage, 480) : null)
                    .build());
        } catch (Exception ignored) {
        }
    }

    private boolean isExplicitlyOffTopic(String msg, List<Dish> dishes) {
        if (msg == null || msg.isBlank()) return false;
        String lower = msg.toLowerCase(Locale.ROOT);
        boolean mentionsSavora = containsAny(lower,
                "savora", "nhà hàng", "restaurant", "menu", "thực đơn", "món", "dish",
                "bàn", "table", "đặt bàn", "book", "reserve", "voucher", "deal", "khuyến mãi",
                "giảm giá", "birthday", "sinh nhật", "sinh nhat", "anniversary", "kỷ niệm", "ky niem",
                "dating", "hẹn hò", "business", "event", "occasion", "sự kiện",
                "sold out", "out of stock", "hết hàng", "tạm hết", "hết món",
                "qr", "thanh toán", "hóa đơn", "vietqr", "mbbank", "tiền mặt", "cash",
                "thẻ", "card", "vnpay", "wallet", "savora wallet", "nạp tiền", "nạp ví", "nạp vào ví",
                "top up", "top-up", "topup", "số dư", "đặt cọc", "tiền cọc", "deposit",
                "hoàn tiền", "hoàn cọc", "refund", "pre-order", "preorder", "đặt món trước",
                "đánh giá", "chấm sao", "rating", "review", "mật khẩu", "password", "otp",
                "check-in", "checkin", "đến sớm", "tới sớm", "hủy bàn", "hủy đặt",
                "wagyu", "kobe", "miyazaki", "phở", "pho", "caviar", "foie gras",
                "king crab", "cua hoàng đế", "bào ngư", "abalone", "champagne", "bordeaux",
                "rượu vang", "nước khoáng", "mineral water", "hokkaido", "capellini", "sea urchin", "nhím biển",
                "sepay", "webhook", "waiter", "chef", "admin", "opening hours", "giờ mở cửa", "hotline",
                "liên hệ", "contact", "feedback", "góp ý", "address", "địa chỉ")
                || containsStandaloneWord(lower, "uni")
                || (containsStandaloneWord(lower, "ví") && !lower.contains("ví dụ"))
                || containsStandaloneWord(lower, "nạp")
                || containsStandaloneWord(lower, "cọc")
                || (dishes != null && dishes.stream()
                .anyMatch(d -> d.getDishName() != null && lower.contains(d.getDishName().toLowerCase(Locale.ROOT))));
        if (mentionsSavora || isGuestIdentityOrRecognitionQuery(lower)) {
            return false;
        }
        if (MATH_EXPR_PATTERN.matcher(lower).matches()) {
            return true;
        }
        for (String kw : OFF_TOPIC_KEYWORDS) {
            if (lower.contains(kw)) {
                return true;
            }
        }
        return false;
    }

    private List<Map<String, String>> defaultSavoraLinks() {
        return List.of(
                link("🪑 Book a Table", "/home#tables-section"),
                link("🍽️ View Menu", "/home#menu"),
                link("🎁 Promotional Deals", "/home#deals"),
                link("✉️ Contact & Feedback", "/contact")
        );
    }

    private Map<String, Object> buildBlockedReply(String userMsg, String mode, String model, Map<String, Object> usage) {
        boolean isVietnamese = looksVietnamese(userMsg);
        String msg = isVietnamese
                ? "🚫 **Câu hỏi ngoài phạm vi hỗ trợ**\n"
                + "Tôi là **Trợ lý AI của Nhà hàng Savora** và chỉ được cấu hình để trả lời **các thông tin liên quan đến website Savora** (thực đơn, giá món, bàn trống, đặt bàn & đặt món trước, đặt cọc & hoàn tiền, Ví Savora/nạp VietQR, voucher ưu đãi, gọi món & đánh giá 1–5★ QR tại bàn, thanh toán VietQR/Tiền mặt, quên mật khẩu OTP, giờ mở cửa và liên hệ/góp ý).\n\n"
                + "Tôi không trả lời các chủ đề bên ngoài nhà hàng. Anh/chị vui lòng chọn nhanh các mục của Savora bên dưới:"
                : "🚫 **Out-of-Scope Question**\n"
                + "I am the **Savora Fine Dining AI Assistant**, and I only answer questions related to the **Savora Restaurant website** (menu dishes, prices, live table availability, online reservations & pre-order, booking deposits & 2h refunds, Savora Wallet & VietQR top-up, vouchers, Table QR ordering & 1–5★ dish ratings, VietQR/Cash payments, OTP password reset, opening hours, and guest feedback).\n\n"
                + "I cannot answer unrelated questions. Please explore Savora using the links below:";
        return buildReply(true, msg, defaultSavoraLinks(), mode, model, usage);
    }

    private boolean matchesDishQuery(String lower, Dish d) {
        if (d.getDishName() == null) return false;
        String nameLower = d.getDishName().toLowerCase(Locale.ROOT);
        if (lower.contains(nameLower)) return true;
        if (nameLower.contains("kobe") && containsAny(lower, "kobe", "kobe a5", "bò kobe", "wagyu kobe")) return true;
        if (nameLower.contains("pho") && containsAny(lower, "pho", "phở", "phở bò", "phở wagyu")) return true;
        if (nameLower.contains("beluga") && containsAny(lower, "caviar", "beluga", "trứng cá tầm")) return true;
        if (nameLower.contains("foie gras") && containsAny(lower, "foie gras", "gan ngỗng")) return true;
        if (nameLower.contains("otoro") && containsAny(lower, "otoro", "cá ngừ", "tuna tartare")) return true;
        if (nameLower.contains("king crab") && containsAny(lower, "king crab", "cua hoàng đế")) return true;
        if (nameLower.contains("lamb") && containsAny(lower, "lamb", "sườn cừu", "cừu")) return true;
        if (nameLower.contains("miyazaki") && containsAny(lower, "miyazaki", "bò miyazaki")) return true;
        if (nameLower.contains("abalone") && containsAny(lower, "abalone", "bào ngư")) return true;
        if (nameLower.contains("mille-feuille") && containsAny(lower, "mille-feuille", "mille feuille", "ngàn lớp", "valrhona", "vàng 24k")) return true;
        if (nameLower.contains("bordeaux") && containsAny(lower, "bordeaux", "margaux", "rượu vang", "vang đỏ")) return true;
        if (nameLower.contains("champagne") && containsAny(lower, "champagne", "dom pérignon", "dom perignon", "sâm banh")) return true;
        if (nameLower.contains("mineral water") && containsAny(lower, "pellegrino", "mineral water", "nước khoáng")) return true;
        if (nameLower.contains("salmon") && containsAny(lower, "salmon", "cá hồi")) return true;
        if (nameLower.contains("tenderloin")
                && !containsAny(lower, "kobe", "miyazaki", "phở", "pho")
                && containsAny(lower, "tenderloin", "steak", "beef", "bít tết", "bò")) return true;
        if (nameLower.contains("lobster") && containsAny(lower, "lobster", "tôm hùm")) return true;
        if (nameLower.contains("hotpot") && !nameLower.contains("abalone") && containsAny(lower, "hotpot", "hot pot", "lẩu")) return true;
        if (nameLower.contains("pumpkin") && containsAny(lower, "pumpkin", "truffle soup", "bí đỏ")) return true;
        if (nameLower.contains("crème brûlée") && containsAny(lower, "crème brûlée", "creme brulee", "vanilla")) return true;
        if (nameLower.contains("mocktail") && containsAny(lower, "mocktail", "hibiscus")) return true;
        if (nameLower.contains("ribs") && containsAny(lower, "ribs", "pork", "iberico", "sườn")) return true;
        if ((nameLower.contains("hokkaido") || nameLower.contains("capellini"))
                && (containsAny(lower, "hokkaido", "capellini", "sea urchin", "cầu gai", "nhím biển") || containsStandaloneWord(lower, "uni"))) return true;
        return false;
    }

    private boolean containsAny(String text, String... keywords) {
        for (String kw : keywords) {
            if (text.contains(kw)) return true;
        }
        return false;
    }

    private boolean containsStandaloneWord(String text, String word) {
        if (text == null || word == null || word.isEmpty()) return false;
        return Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(word) + "(?![\\p{L}\\p{N}])")
                .matcher(text)
                .find();
    }

    private boolean looksVietnamese(String text) {
        if (text == null) return false;
        return text.chars().anyMatch(c -> c > 127)
                || containsAny(text.toLowerCase(Locale.ROOT), "anh", "em", "minh", "ban", "nha hang", "mon an", "dat ban", "giup", "khong", "duoc");
    }

    private Map<String, Object> buildReply(
            boolean blocked,
            String answer,
            List<Map<String, String>> links,
            String mode,
            String model,
            Map<String, Object> usage
    ) {
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("blocked", blocked);
        res.put("answer", answer);
        res.put("links", links);
        res.put("mode", mode);
        res.put("model", model);
        if (usage != null) {
            res.put("usage", usage);
        }
        return res;
    }

    private Map<String, String> link(String label, String url) {
        return Map.of("label", label, "url", url);
    }

    private String fmtVnd(BigDecimal amount) {
        if (amount == null) return "0 VND";
        return NumberFormat.getNumberInstance(Locale.US).format(amount.longValue()) + " VND";
    }

    private String normalizeApiToken(String raw) {
        if (raw == null) return "";
        String t = raw.trim();
        if (t.isEmpty()) return "";
        if (t.startsWith("Bearer ") || t.startsWith("bearer ")) {
            t = t.substring(7).trim();
        }
        int eqIdx = t.indexOf('=');
        if (eqIdx > 0 && eqIdx < 32) {
            String keyPart = t.substring(0, eqIdx).trim().toLowerCase(Locale.ROOT);
            if (keyPart.contains("api-key") || keyPart.contains("api_key") || keyPart.contains("token")) {
                t = t.substring(eqIdx + 1).trim();
            }
        }
        if ((t.startsWith("\"") && t.endsWith("\"")) || (t.startsWith("'") && t.endsWith("'"))) {
            if (t.length() >= 2) {
                t = t.substring(1, t.length() - 1).trim();
            }
        }
        return t;
    }

    private String maskToken(String token) {
        if (token == null || token.isBlank()) return "";
        String t = token.trim();
        if (t.length() <= 8) return "••••" + t.substring(Math.max(0, t.length() - 2));
        return t.substring(0, 4) + "••••••" + t.substring(t.length() - 4);
    }

    private String safeShort(String text, int maxLen) {
        if (text == null) return "";
        String clean = text.replaceAll("\\s+", " ").trim();
        return clean.length() <= maxLen ? clean : clean.substring(0, maxLen - 1) + "…";
    }
}
