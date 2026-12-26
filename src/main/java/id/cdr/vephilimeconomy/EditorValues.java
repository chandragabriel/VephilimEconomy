package id.cdr.vephilimeconomy;

import java.math.BigDecimal;
import java.util.Set;

final class EditorValues {
    private EditorValues() {}

    static BigDecimal adjust(BigDecimal value, int delta, BigDecimal limit) {
        return value.add(BigDecimal.valueOf(delta)).max(BigDecimal.ZERO).min(limit);
    }

    static String listingId(String material, Set<String> used) {
        String base = material.toLowerCase(java.util.Locale.ROOT);
        if (base.length() > 40) base = base.substring(0, 40);
        String id = base;
        for (int i = 2; used.contains(id); i++) id = base + "_" + i;
        return id;
    }

    static boolean validPrice(String mode, BigDecimal buy, BigDecimal sell) {
        return ("SELL".equals(mode) || buy.signum() > 0)
                && ("BUY".equals(mode) || sell.signum() > 0)
                && (!"BUY_SELL".equals(mode) || buy.compareTo(sell) >= 0);
    }
}
