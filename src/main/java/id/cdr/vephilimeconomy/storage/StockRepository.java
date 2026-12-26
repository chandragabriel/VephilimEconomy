package id.cdr.vephilimeconomy.storage;

import id.cdr.vephilimeconomy.shop.Shop;
import id.cdr.vephilimeconomy.shop.ShopListing;
import id.cdr.vephilimeconomy.shop.ShopRegistry;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import id.cdr.vephilimeconomy.shop.TradingHours;
import java.time.LocalDate;
import java.util.UUID;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;

public final class StockRepository {
    private static final int SCHEMA_VERSION = 1;

    private final File file;
    private final File backupFile;
    private final File tempFile;
    private final File initializedMarker;
    private final Logger logger;
    private final Map<String, Integer> usage = new HashMap<>();
    private final Map<String, Long> due = new HashMap<>();
    private LocalDate day = LocalDate.now(TradingHours.ZONE);
    private final Map<String, Integer> stocks = new HashMap<>();

    public StockRepository(File file, Logger logger) {
        this.file = file;
        this.backupFile = new File(file.getParentFile(), file.getName() + ".bak");
        this.tempFile = new File(file.getParentFile(), file.getName() + ".tmp");
        this.initializedMarker = new File(file.getParentFile(), file.getName() + ".initialized");
        this.logger = logger;
    }

    public synchronized void load(ShopRegistry registry) throws IOException {
        stocks.clear();

        boolean snapshotExists = file.exists() || backupFile.exists() || tempFile.exists();
        if (!snapshotExists && initializedMarker.exists()) {
            throw new IOException("Semua snapshot stock hilang setelah storage pernah diinisialisasi. "
                    + "Refusing to reset stock to initial-stock.");
        }

        LoadResult loaded = loadBestSnapshot(registry);
        YamlConfiguration yaml = loaded.yaml();
        usage.clear();
        due.clear();
        day = LocalDate.now(TradingHours.ZONE);
        if (day.toString().equals(yaml.getString("trade.day"))) {
            var counts = yaml.getConfigurationSection("trade.usage");
            if (counts != null) for (String id : counts.getKeys(false)) {
                usage.put(id, validStock(counts.get(id), id));
            }
        }
        var schedule = yaml.getConfigurationSection("trade.due");
        if (schedule != null) for (String id : schedule.getKeys(false)) {
            if (schedule.getLong(id) <= 0) throw new IOException("Jadwal restock rusak: " + id);
            due.put(id, schedule.getLong(id));
        }
        boolean changed = loaded.recovered() || yaml.getInt("meta.schema", -1) != SCHEMA_VERSION;

        for (Shop shop : registry.all()) {
            for (ShopListing listing : shop.listings().values()) {
                String key = key(shop.id(), listing.id());
                String yamlPath = path(shop.id(), listing.id());
                Object raw = yaml.get(yamlPath);
                int value;

                if (raw == null) {
                    value = listing.initialStock();
                    changed = true;
                } else {
                    int stored = validStock(raw, yamlPath);
                    value = Math.min(listing.maxStock(), stored);
                    if (value != stored) {
                        logger.warning("Stock " + yamlPath + " dibatasi: " + stored + " -> " + value);
                        changed = true;
                    }
                }

                stocks.put(key, value);
            }
        }

        if (changed || !file.exists()) {
            persist();
        } else if (!backupFile.exists()) {
            refreshBackupBestEffort();
        }

        ensureInitializedMarker();
        cleanupStaleTemp();
    }

    public synchronized void reconcile(ShopRegistry registry) throws IOException {
        Map<String, Integer> previous = new HashMap<>(stocks);
        Map<String, Integer> next = new HashMap<>();
        int added = 0;
        int removed = 0;
        int clamped = 0;

        for (Shop shop : registry.all()) {
            for (ShopListing listing : shop.listings().values()) {
                String key = key(shop.id(), listing.id());
                Integer existing = previous.get(key);
                int value;
                if (existing == null) {
                    value = listing.initialStock();
                    added++;
                } else {
                    value = Math.max(0, Math.min(listing.maxStock(), existing));
                    if (value != existing) {
                        clamped++;
                    }
                }
                next.put(key, value);
            }
        }

        for (String key : previous.keySet()) {
            if (!next.containsKey(key)) {
                removed++;
            }
        }

        stocks.clear();
        stocks.putAll(next);
        try {
            ensureInitializedMarker();
            persist();
            cleanupStaleTemp();
            logger.info("Runtime stock reconcile selesai: entries=" + stocks.size()
                    + ", added=" + added + ", removed=" + removed + ", clamped=" + clamped + ".");
        } catch (IOException exception) {
            stocks.clear();
            stocks.putAll(previous);
            cleanupStaleTemp();
            throw exception;
        }
    }

