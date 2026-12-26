package id.cdr.vephilimeconomy.gui;

import id.cdr.vephilimeconomy.economy.EconomyBridge;
import id.cdr.vephilimeconomy.shop.*;
import id.cdr.vephilimeconomy.storage.StockRepository;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.Test;
import java.util.LinkedHashMap;
import static org.mockito.Mockito.*;

public class ShopRenderTest {
    @Test public void fullMenuReadsBalanceOnceAndRefreshesNextTime() {
        JavaPlugin plugin = mock(JavaPlugin.class, call ->
                call.getMethod().getReturnType() == String.class ? "cve" : RETURNS_DEFAULTS.answer(call));
        EconomyBridge economy = mock(EconomyBridge.class);
        when(economy.format(anyDouble())).thenReturn("10");
        var gui = spy(new ShopGuiService(plugin, mock(StockRepository.class), economy, null, 16));
        var entries = new LinkedHashMap<String,ShopListing>();
        for (int i = 0; i < 54; i++) {
            var item = mock(ShopListing.class);
            when(item.slot()).thenReturn(i);
            entries.put("item" + i, item);
        }
        Shop shop = new Shop("food", "Food", 3, 54, true, "", entries);
        Player player = mock(Player.class);
        Inventory inv = mock(Inventory.class);
        doReturn(mock(ItemStack.class)).when(gui).render(eq(shop), any(ShopListing.class), any(ShopGuiService.ViewData.class));
        gui.populate(player, shop, inv);
        verify(economy).balance(player);
        verify(inv, times(54)).setItem(anyInt(), any(ItemStack.class));
        gui.populate(player, shop, inv);
        verify(economy, times(2)).balance(player);
    }
}
