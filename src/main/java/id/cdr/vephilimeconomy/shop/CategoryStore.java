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
        if (!Files.isDirectory(folder, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Folder shops tidak tersedia");
        try (var stream = Files.list(folder)) {
            return stream.filter(p -> p.toString().endsWith(".yml")).sorted().toList();
        }
    }

    public Path backup() throws IOException {
        Path dir = Files.createTempDirectory(Files.createDirectories(root.resolve("backups")), "shop-");
        for (String name : List.of("shops.yml", "settings/pricing.yml", "config.yml", "gui/admin.yml",
                "messages/player.yml", "data/stock.yml", "data/stock.yml.bak", "data/stock.yml.initialized",
                ".layout-v2", "data/.layout-v2")) {
            Path file = root.resolve(name);
            if (Files.isRegularFile(file)) {
                Files.createDirectories(dir.resolve(name).getParent());
                Files.copy(file, dir.resolve(name));
            }
        }
        if (Files.exists(folder)) {
            Files.createDirectory(dir.resolve("shops"));
            for (Path file : categories()) Files.copy(file, dir.resolve("shops").resolve(file.getFileName()));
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
        Path file = folder.resolve(id + ".yml");
        if (next.containsKey(id)) write(file, next.get(id));
        else Files.delete(file);
    }
}