    public synchronized int getStock(String shopId, String listingId) {
        return stocks.getOrDefault(key(shopId, listingId), 0);
    }

    public synchronized void setStock(String shopId, ShopListing listing, int newStock) throws IOException {
        if (newStock < 0 || newStock > listing.maxStock()) {
            throw new IllegalArgumentException("Stock out of bounds for " + shopId + "/" + listing.id());
        }

        String key = key(shopId, listing.id());
        Integer previous = stocks.put(key, newStock);
        try {
            ensureInitializedMarker();
            persist();
        } catch (IOException exception) {
            if (previous == null) {
                stocks.remove(key);
            } else {
                stocks.put(key, previous);
            }
            cleanupStaleTemp();
            throw exception;
        }
    }

    public synchronized int remaining(Shop shop, UUID player, LocalDate date) {
        if (shop.hours().dailyLimit() == 0) return Integer.MAX_VALUE;
        int used = day.equals(date) ? usage.getOrDefault(key(shop.id(), player.toString()), 0) : 0;
        return Math.max(0, shop.hours().dailyLimit() - used);
    }

    public synchronized void trade(Shop shop, ShopListing listing, int value, UUID player,
                                   int amount, LocalDate date) throws IOException {
        if (shop.hours().dailyLimit() == 0) {
            if (!listing.supply().unlimited()) setStock(shop.id(), listing, value);
            return;
        }
        if (amount <= 0 || remaining(shop, player, date) < amount) throw new IOException("Kuota tidak cukup");
        if (!day.equals(date)) {
            usage.clear();
            day = date;
        }
        String id = key(shop.id(), player.toString());
        int previous = usage.getOrDefault(id, 0);
        usage.put(id, previous + amount);
        try {
            setStock(shop.id(), listing, value);
        } catch (IOException | RuntimeException ex) {
            usage.put(id, previous);
            throw ex;
        }
    }

    public synchronized int restock(ShopRegistry registry, long now) throws IOException {
        Map<String, Long> next = new HashMap<>();
        Map<String, Integer> before = new HashMap<>();
        for (Shop shop : registry.all()) {
            if (!shop.enabled()) continue;
            for (ShopListing listing : shop.listings().values()) {
                var supply = listing.supply();
                if (supply.unlimited() || supply.minutes() == 0 || !listing.mode().canBuy()) continue;
                String stockId = key(shop.id(), listing.id());
                String timer = stockId + "|" + supply.minutes();
                long interval = supply.minutes() * 60000L;
                long deadline = due.getOrDefault(timer, now + interval);
                if (now >= deadline) {
                    int current = stocks.get(stockId);
                    int updated = supply.refill(current, listing.maxStock());
                    if (current != updated) {
                        before.put(stockId, current);
                        stocks.put(stockId, updated);
                    }
                    deadline = now + interval;
                }
                next.put(timer, deadline);
            }
        }
        if (due.equals(next)) return 0;
        var old = new HashMap<>(due);
        due.clear();
        due.putAll(next);
        try {
            persist();
            return before.size();
        } catch (IOException ex) {
            stocks.putAll(before);
            due.clear();
            due.putAll(old);
            throw ex;
        }
    }

    public synchronized void flush() throws IOException {
        persist();
        ensureInitializedMarker();
    }

    public synchronized int entryCount() {
        return stocks.size();
    }

