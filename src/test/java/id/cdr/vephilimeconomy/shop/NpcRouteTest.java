package id.cdr.vephilimeconomy.shop;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

public class NpcRouteTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private Shop shop(String id, int npc, boolean buy, boolean sell) {
        var s = mock(Shop.class);
        when(s.id()).thenReturn(id);
        when(s.npcId()).thenReturn(npc);
        when(s.enabled()).thenReturn(true);
        when(s.buys()).thenReturn(buy);
        when(s.sells()).thenReturn(sell);
        return s;
    }

    private String yaml(int npc, String type) {
        return "npc-id: " + npc + "\ntype: " + type + "\nsize: 27\ncategories:\n  food:\n    slot: 10\n";
    }

    @Test public void legacyMultipleAndSharedCategory() throws Exception {
        var dir = temp.getRoot().toPath();
        var food = shop("food", 12, true, true);
        var potions = shop("potions", 12, true, false);
        Files.writeString(dir.resolve("east.yml"), yaml(13, "BUY"));
        var routes = NpcRoute.load(dir, List.of(food, potions), 15);
        assertEquals(2, routes.get(12).entries().size());
        assertTrue(routes.get(12).accepts(food));
        assertTrue(routes.get(13).accepts(food));
        assertTrue(routes.get(15).accepts(food));
        assertFalse(routes.get(15).accepts(potions));
        assertFalse(routes.get(13).accepts(potions));
        assertEquals(10, routes.get(13).entries().get("food").slot());
    }

    @Test public void restrictedCollectorOnlyAcceptsAssignedOpenType() throws Exception {
        var dir = temp.getRoot().toPath();
        var food = shop("food", -1, true, true);
        var ore = shop("ore", -1, false, true);
        Files.writeString(dir.resolve("local.yml"), yaml(18, "SELL"));
        var routes = NpcRoute.load(dir, List.of(food, ore), 15);
        assertTrue(routes.get(15).accepts(ore));
        assertFalse(routes.get(18).accepts(ore));
        assertTrue(routes.get(18).accepts(food));
        when(food.enabled()).thenReturn(false);
        assertFalse(routes.get(18).accepts(food));
    }

    @Test public void collisionsAndBrokenConfigRejected() throws Exception {
        var dir = temp.getRoot().toPath();
        var all = List.of(shop("food", 12, true, true), shop("ore", -1, true, true));
        var a = dir.resolve("a.yml");
        for (String bad : List.of(yaml(12,"SELL"), yaml(15,"BUY"), yaml(11,"BOTH"),
                yaml(11,"BUY").replace("food","unknown"), yaml(11,"BUY").replace("slot: 10","slot: 27"),
                yaml(11,"BUY") + "  ore:\n    slot: 10\n")) {
            Files.writeString(a, bad);
            assertThrows(IOException.class, () -> NpcRoute.load(dir, all, 15));
        }
        Files.writeString(a, yaml(11,"BUY"));
        Files.writeString(dir.resolve("b.yml"), yaml(11,"BUY"));
        assertThrows(IOException.class, () -> NpcRoute.load(dir, all, 15));
    }
}
