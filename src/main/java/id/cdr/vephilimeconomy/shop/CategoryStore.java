package id.cdr.vephilimeconomy.shop;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.logging.Logger;

/** Categories are authoritative. shops.yml is the schema/journal compatibility snapshot. */
public final class CategoryStore {
    private final Path root, folder, snapshot;
    private final Logger logger;

    public CategoryStore(Path root, Logger logger) {
        this.root = root;
        this.logger = logger;
        folder = root.resolve("shops");
        snapshot = root.resolve("shops.yml");
    }

    private static YamlConfiguration read(Path file) throws IOException {
        if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("File tidak valid: " + file);
        var yaml = new YamlConfiguration();
        try {
            yaml.load(file.toFile());
        } catch (InvalidConfigurationException ex) {
            throw new IOException(file + ": " + ex.getMessage(), ex);
        }
        return yaml;
    }

    private static void write(Path path, String value) throws IOException {
        Path temp = Files.createTempFile(path.getParent(), ".cve-", ".tmp");
        try {
            Files.writeString(temp, value);
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static Map<String,String> split(YamlConfiguration yaml) throws IOException {
        ConfigurationSection shops = yaml.getConfigurationSection("shops");
        if (shops == null) throw new IOException("Section shops hilang");
        Map<String,String> parts = new TreeMap<>();
        for (String id : shops.getKeys(false)) {
            if (!id.matches("[a-z0-9_-]{1,48}") || !shops.isConfigurationSection(id))
                throw new IOException("ID atau isi kategori tidak valid: " + id);
            var part = new YamlConfiguration();
            part.set("shops." + id, shops.getConfigurationSection(id));
            parts.put(id, part.saveToString());
        }
        return parts;
    }

    private List<Path> categories() throws IOException {
        List<Path> files = new ArrayList<>();
        for (Path dir : List.of(folder, folder.resolve("buy"), folder.resolve("sell"))) {
            if (!dir.equals(folder) && Files.notExists(dir)) continue;
            if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Folder tidak valid: " + dir);
            try (var stream = Files.list(dir)) {
                stream.filter(p -> p.toString().endsWith(".yml")).sorted().forEach(files::add);
            }
        }
        return files;
    }

    private Path target(String id, YamlConfiguration yaml) {
        var listings = yaml.getConfigurationSection("shops." + id + ".listings");
        boolean sell = listings != null && !listings.getKeys(false).isEmpty()
                && listings.getKeys(false).stream().allMatch(k -> "SELL".equalsIgnoreCase(listings.getString(k + ".mode")));
        return folder.resolve(sell ? "sell" : "buy").resolve(id + ".yml");
    }

    private void migrateFolders() throws IOException {
        var files = categories();
        if (files.stream().anyMatch(p -> p.getParent().equals(folder))) backup();
        Files.createDirectories(folder.resolve("buy"));
        Files.createDirectories(folder.resolve("sell"));
        for (Path path : files) {
            if (!path.getParent().equals(folder)) continue;
            var yaml = read(path);
            String id = split(yaml).keySet().iterator().next();
            Path dest = target(id, yaml);
            if (Files.exists(dest)) throw new IOException("Kategori duplikat: " + id);
            Files.move(path, dest, StandardCopyOption.ATOMIC_MOVE);
        }
    }

    public Path backup() throws IOException {
        Path dir = Files.createTempDirectory(Files.createDirectories(root.resolve("backups")), "shop-");
        for (String name : List.of("shops.yml", "settings/pricing.yml", "config.yml", "gui/admin.yml", "gui/buy.yml", "gui/sell.yml", "gui/sell-categories.yml",
                "messages/player.yml", "data/stock.yml", "data/stock.yml.bak", "data/stock.yml.initialized",
                ".layout-v2", "data/.layout-v2")) {
            Path file = root.resolve(name);
            if (Files.isRegularFile(file)) {
                Files.createDirectories(dir.resolve(name).getParent());
                Files.copy(file, dir.resolve(name));
            }
        }
        Path npcs = root.resolve("npcs");
        if (Files.isDirectory(npcs, LinkOption.NOFOLLOW_LINKS)) {
            Path dest = Files.createDirectory(dir.resolve("npcs"));
            try (var paths = Files.list(npcs)) {
                for (Path file : paths.filter(p -> p.toString().endsWith(".yml")).toList()) {
                    if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) throw new IOException("File NPC tidak valid");
                    Files.copy(file, dest.resolve(file.getFileName()));
                }
            }
        }
        if (Files.exists(folder)) {
            Files.createDirectory(dir.resolve("shops"));
            for (Path file : categories()) {
                Path dest = dir.resolve(root.relativize(file));
                Files.createDirectories(dest.getParent());
                Files.copy(file, dest);
            }
        }
        return dir;
    }

    private void validate(Path path) throws IOException {
        ShopRegistry registry = new ShopRegistry();
        registry.load(path.toFile(), logger);
        if (registry.rejectedDefinitionCount() != 0) throw new IOException("Definisi shop ditolak, cek log");
    }

    public void initialize() throws IOException {
        if (Files.notExists(folder)) {
            validate(snapshot);
            var parts = split(read(snapshot));
            backup();
            Path staging = Files.createTempDirectory(root, ".shops-");
            for (var entry : parts.entrySet())
                Files.writeString(staging.resolve(entry.getKey() + ".yml"), entry.getValue());
            Files.move(staging, folder, StandardCopyOption.ATOMIC_MOVE);
        } else if (Files.exists(root.resolve("shops.yml.admin.pending"))) {
            // Let the original recovery journal decide whether the snapshot committed.
            // A stale category must never overwrite the pending snapshot.
            requireSynced();
        } else importFiles();
        migrateFolders();
    }

    private YamlConfiguration merge() throws IOException {
        var yaml = read(snapshot);
        var old = split(yaml);
        yaml.set("shops", null);
        yaml.createSection("shops");
        for (Path path : categories()) {
            var part = read(path);
            var keys = split(part).keySet();
            if (keys.size() != 1 || !path.getFileName().toString().equals(keys.iterator().next() + ".yml"))
                throw new IOException("Nama file harus sesuai satu ID shop: " + path);
            String key = "shops." + keys.iterator().next();
            if (yaml.contains(key)) throw new IOException("ID kategori duplikat: " + key);
            yaml.set(key, part.getConfigurationSection(key));
        }
        if (!old.isEmpty() && split(yaml).isEmpty()) throw new IOException("Folder shops kosong");
        return yaml;
    }

    public String importFiles() throws IOException {
        if (Files.exists(root.resolve("shops.yml.admin.pending")))
            throw new IOException("Selesaikan recovery mutation sebelum reload");
        var candidate = merge();
        if (split(candidate).equals(split(read(snapshot)))) return null;
        Path temp = Files.createTempFile(root, ".import-", ".tmp");
        try {
            candidate.save(temp.toFile());
            validate(temp);
            String previous = Files.readString(snapshot);
            backup();
            write(snapshot, candidate.saveToString());
            return previous;
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    public void restore(String previous) throws IOException {
        if (previous != null) write(snapshot, previous);
    }

    public void requireSynced() throws IOException {
        if (!split(merge()).equals(split(read(snapshot))))
            throw new IOException("Kategori berubah di disk. Jalankan /cve reload dahulu.");
    }

    // Each journalled admin action edits at most one shop.
    public void publish(byte[] before) throws IOException {
        var previous = new YamlConfiguration();
        try {
            previous.loadFromString(new String(before, java.nio.charset.StandardCharsets.UTF_8));
        } catch (InvalidConfigurationException ex) {
            throw new IOException(ex);
        }
        var old = split(previous);
        var next = split(read(snapshot));
        var ids = new HashSet<>(old.keySet());
        ids.addAll(next.keySet());
        ids.removeIf(id -> Objects.equals(old.get(id), next.get(id)));
        if (ids.size() > 1) throw new IOException("Perubahan lintas kategori ditolak");
        if (ids.isEmpty()) return;
        String id = ids.iterator().next();
        Path file = categories().stream().filter(p -> p.getFileName().toString().equals(id + ".yml"))
                .findFirst().orElse(null);
        if (next.containsKey(id)) {
            Path dest = target(id, read(snapshot));
            if (file != null && !file.equals(dest)) {
                Files.move(file, dest, StandardCopyOption.ATOMIC_MOVE);
            }
            write(dest, next.get(id));
        } else if (file != null) Files.delete(file);
    }
}
