package vn.edu.fpt.savora.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Shared occasion/event discount rules applied consistently across online bookings,
 * live table QR running bills, waiter checkout, and admin invoicing.
 */
public final class EventDiscountPolicy {

    public record EventRule(String code, String label, int percent) {}

    public static final String CLEARED_SENTINEL = "NONE";

    private static final List<EventRule> RULES = List.of(
            new EventRule("Birthday", "Birthday Celebration (-15%)", 15),
            new EventRule("Anniversary", "Anniversary Celebration (-10%)", 10),
            new EventRule("Business", "Corporate / Business Event (-10%)", 10),
            new EventRule("Dating", "Romantic Dating (-5%)", 5)
    );

    private static final Map<String, EventRule> BY_LOWER_CODE = Map.of(
            "birthday", RULES.get(0),
            "sinh nhat", RULES.get(0),
            "anniversary", RULES.get(1),
            "ky niem", RULES.get(1),
            "business", RULES.get(2),
            "dating", RULES.get(3)
    );

    private EventDiscountPolicy() {
    }

    public static List<EventRule> getSupportedEventRules() {
        return RULES;
    }

    public static String normalizeSubmittedOccasion(String rawOccasion) {
        if (rawOccasion == null) return CLEARED_SENTINEL;
        String trimmed = rawOccasion.trim();
        if (trimmed.isEmpty()
                || CLEARED_SENTINEL.equalsIgnoreCase(trimmed)
                || "CLEAR".equalsIgnoreCase(trimmed)
                || "STANDARD".equalsIgnoreCase(trimmed)
                || "Family Dining".equalsIgnoreCase(trimmed)) {
            return CLEARED_SENTINEL;
        }
        EventRule rule = resolveRule(trimmed);
        return rule != null ? rule.code() : CLEARED_SENTINEL;
    }

    public static EventRule resolveRule(String occasion) {
        if (occasion == null || occasion.isBlank() || CLEARED_SENTINEL.equalsIgnoreCase(occasion.trim())) {
            return null;
        }
        String key = occasion.trim().toLowerCase(Locale.ROOT);
        EventRule direct = BY_LOWER_CODE.get(key);
        if (direct != null) {
            return direct;
        }
        if (key.contains("birthday") || key.contains("sinh nhật") || key.contains("sinh nhat")) {
            return RULES.get(0);
        }
        if (key.contains("anniversary") || key.contains("kỷ niệm") || key.contains("ky niem")) {
            return RULES.get(1);
        }
        if (key.contains("business") || key.contains("company") || key.contains("công ty")) {
            return RULES.get(2);
        }
        if (key.contains("dating") || key.contains("date")) {
            return RULES.get(3);
        }
        return null;
    }

    public static int resolveDiscountPercent(String occasion) {
        EventRule rule = resolveRule(occasion);
        return rule != null ? rule.percent() : 0;
    }

    public static String resolveCanonicalCode(String occasion) {
        EventRule rule = resolveRule(occasion);
        return rule != null ? rule.code() : null;
    }

    public static String formatLabel(String occasion) {
        EventRule rule = resolveRule(occasion);
        return rule != null ? rule.label() : null;
    }

    public static BigDecimal calculateEventDiscount(BigDecimal baseAmount, String occasion) {
        int pct = resolveDiscountPercent(occasion);
        if (baseAmount == null || baseAmount.compareTo(BigDecimal.ZERO) <= 0 || pct <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal disc = baseAmount.multiply(BigDecimal.valueOf(pct))
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);
        return disc.min(baseAmount);
    }
}
