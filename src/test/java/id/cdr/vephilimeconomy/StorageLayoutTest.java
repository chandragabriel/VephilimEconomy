package id.cdr.vephilimeconomy;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.bukkit.configuration.file.YamlConfiguration;
import java.io.IOException;
import java.nio.file.Files;
import static org.junit.Assert.*;

public class StorageLayoutTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void preserveStockFamilyAndRejectConflictingSnapshots() throws Exception {
        var root = temp.getRoot().toPath();
        for (String suffix : new String[]{"", ".bak", ".initialized", ".tmp"})
            Files.writeString(root.resolve("stock.yml" + suffix), "snapshot" + suffix);
        Files.writeString(root.resolve("pricing.yml"), "enabled: false");
        StorageLayout.prepare(root);
        StorageLayout.prepare(root);
        assertEquals("enabled: false", Files.readString(root.resolve("settings/pricing.yml")));
        for (String suffix : new String[]{"", ".bak", ".initialized", ".tmp"})
            assertEquals("snapshot" + suffix, Files.readString(root.resolve("data/stock.yml" + suffix)));
        Files.writeString(root.resolve("stock.yml"), "other");
        assertThrows(IOException.class, () -> StorageLayout.prepare(root));
        assertEquals("snapshot", Files.readString(root.resolve("data/stock.yml")));
    }

    @Test public void rejectMissingDataAfterMigration() throws Exception {
        var root = temp.getRoot().toPath();
        StorageLayout.prepare(root);
        Files.move(root.resolve("data"), root.resolve("missing"));
        assertThrows(IOException.class, () -> StorageLayout.prepare(root));
    }

    @Test public void keepPlayerOverridesAcrossStartup() throws Exception {
        var root = temp.getRoot().toPath();
        var config = new YamlConfiguration();
        config.set("messages.prefix", "lama");
        assertEquals("lama", StorageLayout.messages(root, config).getString("prefix"));
        Files.writeString(root.resolve("messages/player.yml"), "prefix: baru");
        assertEquals("baru", StorageLayout.messages(root, config).getString("prefix"));
    }
}
