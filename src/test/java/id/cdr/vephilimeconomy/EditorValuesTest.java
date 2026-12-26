package id.cdr.vephilimeconomy;

import org.junit.Test;
import java.math.BigDecimal;
import java.util.Set;
import static org.junit.Assert.*;

public class EditorValuesTest {
    @Test public void priceAndStockBounds() {
        var limit = BigDecimal.TEN;
        assertEquals(BigDecimal.ZERO, EditorValues.adjust(BigDecimal.ONE, -10, limit));
        assertEquals(limit, EditorValues.adjust(BigDecimal.ONE, 100, limit));
        assertEquals(new BigDecimal("3.25"), EditorValues.adjust(new BigDecimal("2.25"), 1, limit));
    }

    @Test public void listingNamesDoNotCollide() {
        assertEquals("iron_ore_3", EditorValues.listingId("IRON_ORE", Set.of("iron_ore", "iron_ore_2")));
    }

    @Test public void activePricesMustBePositiveAndAvoidInvertedSpread() {
        assertFalse(EditorValues.validPrice("BUY", BigDecimal.ZERO, BigDecimal.ONE));
        assertFalse(EditorValues.validPrice("SELL", BigDecimal.ONE, BigDecimal.ZERO));
        assertFalse(EditorValues.validPrice("BUY_SELL", BigDecimal.ONE, BigDecimal.TEN));
        assertTrue(EditorValues.validPrice("BUY_SELL", BigDecimal.TEN, BigDecimal.ONE));
        assertTrue(EditorValues.validPrice("SELL", BigDecimal.ZERO, BigDecimal.ONE));
    }
}