    private LoadResult loadBestSnapshot(ShopRegistry registry) throws IOException {
        if (file.exists()) {
            try {
                YamlConfiguration yaml = loadStrict(file);
                validateStructure(yaml, registry, file);
                return new LoadResult(yaml, false);
            } catch (IOException primary) {
                logger.severe("stock.yml tidak valid: " + primary.getMessage());
                if (backupFile.exists()) {
                    try {
                        YamlConfiguration backup = loadStrict(backupFile);
                        validateStructure(backup, registry, backupFile);
                        restoreMainFrom(backupFile);
                        logger.warning("stock.yml dipulihkan otomatis dari stock.yml.bak.");
                        return new LoadResult(backup, true);
                    } catch (IOException backupFailure) {
                        primary.addSuppressed(backupFailure);
                    }
                }
                throw primary;
            }
        }

        if (backupFile.exists()) {
            YamlConfiguration backup = loadStrict(backupFile);
            validateStructure(backup, registry, backupFile);
            restoreMainFrom(backupFile);
            logger.warning("stock.yml hilang dan dipulihkan dari stock.yml.bak.");
            return new LoadResult(backup, true);
        }

        if (tempFile.exists()) {
            try {
                YamlConfiguration temp = loadStrict(tempFile);
                validateStructure(temp, registry, tempFile);
                restoreMainFrom(tempFile);
                logger.warning("stock.yml dipulihkan dari temporary snapshot karena snapshot utama/backup tidak tersedia.");
                return new LoadResult(temp, true);
            } catch (IOException exception) {
                throw new IOException("Snapshot sementara terakhir rusak. Pulihkan backup sebelum startup.", exception);
            }
        }

        logger.info("Belum ada snapshot stock. Menginisialisasi storage baru dari initial-stock.");
        return new LoadResult(new YamlConfiguration(), false);
    }

    private void persist() throws IOException {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Could not create plugin data folder: " + parent);
        }

        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("trade.day", day.toString());
        usage.forEach((id, count) -> yaml.set("trade.usage." + id, count));
        due.forEach((id, time) -> yaml.set("trade.due." + id, time));
        yaml.set("meta.schema", SCHEMA_VERSION);
        yaml.set("meta.updated-at", Instant.now().toString());
        for (Map.Entry<String, Integer> entry : stocks.entrySet()) {
            String[] parts = entry.getKey().split("\\|", 2);
            yaml.set(path(parts[0], parts[1]), entry.getValue());
        }

