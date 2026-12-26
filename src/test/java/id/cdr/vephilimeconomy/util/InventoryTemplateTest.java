package id.cdr.vephilimeconomy.util;

import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class InventoryTemplateTest {
    @Test public void saleOnlyTakesMatchingStacks() {
        PlayerInventory inv = mock(PlayerInventory.class);
        ItemStack template = mock(ItemStack.class);
        ItemStack other = mock(ItemStack.class);
        ItemStack match = mock(ItemStack.class);
        when(other.getAmount()).thenReturn(64);
        when(match.getAmount()).thenReturn(2);
        when(match.isSimilar(template)).thenReturn(true);
        when(inv.getStorageContents()).thenReturn(new ItemStack[]{other, match});
        assertEquals(2, InventoryUtil.countPlain(inv, template));
        assertFalse(InventoryUtil.removePlain(inv, template, 3));
        assertTrue(InventoryUtil.removePlain(inv, template, 2));
        verify(inv).setItem(1, null);
        verify(inv, never()).setItem(eq(0), any());
    }

    @Test public void customStackLimitAndDeliveryUseClonedTemplate() {
        PlayerInventory inv = mock(PlayerInventory.class);
        ItemStack template = mock(ItemStack.class);
        ItemStack part = mock(ItemStack.class);
        when(template.getMaxStackSize()).thenReturn(1);
        when(template.clone()).thenReturn(part);
        when(inv.getStorageContents()).thenReturn(new ItemStack[2]);
        assertFalse(InventoryUtil.canFit(inv, template, 3));
        assertTrue(InventoryUtil.addPlain(inv, template, 2));
        verify(part, times(2)).setAmount(1);
        verify(inv, times(2)).addItem(part);
        verify(template, never()).setAmount(anyInt());
    }
}
