package id.cdr.vephilimeconomy.shop;

import org.bukkit.configuration.ConfigurationSection;

public record Supply(boolean unlimited, int minutes, int amount) {
    public static final Supply DEFAULT = new Supply(false, 0, 0);

    public Supply {
        if (minutes < 0 || minutes > 525600 || amount < 0)
            throw new IllegalArgumentException("Interval atau jumlah restock tidak valid");
    }

    static Supply read(ConfigurationSection section) {
        if ((section.contains("unlimited") && !section.isBoolean("unlimited"))
                || (section.contains("restock-minutes") && !section.isInt("restock-minutes"))
                || (section.contains("restock-amount") && !section.isInt("restock-amount")))
            throw new IllegalArgumentException("Format restock tidak valid");
        return new Supply(section.getBoolean("unlimited"), section.getInt("restock-minutes"),
                section.getInt("restock-amount"));
    }

    public int refill(int current, int max) {
        if (unlimited || minutes == 0) return current;
        return amount == 0 ? max : (int) Math.min(max, (long) current + amount);
    }
}
