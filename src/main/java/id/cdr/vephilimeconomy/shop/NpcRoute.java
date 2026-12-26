package id.cdr.vephilimeconomy.shop;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;

public record NpcRoute(int id, boolean selling, String title, int size, Map<String,Entry> entries,
                       Path file, String original) {
    public record Entry(int slot, String icon) {}
    public NpcRoute {
        entries = Collections.unmodifiableMap(new LinkedHashMap<>(entries));
    }

    public boolean accepts(Shop shop) {
        return shop.enabled() && entries.containsKey(shop.id()) && (selling ? shop.sells() : shop.buys());
    }

    public static Map<Integer,NpcRoute> load(Path dir, Collection<Shop> shops, int collector) throws IOException {
        Files.createDirectories(dir);
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Folder NPC tidak valid");
        Map<String,Shop> known = new LinkedHashMap<>();
        Map<Integer,Map<String,Entry>> legacy = new LinkedHashMap<>();
        if (collector >= 0) legacy.put(collector, new LinkedHashMap<>());
        for (Shop shop : shops) {
            known.put(shop.id(), shop);
            if (!shop.enabled()) continue;
            if (shop.sells() && collector >= 0)
                legacy.get(collector).put(shop.id(), new Entry(-1, "AUTO"));
            if (shop.buys() && shop.npcId() >= 0) {
                if (shop.npcId() == collector) throw new IOException("NPC BUY merangkap Pengepul: " + collector);
                legacy.computeIfAbsent(shop.npcId(), k -> new LinkedHashMap<>()).put(shop.id(), new Entry(-1, "AUTO"));
            }
        }
        Map<Integer,NpcRoute> result = new LinkedHashMap<>();
        try (var stream = Files.list(dir)) {
            for (Path path : stream.filter(p -> p.toString().endsWith(".yml")).sorted().toList()) {
                if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("File NPC tidak valid: " + path);
                var route = parse(path, Files.readString(path), known);
                if (result.putIfAbsent(route.id, route) != null) throw new IOException("ID NPC duplikat: " + route.id);
                if (legacy.containsKey(route.id) && route.selling != (route.id == collector))
                    throw new IOException("Tipe NPC bertentangan dengan binding lama: " + route.id);
            }
        }
        legacy.forEach((id, list) -> result.putIfAbsent(id, new NpcRoute(id, id == collector,
                id == collector ? "" : "Pedagang • Pilih kategori", 54, list, null, null)));
        return Collections.unmodifiableMap(result);
    }

    static NpcRoute parse(Path path, String raw, Map<String,Shop> known) throws IOException {
        try {
            var yaml = new YamlConfiguration();
            yaml.loadFromString(raw);
            int id = yaml.getInt("npc-id", -1);
            if (!yaml.isInt("npc-id") || id < 0) throw new IllegalArgumentException("npc-id");
            String type = yaml.getString("type", "").toUpperCase(Locale.ROOT);
            if (!Set.of("BUY","SELL").contains(type)) throw new IllegalArgumentException("type BUY atau SELL");
            boolean sell = type.equals("SELL");
            int size = yaml.getInt("size", 27);
            if ((yaml.contains("size") && !yaml.isInt("size")) || size < 9 || size > 54 || size % 9 != 0)
                throw new IllegalArgumentException("size 9–54 kelipatan 9");
            var root = yaml.getConfigurationSection("categories");
            if (root == null || root.getKeys(false).isEmpty()) throw new IllegalArgumentException("categories kosong");
            var used = new HashSet<Integer>();
            Map<String,Entry> entries = new LinkedHashMap<>();
            for (String key : root.getKeys(false)) {
                Shop shop = known.get(key);
                if (shop == null) throw new IllegalArgumentException("Kategori tidak ditemukan: " + key);
                var section = root.getConfigurationSection(key);
                if (section == null || !section.isInt("slot")) throw new IllegalArgumentException("slot " + key);
                int slot = section.getInt("slot");
                if (slot < 0 || slot >= size || !used.add(slot)) throw new IllegalArgumentException("Slot invalid/duplikat: " + slot);
                String icon = section.getString("icon", "AUTO");
                new ShopStyle(icon, "NONE", "border", "none");
                entries.put(key, new Entry(slot, icon));
            }
            if (sell && entries.size() > size - 2) throw new IllegalArgumentException("Sisakan 2 slot untuk menu jual");
            return new NpcRoute(id, sell, yaml.getString("display-name", sell ? "Pengepul" : "Pedagang"), size, entries, path, raw);
        } catch (InvalidConfigurationException | RuntimeException ex) {
            throw new IOException(path.getFileName() + ": " + ex.getMessage(), ex);
        }
    }
}
