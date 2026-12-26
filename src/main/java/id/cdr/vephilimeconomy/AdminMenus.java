package id.cdr.vephilimeconomy;

import id.cdr.vephilimeconomy.shop.Shop;
import id.cdr.vephilimeconomy.shop.ShopListing;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.*;

import java.util.*;

public final class AdminMenus implements Listener {
    private final CdrVephilimEconomy plugin;
    private final Map<UUID,String> selecting = new HashMap<>();
    private static final String ADMIN = "cdrvephilimeconomy.admin";

    AdminMenus(CdrVephilimEconomy plugin) { this.plugin = plugin; }

    private static final class Menu implements InventoryHolder {
        final Inventory inventory;
        final Map<Integer,Runnable> buttons = new HashMap<>();

        Menu(String name) {
            inventory = Bukkit.createInventory(this, 54, Component.text(name));
        }

        public Inventory getInventory() { return inventory; }

        void button(int slot, Material material, String title, Runnable run) {
            ItemStack item = new ItemStack(material);
            item.editMeta(meta -> meta.displayName(Component.text(title)));
            inventory.setItem(slot, item);
            buttons.put(slot, run);
        }
    }

    @EventHandler
    public void click(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof Menu menu)) return;
        event.setCancelled(true);
        Runnable action = menu.buttons.get(event.getRawSlot());
        if (action == null || !(event.getWhoClicked() instanceof Player player)) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && player.hasPermission(ADMIN)
                    && player.getOpenInventory().getTopInventory().getHolder() == menu) action.run();
        });
    }

    @EventHandler
    public void drag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Menu) event.setCancelled(true);
    }

    @EventHandler
    public void leave(PlayerQuitEvent event) { selecting.remove(event.getPlayer().getUniqueId()); }

    void reset() {
        selecting.clear();
        for (Player player : Bukkit.getOnlinePlayers())
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof Menu) player.closeInventory();
    }

    private void run(Player p, String args) {
        p.closeInventory();
        if (p.hasPermission(ADMIN)) p.performCommand("cdrvephilimeconomy:cve " + args);
    }

    private void suggest(Player p, String prefix, String hint) {
        p.closeInventory();
        p.sendMessage(Component.text("Klik untuk mengisi " + hint + " → /cve " + prefix)
                .clickEvent(ClickEvent.suggestCommand("/cve " + prefix + " ")));
    }

    private void confirm(Player p, String title, String args) {
        Menu menu = new Menu("Konfirmasi");
        menu.button(21, Material.LIME_CONCRETE, title, () -> run(p, args));
        menu.button(23, Material.RED_CONCRETE, "Batal", () -> open(p));
        p.openInventory(menu.inventory);
    }

    public void open(Player p) {
        if (!p.hasPermission(ADMIN)) return;
        selecting.remove(p.getUniqueId());
        shops(p, 0);
    }

    private void shops(Player p, int page) {
        Menu menu = new Menu("Shop Manager • " + (page + 1));
        List<String> ids = plugin.runtimeShopIds();
        for (int i = page * 45; i < Math.min(ids.size(), page * 45 + 45); i++) {
            String id = ids.get(i);
            menu.button(i % 45, Material.CHEST, id, () -> shop(p, id, 0));
        }
        if (page > 0) menu.button(45, Material.ARROW, "Sebelumnya", () -> shops(p, page - 1));
        if (ids.size() > (page + 1) * 45)
            menu.button(53, Material.ARROW, "Berikutnya", () -> shops(p, page + 1));
        menu.button(46, Material.EMERALD, "Buat shop", () -> suggest(p, "shop create", "ID [ukuran] [nama]"));
        menu.button(47, Material.BOOK, "Status", () -> run(p, "status"));
        menu.button(48, Material.COMPARATOR, "Diagnostik", () -> run(p, "doctor"));
        menu.button(50, Material.ENDER_CHEST, "Backup", () -> run(p, "backup"));
        menu.button(51, Material.CLOCK, "Reload", () -> run(p, "reload"));
        menu.button(52, Material.BLAZE_POWDER, "Hard reload", () -> confirm(p, "Hard reload", "reload hard"));
        p.openInventory(menu.inventory);
    }

    private void shop(Player p, String id, int page) {
        Shop shop = plugin.findRuntimeShop(id).orElseThrow();
        Menu menu = new Menu("Shop • " + id);
        List<ShopListing> items = List.copyOf(shop.listings().values());
        for (int i = page * 45; i < Math.min(items.size(), page * 45 + 45); i++) {
            ShopListing item = items.get(i);
            menu.button(i % 45, item.material(), item.id() + " • " + item.mode(), () -> edit(p, id, item));
        }
        if (page > 0) menu.button(45, Material.ARROW, "Sebelumnya", () -> shop(p, id, page - 1));
        if (items.size() > (page + 1) * 45)
            menu.button(53, Material.ARROW, "Berikutnya", () -> shop(p, id, page + 1));
        menu.button(46, Material.COMPASS, "Bind NPC • saat ini " + shop.npcId(), () -> {
            p.closeInventory();
            UUID uuid = p.getUniqueId();
            String token = new String(id);
            selecting.put(uuid, token);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (selecting.get(uuid) == token) {
                    selecting.remove(uuid);
                    p.sendMessage("Pemilihan NPC berakhir.");
                }
            }, 600L);
            p.sendMessage("Klik kanan NPC dalam 30 detik. /cve admin untuk batal.");
        });
        menu.button(47, Material.SHEARS, "Lepas NPC", () -> confirm(p, "Lepas " + id, "shop bind " + id + " -1"));
        String toggle = shop.enabled() ? "disable" : "enable";
        menu.button(48, Material.LEVER, toggle, () -> confirm(p, toggle + " " + id, "shop " + toggle + " " + id));
        menu.button(49, Material.OAK_DOOR, "Kembali", () -> open(p));
        menu.button(50, Material.WRITABLE_BOOK, "Tambah item", () -> suggest(p, "shop additem " + id,
                "ID material/hand slot mode hargaBeli hargaJual stokAwal maks"));
        menu.button(51, Material.NAME_TAG, "Nama", () -> suggest(p, "shop name " + id, "nama"));
        menu.button(52, Material.PAPER, "Detail dan stok", () -> run(p, "shop info " + id));
        p.openInventory(menu.inventory);
    }

    private void edit(Player p, String shop, ShopListing item) {
        Menu menu = new Menu("Item • " + item.id());
        String key = shop + " " + item.id();
        menu.button(20, Material.GOLD_INGOT, "BUY • " + item.buyPrice(),
                () -> suggest(p, "shop price " + key + " buy", "harga"));
        menu.button(21, Material.IRON_INGOT, "SELL • " + item.sellPrice(),
                () -> suggest(p, "shop price " + key + " sell", "harga"));
        menu.button(22, Material.BARREL, "Stok", () -> suggest(p, "shop stock " + key, "set/add/remove jumlah"));
        menu.button(23, Material.CHEST, "Maks • " + item.maxStock(),
                () -> suggest(p, "shop maxstock " + key, "batas stok"));
        menu.button(24, Material.LEVER, "Mode • " + item.mode(),
                () -> suggest(p, "shop mode " + key, "BUY/SELL/BUY_SELL"));
        menu.button(30, Material.HOPPER, "Slot • " + item.slot(), () -> suggest(p, "shop slot " + key, "slot"));
        menu.button(32, Material.BARRIER, "Hapus", () -> confirm(p, "Hapus " + key, "shop removeitem " + key + " CONFIRM"));
        menu.button(49, Material.ARROW, "Kembali", () -> shop(p, shop, 0));
        p.openInventory(menu.inventory);
    }

    public boolean select(NPCRightClickEvent event) {
        Player p = event.getClicker();
        String id = selecting.remove(p.getUniqueId());
        if (id == null) return false;
        event.setCancelled(true);
        if (p.hasPermission(ADMIN)) {
            int npc = event.getNPC().getId();
            confirm(p, id + " → NPC #" + npc + " " + event.getNPC().getName(), "shop bind " + id + " " + npc);
        }
        return true;
    }
}
