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
}
