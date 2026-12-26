package id.cdr.vephilimeconomy.shop;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.IOException;
import java.nio.file.Files;
import java.util.logging.Logger;
import static org.junit.Assert.*;

public class CategoryStoreTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void migrateImportPublishAndRejectInvalidChanges() throws Exception {
        var root = temp.getRoot().toPath();
        var file = root.resolve("shops.yml");
        var food = root.resolve("shops/food.yml");
        var ore = root.resolve("shops/ore.yml");
        var store = new CategoryStore(root, Logger.getAnonymousLogger());
        String legacy = "meta:\n  schema: 2\nshops:\n  food:\n    enabled: false\n    npc-id: 7\n  ore:\n    enabled: false\n";
        Files.writeString(file, legacy);
        store.initialize();
        assertEquals(legacy, Files.readString(file));
        assertTrue(Files.readString(food).contains("npc-id: 7"));
        assertFalse(Files.readString(food).contains("ore:"));
        String untouched = Files.readString(ore);
        store.requireSynced();
        Files.writeString(food, Files.readString(food).replace("npc-id: 7", "npc-id: 9"));
        assertThrows(IOException.class, store::requireSynced);
        assertEquals(legacy, store.importFiles());
        assertTrue(Files.readString(file).contains("npc-id: 9"));
        byte[] before = Files.readAllBytes(file);
        Files.writeString(file, Files.readString(file).replace("npc-id: 9", "npc-id: 11"));
        store.publish(before);
        assertTrue(Files.readString(food).contains("npc-id: 11"));
        assertEquals(untouched, Files.readString(ore));
        store.requireSynced();
        String good = Files.readString(file);
        Files.writeString(food, "shops:\n  food:\n    size: 13\n");
        assertThrows(IOException.class, store::importFiles);
        assertEquals(good, Files.readString(file));
        Files.writeString(food, untouched);
        assertThrows(IOException.class, store::importFiles);
        assertEquals(good, Files.readString(file));
    }
}
