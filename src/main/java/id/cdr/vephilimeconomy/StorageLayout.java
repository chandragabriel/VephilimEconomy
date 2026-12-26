package id.cdr.vephilimeconomy;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

final class StorageLayout {
    private StorageLayout() {}

    static void prepare(Path root) throws IOException {
        Path backups = Files.createDirectories(root.resolve("backups"));
        Path data = root.resolve("data");
        Path marker = root.resolve(".layout-v2");
        Path settings = Files.createDirectories(root.resolve("settings"));
        Path oldPrice = root.resolve("pricing.yml");
        Path price = settings.resolve("pricing.yml");
        boolean migrated = Files.exists(marker);
        if (migrated && (!Files.isDirectory(data) || !Files.isRegularFile(data.resolve(".layout-v2"))))
            throw new IOException("Folder data hilang. Pulihkan backup sebelum startup.");
        if (Files.exists(oldPrice) && (Files.exists(price) || migrated))
            throw new IOException("Konflik pricing.yml. Periksa settings dan root.");
        List<Path> legacy;
        try (var files = Files.list(root)) {
            legacy = files.filter(f -> f.getFileName().toString().matches("stock[.]yml([.].*)?")).toList();
        }
        if (!legacy.isEmpty() && (migrated || Files.exists(data)))
            throw new IOException("Konflik stok root dan data/. Rekonsiliasi sebelum startup.");
        if (!migrated && Files.exists(data) && !Files.isRegularFile(data.resolve(".layout-v2")))
            throw new IOException("Folder data tidak dikenal. Periksa sebelum migrasi.");
        if (!Files.exists(data)) {
            Path stage = Files.createTempDirectory(root, ".data-");
            for (Path source : legacy) {
                if (!Files.isRegularFile(source, LinkOption.NOFOLLOW_LINKS))
                    throw new IOException("Snapshot stok tidak valid: " + source);
                Path copy = Files.copy(source, stage.resolve(source.getFileName()));
                if (Files.mismatch(source, copy) != -1) throw new IOException("Salinan stok tidak sama");
            }
            Files.createFile(stage.resolve(".layout-v2"));
            Files.move(stage, data, StandardCopyOption.ATOMIC_MOVE);
            if (!legacy.isEmpty()) {
                Path archive = Files.createTempDirectory(backups, "legacy-stock-");
                for (Path source : legacy)
                    Files.move(source, archive.resolve(source.getFileName()), StandardCopyOption.ATOMIC_MOVE);
            }
        }
        if (Files.exists(oldPrice)) {
            Path archive = Files.createTempDirectory(backups, "legacy-settings-");
            Files.copy(oldPrice, archive.resolve("pricing.yml"));
            Files.move(oldPrice, price, StandardCopyOption.ATOMIC_MOVE);
        }
        if (!migrated) Files.createFile(marker);
    }

    static YamlConfiguration messages(Path root, YamlConfiguration config) throws IOException {
        Path path = Files.createDirectories(root.resolve("messages")).resolve("player.yml");
        YamlConfiguration result = new YamlConfiguration();
        if (Files.notExists(path)) {
            var section = config.getConfigurationSection("messages");
            if (section != null) section.getValues(false).forEach(result::set);
            Path temp = Files.createTempFile(path.getParent(), ".player-", ".tmp");
            result.save(temp.toFile());
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE);
        }
        try {
            result.load(path.toFile());
        } catch (InvalidConfigurationException ex) {
            throw new IOException("messages/player.yml: " + ex.getMessage(), ex);
        }
        return result;
    }
}