        try {
            yaml.save(tempFile);
            YamlConfiguration verified = loadStrict(tempFile);
            verifySnapshot(verified);
            moveReplace(tempFile, file);
            refreshBackupBestEffort();
        } catch (IOException exception) {
            cleanupStaleTemp();
            throw exception;
        }
    }

    private void ensureInitializedMarker() throws IOException {
        if (initializedMarker.isFile() && initializedMarker.length() > 0) return;
        File parent = initializedMarker.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            throw new IOException("Could not create stock marker directory: " + parent);
        }

        String marker = "schema=" + SCHEMA_VERSION + System.lineSeparator()
                + "initialized-at=" + Instant.now() + System.lineSeparator();
        Files.writeString(initializedMarker.toPath(), marker, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
    }

    private void verifySnapshot(YamlConfiguration yaml) throws IOException {
        if (yaml.getInt("meta.schema", -1) != SCHEMA_VERSION) {
            throw new IOException("Temporary stock snapshot schema verification failed");
        }

        if (!day.toString().equals(yaml.getString("trade.day"))) throw new IOException("Tanggal tidak cocok");
        for (var entry : usage.entrySet())
            if (yaml.getInt("trade.usage." + entry.getKey(), -1) != entry.getValue())
                throw new IOException("Verifikasi kuota gagal");
        for (var entry : due.entrySet())
            if (yaml.getLong("trade.due." + entry.getKey(), -1L) != entry.getValue())
                throw new IOException("Verifikasi restock gagal");
        for (Map.Entry<String, Integer> entry : stocks.entrySet()) {
            String[] parts = entry.getKey().split("\\|", 2);
            Object raw = yaml.get(path(parts[0], parts[1]));
            if (!(raw instanceof Number number) || !isWholeNumber(number)
                    || number.longValue() != entry.getValue()) {
                throw new IOException("Temporary stock snapshot verification failed for " + entry.getKey());
            }
        }
    }

    private static int validStock(Object raw, String name) throws IOException {
        if (!(raw instanceof Number number) || !isWholeNumber(number)
                || number.doubleValue() < 0 || number.doubleValue() > Integer.MAX_VALUE)
            throw new IOException("Jumlah stok/kuota tidak valid: " + name);
        return number.intValue();
    }

    private void validateStructure(YamlConfiguration yaml, ShopRegistry registry, File source) throws IOException {
        if (yaml.contains("trade")) {
            try {
                LocalDate.parse(yaml.getString("trade.day", ""));
            } catch (java.time.DateTimeException ex) {
                throw new IOException("Tanggal kuota tidak valid di " + source.getName(), ex);
            }
            for (String name : java.util.List.of("trade.usage", "trade.due")) {
                if (!yaml.contains(name)) continue;
                var section = yaml.getConfigurationSection(name);
                if (section == null) throw new IOException("Section rusak: " + name);
                for (String id : section.getKeys(false)) {
                    if (name.equals("trade.usage")) validStock(section.get(id), name + "." + id);
                    else if (!(section.isLong(id) || section.isInt(id)) || section.getLong(id) <= 0)
                        throw new IOException("Jadwal restock tidak valid: " + id);
                }
            }
        }
        for (Shop shop : registry.all()) {
            String branch = "shops." + shop.id();
            if (yaml.contains(branch) && !yaml.isConfigurationSection(branch))
                throw new IOException("Section stok tidak valid: " + branch);
            for (ShopListing listing : shop.listings().values()) {
                String id = path(shop.id(), listing.id());
                if (yaml.contains(id)) validStock(yaml.get(id), id);
            }
        }
        boolean hasConfiguredListings = registry.all().stream().anyMatch(shop -> !shop.listings().isEmpty());
        if (!hasConfiguredListings) {
            return;
        }

        if (yaml.getConfigurationSection("shops") == null) {
            throw new IOException(source.getName() + " tidak memiliki section shops");
        }
    }

    private YamlConfiguration loadStrict(File source) throws IOException {
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(source);
        } catch (InvalidConfigurationException exception) {
            throw new IOException("Invalid YAML in " + source.getName() + ": " + exception.getMessage(), exception);
        }
        return yaml;
    }

    private void restoreMainFrom(File source) throws IOException {
        File recovery = new File(file.getParentFile(), file.getName() + ".recover");
        try {
            Files.copy(source.toPath(), recovery.toPath(), StandardCopyOption.REPLACE_EXISTING);
            moveReplace(recovery, file);
        } finally {
            try {
                Files.deleteIfExists(recovery.toPath());
            } catch (IOException ignored) {
                // Best-effort cleanup only.
            }
        }
    }

    private void refreshBackupBestEffort() {
        if (!file.exists()) {
            return;
        }

        File backupTemp = new File(file.getParentFile(), backupFile.getName() + ".tmp");
        try {
            Files.copy(file.toPath(), backupTemp.toPath(), StandardCopyOption.REPLACE_EXISTING);
            // The source has already passed strict YAML parsing and snapshot verification.
            if (Files.mismatch(file.toPath(), backupTemp.toPath()) != -1)
                throw new IOException("Salinan backup berbeda dari snapshot utama");
            moveReplace(backupTemp, backupFile);
        } catch (IOException exception) {
            logger.warning("Gagal memperbarui stock backup: " + exception.getMessage());
            try {
                Files.deleteIfExists(backupTemp.toPath());
            } catch (IOException ignored) {
                // Best-effort cleanup only.
            }
        }
    }

    private void cleanupStaleTemp() {
        try {
            Files.deleteIfExists(tempFile.toPath());
        } catch (IOException exception) {
            logger.warning("Gagal membersihkan temporary stock file: " + exception.getMessage());
        }
    }

    private static void moveReplace(File source, File target) throws IOException {
        try {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static boolean isWholeNumber(Number number) {
        double value = number.doubleValue();
        return Double.isFinite(value) && value == Math.rint(value);
    }

    private static String key(String shopId, String listingId) {
        return shopId + "|" + listingId;
    }

    private static String path(String shopId, String listingId) {
        return "shops." + shopId + "." + listingId;
    }

    private record LoadResult(YamlConfiguration yaml, boolean recovered) {
    }
}
