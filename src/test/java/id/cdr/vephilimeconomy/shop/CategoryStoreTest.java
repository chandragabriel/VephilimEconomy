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
        var food = root.resolve("shops/buy/food.yml");
        var ore = root.resolve("shops/buy/ore.yml");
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

    @Test public void flatFoldersMigrateAndConflictsAreRejected() throws Exception {
        var root = temp.getRoot().toPath();
        var folder = Files.createDirectory(root.resolve("shops"));
        String shop = "shops:\n  ore:\n    enabled: false\n    npc-id: 7\n";
        Files.writeString(root.resolve("shops.yml"), "meta:\n  schema: 2\ncollector-npc-id: 17\n" + shop);
        Files.writeString(folder.resolve("ore.yml"), shop);
        var store = new CategoryStore(root, Logger.getAnonymousLogger());
        store.initialize();
        store.initialize();
        assertEquals(shop, Files.readString(folder.resolve("buy/ore.yml")));
        assertTrue(Files.isDirectory(folder.resolve("sell")));
        Files.writeString(folder.resolve("sell/ore.yml"), shop);
        assertThrows(IOException.class, store::importFiles);
        assertTrue(Files.readString(root.resolve("shops.yml")).contains("collector-npc-id: 17"));
    }

    @Test public void sellOnlyMovesOnceAndMixedKeepsOneFile() throws Exception {
        var root = temp.getRoot().toPath();
        var folder = Files.createDirectory(root.resolve("shops"));
        String ore = "  ore:\n    listings:\n      iron:\n        mode: SELL\n";
        String food = "  food:\n    listings:\n      apple:\n        mode: BUY_SELL\n";
        Files.writeString(root.resolve("shops.yml"), "meta:\n  schema: 2\nshops:\n" + ore + food);
        Files.writeString(folder.resolve("ore.yml"), "shops:\n" + ore);
        Files.writeString(folder.resolve("food.yml"), "shops:\n" + food);
        var store = new CategoryStore(root, Logger.getAnonymousLogger());
        store.initialize();
        store.initialize();
        assertTrue(Files.isRegularFile(folder.resolve("sell/ore.yml")));
        assertTrue(Files.isRegularFile(folder.resolve("buy/food.yml")));
        assertFalse(Files.exists(folder.resolve("sell/food.yml")));
        assertFalse(Files.exists(folder.resolve("ore.yml")));
        store.requireSynced();
    }
}
