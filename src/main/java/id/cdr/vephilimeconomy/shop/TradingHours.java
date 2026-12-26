package id.cdr.vephilimeconomy.shop;

import java.time.*;
import org.bukkit.configuration.ConfigurationSection;

public record TradingHours(int start, int end, int dailyLimit) {
    public static final ZoneId ZONE = ZoneId.of("Asia/Jakarta");
    public static final TradingHours ALWAYS = new TradingHours(0, 0, 0);

    public TradingHours {
        if (start < 0 || start >= 1440 || end < 0 || end >= 1440 || dailyLimit < 0)
            throw new IllegalArgumentException("Jam toko atau kuota tidak valid");
    }

    public static TradingHours read(ConfigurationSection shop) {
        for (String key : java.util.List.of("open-minute", "close-minute", "daily-limit"))
            if (shop.contains(key) && !shop.isInt(key)) throw new IllegalArgumentException(key + " harus integer");
        return new TradingHours(shop.getInt("open-minute"), shop.getInt("close-minute"), shop.getInt("daily-limit"));
    }

    public boolean open(Instant time) {
        int minute = time.atZone(ZONE).toLocalTime().toSecondOfDay() / 60;
        if (start == end) return true;
        return start < end ? minute >= start && minute < end : minute >= start || minute < end;
    }

    public String label() {
        return start == end ? "24 jam" : LocalTime.ofSecondOfDay(start * 60L) + "–"
                + LocalTime.ofSecondOfDay(end * 60L) + " WIB";
    }
}
