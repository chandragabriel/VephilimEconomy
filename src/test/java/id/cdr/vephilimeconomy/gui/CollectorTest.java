package id.cdr.vephilimeconomy.gui;

import id.cdr.vephilimeconomy.shop.ListingMode;
import id.cdr.vephilimeconomy.util.InventoryUtil;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class CollectorTest {
    @Test public void separatesBothSides() {
        assertTrue(ShopGuiService.allowed(false, ListingMode.BUY));
        assertFalse(ShopGuiService.allowed(false, ListingMode.SELL));
        assertTrue(ShopGuiService.allowed(true, ListingMode.SELL));
        assertFalse(ShopGuiService.allowed(true, ListingMode.BUY));
        assertTrue(ShopGuiService.allowed(true, ListingMode.BUY_SELL));
        assertTrue(ShopGuiService.allowed(false, ListingMode.BUY_SELL));
    }

    @Test public void selectedSaleLeavesIdenticalUnselectedStackAlone() {
        var inv = mock(PlayerInventory.class);
        var item = mock(ItemStack.class);
        var template = mock(ItemStack.class);
        when(item.isSimilar(template)).thenReturn(true);
        when(item.getAmount()).thenReturn(12);
        when(inv.getStorageContents()).thenReturn(new ItemStack[]{item, null, item});
        var slots = java.util.Set.of(2);
        assertEquals(12, InventoryUtil.countPlain(inv, template, slots));
        assertFalse(InventoryUtil.removePlain(inv, template, 13, slots));
        assertTrue(InventoryUtil.removePlain(inv, template, 12, slots));
        verify(inv, never()).setItem(eq(0), any());
        verify(inv).setItem(2, null);
    }
}
