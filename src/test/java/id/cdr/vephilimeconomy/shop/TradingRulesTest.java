package id.cdr.vephilimeconomy.shop;

import id.cdr.vephilimeconomy.storage.StockRepository;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.time.*;
import java.util.*;
import java.util.logging.Logger;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class TradingRulesTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private Instant at(int hour, int minute) {
        return LocalDate.of(2026, 12, 26).atTime(hour, minute).atZone(TradingHours.ZONE).toInstant();
    }

    @Test public void dayAndOvernightBoundaries() {
        var hours = new TradingHours(480, 1020, 0);
        assertFalse(hours.open(at(7,59)));
        assertTrue(hours.open(at(8,0)));
        assertFalse(hours.open(at(17,0)));
        var night = new TradingHours(1320, 120, 0);
        assertTrue(night.open(at(22,0)));
        assertTrue(night.open(at(0,30)));
        assertFalse(night.open(at(2,0)));
        assertTrue(TradingHours.ALWAYS.open(at(0,0)));
        assertThrows(IllegalArgumentException.class, () -> new TradingHours(1440, 0, 0));
    }

    @Test public void refillClampsWithoutOverflow() {
        assertEquals(64, new Supply(false, 1, Integer.MAX_VALUE).refill(40,64));
        assertEquals(64, new Supply(false, 1, 0).refill(1,64));
        assertEquals(7, new Supply(true, 1, 8).refill(7,64));
        assertEquals(7, Supply.DEFAULT.refill(7,64));
    }

    @Test public void durableQuotaAndRestock() throws Exception {
        ShopRegistry registry = mock(ShopRegistry.class);
        ShopListing item = mock(ShopListing.class);
        when(item.id()).thenReturn("bread");
        when(item.initialStock()).thenReturn(10);
        when(item.maxStock()).thenReturn(64);
        when(item.supply()).thenReturn(new Supply(false, 1, 4));
        when(item.mode()).thenReturn(ListingMode.BUY);
        var shop = new Shop("food", "Food", 3, 9, true, "", Map.of("bread", item),
                ShopStyle.DEFAULT, new TradingHours(0, 0, 5));
        when(registry.all()).thenReturn(List.of(shop));
        var file = new java.io.File(temp.getRoot(), "stock.yml");
        var repo = new StockRepository(file, Logger.getAnonymousLogger());
        repo.load(registry);
        UUID user = UUID.randomUUID();
        LocalDate today = LocalDate.now(TradingHours.ZONE);
        assertEquals(0, repo.restock(registry, 1000));
        repo.trade(shop, item, 6, user, 4, today);
        var loaded = new StockRepository(file, Logger.getAnonymousLogger());
        loaded.load(registry);
        assertEquals(1, loaded.remaining(shop, user, today));
        assertEquals(5, loaded.remaining(shop, UUID.randomUUID(), today));
        assertEquals(5, loaded.remaining(shop, user, today.plusDays(1)));
        assertThrows(java.io.IOException.class, () -> loaded.trade(shop, item, 4, user, 2, today));
        assertEquals(6, loaded.getStock("food", "bread"));
        assertEquals(0, loaded.restock(registry, 60999));
        assertEquals(1, loaded.restock(registry, 61000));
        assertEquals(10, loaded.getStock("food", "bread"));
        assertEquals(1, loaded.restock(registry, 900000));
        assertEquals(14, loaded.getStock("food", "bread"));
        assertEquals(0, loaded.restock(registry, 900001));
    }

    private ShopRegistry breadRegistry() {
        ShopRegistry registry = mock(ShopRegistry.class);
        ShopListing item = mock(ShopListing.class);
        when(item.id()).thenReturn("bread");
        when(item.initialStock()).thenReturn(10);
        when(item.maxStock()).thenReturn(64);
        var shop = new Shop("food", "Food", 3, 9, true, "", Map.of("bread", item));
        when(registry.all()).thenReturn(List.of(shop));
        return registry;
    }

    @Test public void corruptAmountUsesBackupInsteadOfInitialStock() throws Exception {
        var root = temp.getRoot().toPath();
        var file = root.resolve("stock.yml");
        var backup = root.resolve("stock.yml.bak");
        String prefix = "meta:\n  schema: 1\nshops:\n  food:\n    bread: ";
        java.nio.file.Files.writeString(file, prefix + "invalid");
        java.nio.file.Files.writeString(backup, prefix + "3");
        var repo = new StockRepository(file.toFile(), Logger.getAnonymousLogger());
        repo.load(breadRegistry());
        assertEquals(3, repo.getStock("food", "bread"));
        assertEquals(-1L, java.nio.file.Files.mismatch(file, backup));
    }

    @Test public void lastCorruptTemporarySnapshotIsPreserved() throws Exception {
        var root = temp.getRoot().toPath();
        var file = root.resolve("stock.yml.tmp");
        java.nio.file.Files.writeString(file, "shops: [");
        var repo = new StockRepository(root.resolve("stock.yml").toFile(), Logger.getAnonymousLogger());
        assertThrows(java.io.IOException.class, () -> repo.load(breadRegistry()));
        assertEquals("shops: [", java.nio.file.Files.readString(file));
        assertFalse(java.nio.file.Files.exists(root.resolve("stock.yml")));
    }

    @Test public void invalidQuotaDoesNotSilentlyReset() throws Exception {
        var file = temp.getRoot().toPath().resolve("stock.yml");
        java.nio.file.Files.writeString(file, "trade:\n  day: broken\nshops:\n  food:\n    bread: 1");
        var repo = new StockRepository(file.toFile(), Logger.getAnonymousLogger());
        assertThrows(java.io.IOException.class, () -> repo.load(breadRegistry()));
    }

    @Test public void stockChangesDoNotRewriteInitializationMarker() throws Exception {
        var root = temp.getRoot().toPath();
        var repo = new StockRepository(root.resolve("stock.yml").toFile(), Logger.getAnonymousLogger());
        var registry = breadRegistry();
        repo.load(registry);
        var marker = root.resolve("stock.yml.initialized");
        String initial = java.nio.file.Files.readString(marker);
        repo.setStock("food", registry.all().iterator().next().listings().get("bread"), 7);
        assertEquals(initial, java.nio.file.Files.readString(marker));
        assertEquals(-1L, java.nio.file.Files.mismatch(root.resolve("stock.yml"), root.resolve("stock.yml.bak")));
    }
}
