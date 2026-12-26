package id.cdr.vephilimeconomy.shop;

import org.junit.Test;
import static org.junit.Assert.*;

public class ShopStyleTest {
    @Test public void patternsStayInTopSlots() {
        for (int rows = 1; rows <= 6; rows++) {
            int size = 9 * rows;
            for (int i = 0; i < size; i++) {
                assertEquals(i / 9 == rows - 1, ShopStyle.covers("bottom", size, i));
                assertEquals(i / 9 == 0 || i / 9 == rows - 1 || i % 9 == 0 || i % 9 == 8,
                        ShopStyle.covers("border", size, i));
                assertTrue(ShopStyle.covers("empty", size, i));
            }
        }
    }

    @Test public void invalidSourceDoesNotBecomePlain() {
        assertThrows(IllegalArgumentException.class, () -> new ItemSource("invalid", ""));
        assertThrows(IllegalArgumentException.class, () -> new ItemSource("", "!!"));
        assertNotEquals(ItemSource.PLAIN, new ItemSource("cadera:ore", ""));
    }

    @Test public void invalidThemeRejected() {
        assertThrows(IllegalArgumentException.class, () -> new ShopStyle("AUTO", "NONE", "empty", "bad"));
    }
}
