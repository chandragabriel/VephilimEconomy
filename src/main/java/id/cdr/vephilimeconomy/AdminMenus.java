package id.cdr.vephilimeconomy;

import id.cdr.vephilimeconomy.shop.NpcRoute;
import id.cdr.vephilimeconomy.shop.Shop;
import id.cdr.vephilimeconomy.shop.ShopListing;
import net.citizensnpcs.api.event.NPCRightClickEvent;
import net.kyori.adventure.text.Component;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.*;

import java.util.*;
import id.cdr.vephilimeconomy.shop.ItemSource;
import id.cdr.vephilimeconomy.shop.ShopStyle;
import java.util.function.Consumer;
import java.math.BigDecimal;
import org.bukkit.configuration.file.YamlConfiguration;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;

public final class AdminMenus implements Listener {
    private final CdrVephilimEconomy plugin;
    private final Map<UUID,ItemSource> saving = new HashMap<>();
    public ItemSource selection(Player player) { return saving.remove(player.getUniqueId()); }

    private final Map<UUID,String> selecting = new HashMap<>();
    private static final String ADMIN = "cdrvephilimeconomy.admin";

    AdminMenus(CdrVephilimEconomy plugin) { this.plugin = plugin; }

    private static final class Menu implements InventoryHolder {
        final Inventory inventory;
        final Map<Integer,Runnable> buttons = new HashMap<>();

        Consumer<ItemStack> pick;

        Menu(String name) { this(54, Component.text(name)); }

        Menu(int size, Component title) {
            inventory = Bukkit.createInventory(this, size, title);
        }

        public Inventory getInventory() { return inventory; }

        void button(int slot, Material material, String title, Runnable run) {
            button(slot, new ItemStack(material), title, run);
        }

        void button(int slot, ItemStack template, String title, Runnable run) {
            ItemStack item = template == null ? new ItemStack(Material.BARRIER) : template.clone();
            item.setAmount(1);
            item.editMeta(meta -> meta.displayName(Component.text(title)));
            inventory.setItem(slot, item);
            buttons.put(slot, run);
        }
    }

    @EventHandler
    public void click(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof Menu menu)) return;
        boolean previouslyCancelled = event.isCancelled();
        event.setCancelled(true);
        if (previouslyCancelled) return;
        Runnable selected = menu.buttons.get(event.getRawSlot());
        if (menu.pick != null && event.getClickedInventory() == event.getView().getBottomInventory()) {
            ItemStack source = event.getCurrentItem();
            if (source == null || source.getType().isAir()) return;
            if (event.getClick() == ClickType.RIGHT && event.getCursor().getType().isAir()
                    && !source.hasItemMeta()) {
                event.setCancelled(false);
                return;
            }
            ItemStack material = source.clone();
            selected = () -> menu.pick.accept(material);
        }
        if (menu.pick != null && event.getClickedInventory() == top && !event.getCursor().getType().isAir()) {
            ItemStack material = event.getCursor().clone();
            selected = () -> menu.pick.accept(material);
        }
        Runnable action = selected;
        if (action == null || !(event.getWhoClicked() instanceof Player player)) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline() && player.hasPermission(ADMIN)
                    && player.getOpenInventory().getTopInventory().getHolder() == menu) action.run();
        });
    }

    @EventHandler
    public void drag(InventoryDragEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Menu m)) return;
        if (event.isCancelled()) return;
        event.setCancelled(true);
        if (m.pick == null
                || event.getRawSlots().stream().noneMatch(i -> i < m.inventory.getSize())
                || !(event.getWhoClicked() instanceof Player p)) return;
        ItemStack material = event.getOldCursor().clone();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline() && p.hasPermission(ADMIN) && p.getOpenInventory().getTopInventory().getHolder() == m)
                m.pick.accept(material);
        });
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

    private void confirm(Player p, String title, String args) {
        Menu menu = new Menu("Konfirmasi");
        menu.button(21, Material.LIME_CONCRETE, title, () -> run(p, args));
        menu.button(23, Material.RED_CONCRETE, "Batal", () -> open(p));
        p.openInventory(menu.inventory);
    }

    public void open(Player p) {
        if (!p.hasPermission(ADMIN)) return;
        selecting.remove(p.getUniqueId());
        Menu home = new Menu("Vephilim • Shop Manager");
        home.button(19, Material.EMERALD, "Buy Shop Manager", () -> shops(p, 0, 1));
        home.button(22, Material.CHEST, "Semua kategori • buat dan kelola", () -> shops(p, 0, 0));
        home.button(25, Material.HOPPER, "Sell Shop Manager", () -> shops(p, 0, 2));
        home.button(40, Material.MAP, "Multi NPC • klik lalu pilih Citizens", () -> choose(p, "@multi"));
        home.button(38, Material.COMPASS, "Bind NPC Pengepul • " + plugin.collectorId(), () -> choose(p, "@collector"));
        home.button(42, Material.SHEARS, "Lepas Pengepul", () -> confirm(p, "Lepas Pengepul", "collector -1"));
        p.openInventory(home.inventory);
    }

    private void choose(Player p, String id) {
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

    }

    private void shops(Player p, int page, int side) {
        var config = YamlConfiguration.loadConfiguration(new java.io.File(plugin.getDataFolder(), "gui/admin.yml"));
        Menu menu = new Menu(config.getString("title", "Shop Manager") + " • " + (page + 1));
        List<String> ids = plugin.runtimeShopIds().stream().filter(id -> {
            Shop s = plugin.findRuntimeShop(id).orElseThrow();
            return side == 0 || s.listings().isEmpty() || (side == 1 ? s.buys() : s.sells());
        }).toList();
        for (int i = page * 45; i < Math.min(ids.size(), page * 45 + 45); i++) {
            String id = ids.get(i);
            Shop entry = plugin.findRuntimeShop(id).orElseThrow();
            menu.button(i % 45, ShopStyle.visual(entry.style().icon(), entry.enabled() ? Material.CHEST : Material.BARREL),
                    id + " • " + (entry.enabled() ? "Aktif" : "Nonaktif") + (side == 2 || !entry.buys() ? " • Pengepul " + plugin.collectorId() : " • NPC " + entry.npcId()),
                    () -> shop(p, id, 0, side));
        }
        if (page > 0) menu.button(45, Material.ARROW, "Sebelumnya", () -> shops(p, page - 1, side));
        if (ids.size() > (page + 1) * 45)
            menu.button(53, Material.ARROW, "Berikutnya", () -> shops(p, page + 1, side));
        toolbar(menu, config, "create", 46, Material.EMERALD, "Buat shop",
                () -> keyboard(p, "ID shop", "", "abcdefghijklmnopqrstuvwxyz0123456789_-", 48,
                        id -> confirm(p, "Buat " + id, "shop create " + id), () -> open(p)));
        toolbar(menu, config, "npcs", 47, Material.COMPASS, "NPC Manager", () -> npcs(p, null, 0));
        toolbar(menu, config, "doctor", 48, Material.COMPARATOR, "Diagnostik", () -> run(p, "doctor"));
        toolbar(menu, config, "status", 49, Material.BOOK, "Status", () -> run(p, "status"));
        toolbar(menu, config, "backup", 50, Material.ENDER_CHEST, "Backup", () -> run(p, "backup"));
        toolbar(menu, config, "reload", 51, Material.CLOCK, "Reload", () -> run(p, "reload"));
        toolbar(menu, config, "hard", 52, Material.BLAZE_POWDER, "Hard reload",
                () -> confirm(p, "Hard reload", "reload hard"));
        Material decor = Material.matchMaterial(config.getString("decoration", "GRAY_STAINED_GLASS_PANE"));
        if (decor != null && decor.isItem() && !decor.isAir()) {
            for (int i = 45; i < 54; i++) if (!menu.buttons.containsKey(i)) menu.button(i, decor, " ", () -> {});
        }
        p.openInventory(menu.inventory);
    }

    private void shop(Player p, String id, int page) { shop(p, id, page, 0); }

    private void shop(Player p, String id, int page, int side) {
        Shop shop = plugin.findRuntimeShop(id).orElseThrow();
        Menu menu = new Menu("Shop • " + id);
        List<ShopListing> items = shop.listings().values().stream()
                .filter(i -> side == 0 || (side == 1 ? i.mode().canBuy() : i.mode().canSell())).toList();
        for (int i = page * 45; i < Math.min(items.size(), page * 45 + 45); i++) {
            ShopListing item = items.get(i);
            menu.button(i % 45, item.template(), item.id() + " • " + item.mode(), () -> edit(p, id, item));
        }
        if (page > 0) menu.button(45, Material.ARROW, "Sebelumnya", () -> shop(p, id, page - 1, side));
        if (items.size() > (page + 1) * 45)
            menu.button(53, Material.ARROW, "Berikutnya", () -> shop(p, id, page + 1, side));
        if (side != 2 && (shop.buys() || shop.listings().isEmpty())) {
            menu.button(46, Material.COMPASS, "Bind NPC BUY • " + shop.npcId(), () -> choose(p, id));
            menu.button(47, Material.SHEARS, "Lepas NPC BUY", () -> confirm(p, "Lepas " + id, "shop bind " + id + " -1"));
        } else menu.button(46, Material.COMPASS, "Pengepul semua kategori • " + plugin.collectorId(),
                () -> choose(p, "@collector"));
        String toggle = shop.enabled() ? "disable" : "enable";
        menu.button(48, Material.LEVER, toggle, () -> confirm(p, toggle + " " + id, "shop " + toggle + " " + id));
        menu.button(49, Material.OAK_DOOR, "Kembali", () -> open(p));
        menu.button(50, Material.WRITABLE_BOOK, "Tambah dari inventory", () -> pick(p, shop, side == 2 || (!shop.buys() && shop.sells())));
        menu.button(51, Material.COMPARATOR, "Pengaturan toko", () -> settings(p, shop));
        menu.button(52, Material.SPYGLASS, "Preview • ESC untuk keluar", () -> preview(p, shop));
        p.openInventory(menu.inventory);
    }

    private void toolbar(Menu menu, YamlConfiguration config, String key, int slot, Material icon,
                         String label, Runnable action) {
        String path = "buttons." + key + ".";
        int target = config.getInt(path + "slot", slot);
        if (target < 46 || target > 52 || menu.buttons.containsKey(target)) {
            target = 46;
            while (menu.buttons.containsKey(target)) target++;
        }
        Material type = Material.matchMaterial(config.getString(path + "icon", icon.name()));
        menu.button(target, type == null || !type.isItem() || type.isAir() ? icon : type,
                config.getString(path + "label", label), action);
    }

    private void settings(Player p, Shop s) {
        String id = s.id();
        Menu m = new Menu("Pengaturan • " + id);
        m.button(19, Material.NAME_TAG, "Nama toko", () ->
                keyboard(p, "Nama", "", "abcdefghijklmnopqrstuvwxyz0123456789_- ", 40,
                        name -> confirm(p, name, "shop name " + id + " " + name), () -> settings(p, s)));
        if (s.buys() || s.listings().isEmpty())
            m.button(21, Material.COMPASS, "Pilih NPC BUY", () -> npcs(p, id, 0));
        else m.button(21, Material.COMPASS, "Bind Pengepul seluruh toko", () -> choose(p, "@collector"));
        m.button(20, Material.CLOCK, "Jam dan kuota • " + s.hours().label(), () -> hours(p, s));
        m.button(22, Material.PAINTING, "Tampilan toko", () -> style(p, s));
        m.button(23, Material.PAPER, "Detail dan stok", () -> run(p, "shop info " + id));
        m.button(25, Material.BARRIER, "Hapus toko", () -> confirm(p, "Hapus " + id, "shop delete " + id + " CONFIRM"));
        for (int row = 1; row <= 6; row++) {
            int size = row * 9;
            m.button(28 + row, size == s.size() ? Material.LIME_DYE : Material.GRAY_DYE,
                    size + " slot", () -> confirm(p, "Ubah ke " + size, "shop size " + id + " " + size));
        }
        m.button(49, Material.ARROW, "Kembali", () -> shop(p, id, 0));
        p.openInventory(m.inventory);
    }

    private void npcs(Player p, String target, int page) {
        List<NPC> entries = new ArrayList<>();
        CitizensAPI.getNPCRegistry().forEach(entries::add);
        entries.sort(Comparator.comparingInt(NPC::getId));
        Map<Integer,List<String>> linked = new HashMap<>();
        plugin.npcRoutes().forEach((npc, route) -> linked.put(npc, List.copyOf(route.entries().keySet())));
        Menu m = new Menu(target == null ? "Daftar NPC • " + (page + 1) : "Bind • " + target);
        for (int i = page * 45; i < Math.min(entries.size(), page * 45 + 45); i++) {
            NPC npc = entries.get(i);
            List<String> ids = linked.getOrDefault(npc.getId(), List.of());
            if (plugin.npcRoutes().containsKey(npc.getId()) && plugin.npcRoutes().get(npc.getId()).selling()) {
                m.button(i % 45, Material.HOPPER, "#" + npc.getId() + " • Pengepul", () -> routes(p, new Layout(npc.getId()), 0));
                continue;
            }
            String title = "#" + npc.getId() + " " + npc.getName() + " • " + (ids.isEmpty() ? "Bebas" : String.join(", ", ids));
            m.button(i % 45, ids.isEmpty() ? Material.PLAYER_HEAD : Material.EMERALD, title, () -> {
                if (target != null) confirm(p, target + " → " + title, "shop bind " + target + " " + npc.getId());
                else routes(p, new Layout(npc.getId()), 0);
            });
        }
        if (page > 0) m.button(45, Material.ARROW, "Sebelumnya", () -> npcs(p, target, page - 1));
        if (entries.size() > page * 45 + 45) m.button(53, Material.ARROW, "Berikutnya", () -> npcs(p, target, page + 1));
        m.button(49, Material.OAK_DOOR, "Kembali", () -> {
            if (target == null) open(p); else settings(p, plugin.findRuntimeShop(target).orElseThrow());
        });
        p.openInventory(m.inventory);
    }

    private void style(Player p, Shop s) {
        Menu m = new Menu("Tampilan • " + s.id());
        String cmd = "shop style " + s.id() + " ";
        int i = 10;
        for (String theme : List.of("none", "ocean", "amber")) {
            m.button(i++, theme.equals(s.style().theme()) ? Material.LIME_DYE : Material.PAINTING,
                    "Tema • " + theme, () -> confirm(p, "Tema " + theme, cmd + "theme " + theme));
        }
        i = 14;
        for (String pattern : List.of("border", "bottom", "empty")) {
            m.button(i++, pattern.equals(s.style().pattern()) ? Material.LIME_DYE : Material.GLASS,
                    "Pola • " + pattern, () -> confirm(p, "Pola " + pattern, cmd + "pattern " + pattern));
        }
        m.button(28, Material.ITEM_FRAME, "Ikon • " + s.style().icon(), () -> visual(p, s, "icon"));
        m.button(30, Material.CHEST, "Reset ikon", () -> run(p, cmd + "icon AUTO"));
        m.button(32, Material.BLUE_STAINED_GLASS_PANE, "Dekorasi • " + s.style().decoration(),
                () -> visual(p, s, "decoration"));
        m.button(34, Material.BARRIER, "Hapus dekorasi", () -> run(p, cmd + "decoration NONE"));
        m.button(40, Material.SPYGLASS, "Preview", () -> preview(p, s));
        m.button(49, Material.ARROW, "Kembali", () -> settings(p, s));
        p.openInventory(m.inventory);
    }

    private void visual(Player p, Shop s, String key) {
        Menu m = new Menu("Pilih ikon vanilla / ItemsAdder");
        m.pick = stack -> {
            try {
                ItemSource source = ItemSource.capture(stack);
                if (!source.data().isEmpty() && source.ia().isEmpty()) {
                    p.sendMessage("Ikon harus material polos atau item ItemsAdder.");
                    return;
                }
                String id = source.ia().isEmpty() ? stack.getType().name() : source.ia();
                confirm(p, key + " • " + id, "shop style " + s.id() + " " + key + " " + id);
            } catch (RuntimeException ex) {
                p.sendMessage("Ikon tidak valid.");
            }
        };
        m.button(49, Material.ARROW, "Kembali", () -> style(p, s));
        p.openInventory(m.inventory);
    }

    private void preview(Player p, Shop shop) {
        Menu m = new Menu(shop.size(), shop.style().title(shop));
        plugin.preview(p, shop, m.inventory);
        p.openInventory(m.inventory);
    }

    private void keyboard(Player p, String title, String value, String keys, int max,
                          Consumer<String> accept, Runnable back) {
        Menu m = new Menu(title + " • " + value);
        for (int i = 0; i < keys.length(); i++) {
            char key = keys.charAt(i);
            m.button(i, Material.PAPER, key == ' ' ? "Spasi" : String.valueOf(key), () -> {
                if (value.length() < max && !(key == '.' && value.contains(".")))
                    keyboard(p, title, value + key, keys, max, accept, back);
            });
        }
        if (keys.contains(" ")) m.button(42, Material.FEATHER, "Aa", () ->
                keyboard(p, title, value, Character.isLowerCase(keys.charAt(0))
                        ? keys.toUpperCase(Locale.ROOT) : keys.toLowerCase(Locale.ROOT), max, accept, back));
        m.button(45, Material.ARROW, "Kembali", back);
        m.button(48, Material.RED_DYE, "Hapus satu", () ->
                keyboard(p, title, value.substring(0, Math.max(0, value.length()-1)), keys, max, accept, back));
        m.button(49, Material.BOOK, "Input • " + value, () -> {});
        m.button(53, Material.LIME_DYE, "Lanjut", () -> {
            if (!value.isBlank() && !value.equals(".")) accept.accept(value.trim());
        });
        p.openInventory(m.inventory);
    }

    private void number(Player p, String title, BigDecimal value, BigDecimal limit, boolean decimal,
                        Consumer<BigDecimal> save, Runnable back) {
        Menu m = new Menu(title + " • " + value.toPlainString());
        int[] delta = {-100, -10, -1, 1, 10, 100};
        for (int i = 0; i < delta.length; i++) {
            int step = delta[i];
            m.button(i < 3 ? i + 19 : i + 20, step < 0 ? Material.RED_DYE : Material.LIME_DYE,
                    (step > 0 ? "+" : "") + step, () ->
                            number(p, title, EditorValues.adjust(value, step, limit), limit, decimal, save, back));
        }
        m.button(22, Material.GOLD_INGOT, title + " • " + value.toPlainString(), () -> {});
        m.button(30, Material.WRITABLE_BOOK, "Angka khusus", () ->
                keyboard(p, title, "", decimal ? "1234567890." : "1234567890", 16, raw -> {
                    BigDecimal custom = new BigDecimal(raw);
                    if (custom.compareTo(limit) > 0) p.sendMessage("Maksimum " + limit);
                    else number(p, title, custom, limit, decimal, save, back);
                }, () -> number(p, title, value, limit, decimal, save, back)));
        m.button(32, Material.EMERALD, "Simpan " + value.toPlainString(), () -> save.accept(value));
        m.button(49, Material.ARROW, "Batal", back);
        p.openInventory(m.inventory);
    }

    private static final BigDecimal MAX = BigDecimal.valueOf(Integer.MAX_VALUE);

    private void pick(Player p, Shop shop, boolean selling) {
        Menu m = new Menu("Klik item di inventory bawah");
        m.button(22, Material.HOPPER, "Klik untuk menyalin satu item beserta metadata", () -> {});
        m.pick = stack -> {
            Material material = stack.getType();
            if (!material.isItem() || material.isAir()) return;
            ItemSource source;
            try {
                source = ItemSource.capture(stack);
            } catch (RuntimeException ex) {
                p.sendMessage("Item tidak bisa disalin. Cek metadata dan template ItemsAdder.");
                return;
            }
            String listing = EditorValues.listingId(material.name(), shop.listings().keySet());
            slots(p, shop, slot -> {
                Draft draft = new Draft(shop, material, listing, slot, source);
                if (selling) {
                    draft.mode = "SELL";
                    draft.buy = BigDecimal.ZERO;
                    draft.sell = BigDecimal.ONE;
                }
                draft(p, draft);
            }, () -> pick(p, shop, selling));
        };
        m.button(49, Material.ARROW, "Kembali", () -> shop(p, shop.id(), 0));
        p.openInventory(m.inventory);
    }

    private void slots(Player p, Shop shop, Consumer<Integer> accept, Runnable back) {
        Menu m = new Menu(shop.size(), Component.text("Pilih slot kosong • klik item untuk batal"));
        for (int i = 0; i < shop.size(); i++) {
            int slot = i;
            ShopListing existing = shop.listingBySlot(i);
            if (existing != null) m.button(i, existing.template(), existing.id() + " • Terisi", back);
            else m.button(i, Material.LIGHT_BLUE_STAINED_GLASS_PANE, "Slot " + i, () -> accept.accept(slot));
        }
        p.openInventory(m.inventory);
    }

    private static final class Draft {
        final Shop shop;
        final Material type;
        final int slot;
        String id;
        String mode = "BUY";
        BigDecimal buy = BigDecimal.ONE, sell = BigDecimal.ZERO;
        int initial = 0, max = 64;

        final ItemSource source;
        Draft(Shop shop, Material type, String id, int slot, ItemSource source) {
            this.source = source;
            this.shop = shop;
            this.type = type;
            this.id = id;
            this.slot = slot;
        }
    }

    private void draft(Player p, Draft d) {
        Menu m = new Menu("Item baru • slot " + d.slot);
        Runnable back = () -> draft(p, d);
        m.button(13, d.source.resolve(d.type), d.id + " • Ubah ID", () ->
                keyboard(p, "ID", "", "abcdefghijklmnopqrstuvwxyz0123456789_-", 48,
                        id -> { d.id = id; back.run(); }, back));
        m.button(19, Material.LEVER, "Mode • " + d.mode, () -> {
            d.mode = switch (d.mode) { case "BUY" -> "SELL"; case "SELL" -> "BUY_SELL"; default -> "BUY"; };
            back.run();
        });
        m.button(20, Material.GOLD_INGOT, "BUY • " + d.buy, () ->
                number(p, "BUY", d.buy, MAX, true, n -> { d.buy = n; back.run(); }, back));
        m.button(21, Material.IRON_INGOT, "SELL • " + d.sell, () ->
                number(p, "SELL", d.sell, MAX, true, n -> { d.sell = n; back.run(); }, back));
        m.button(23, Material.BARREL, "Awal • " + d.initial, () ->
                number(p, "Awal", BigDecimal.valueOf(d.initial), BigDecimal.valueOf(d.max), false,
                        n -> { d.initial = n.intValueExact(); back.run(); }, back));
        m.button(24, Material.CHEST, "Maks • " + d.max, () ->
                number(p, "Maks", BigDecimal.valueOf(d.max), MAX, false,
                        n -> { d.max = n.intValueExact(); back.run(); }, back));
        m.button(40, Material.EMERALD, "Simpan item", () -> {
            if (d.initial > d.max || d.shop.listings().containsKey(d.id)) {
                p.sendMessage("Cek ID duplikat atau stok awal melebihi batas.");
                return;
            }
            if (!EditorValues.validPrice(d.mode, d.buy, d.sell)) {
                p.sendMessage("Harga aktif wajib positif. Pada BUY_SELL harga BUY harus ≥ SELL.");
                return;
            }
            saving.put(p.getUniqueId(), d.source);
            try {
                run(p, "shop additem " + d.shop.id() + " " + d.id + " " + d.type.name() + " " + d.slot
                    + " " + d.mode + " " + d.buy.toPlainString() + " " + d.sell.toPlainString()
                    + " " + d.initial + " " + d.max + " from-menu");
            } finally {
                saving.remove(p.getUniqueId());
            }
        });
        m.button(49, Material.ARROW, "Batal", () -> shop(p, d.shop.id(), 0));
        p.openInventory(m.inventory);
    }

    private void edit(Player p, String shop, ShopListing item) {
        Menu m = new Menu("Item • " + item.id());
        String key = shop + " " + item.id();
        Runnable back = () -> edit(p, shop, item);
        int stock = plugin.currentStock(shop, item.id());
        BigDecimal buy = BigDecimal.valueOf(item.buyPrice()), sell = BigDecimal.valueOf(item.sellPrice());
        m.button(13, item.template(), item.id() + " • " + item.mode(), () -> {});
        for (boolean buying : new boolean[]{true, false}) {
            String side = buying ? "buy" : "sell";
            BigDecimal price = buying ? buy : sell;
            m.button(buying ? 19 : 20, buying ? Material.GOLD_INGOT : Material.IRON_INGOT,
                    side + " • " + price, () -> number(p, side, price, MAX.max(price), true, n -> {
                        if (!EditorValues.validPrice(item.mode().name(), buying ? n : buy, buying ? sell : n)) {
                            p.sendMessage("Harga aktif harus positif dan BUY ≥ SELL pada mode dua arah.");
                            return;
                        }
                        run(p, "shop price " + key + " " + side + " " + n.toPlainString());
                    }, back));
        }
        m.button(22, Material.BARREL, "Stok • " + stock, () ->
                number(p, "Stok", BigDecimal.valueOf(stock), BigDecimal.valueOf(item.maxStock()), false, n -> {
                    if (stock != plugin.currentStock(shop, item.id())) {
                        p.sendMessage("Stok berubah. Periksa ulang sebelum menyimpan.");
                        back.run();
                    } else run(p, "shop stock " + key + " set " + n.toPlainString());
                }, back));
        m.button(23, Material.CHEST, "Maks • " + item.maxStock(), () ->
                number(p, "Maks", BigDecimal.valueOf(item.maxStock()), MAX, false, n -> {
                    if (n.intValueExact() < Math.max(item.initialStock(), plugin.currentStock(shop, item.id())))
                        p.sendMessage("Batas di bawah stok awal atau stok saat ini.");
                    else run(p, "shop maxstock " + key + " " + n);
                }, back));
        m.button(24, Material.BUNDLE, "Awal • " + item.initialStock(), () ->
                number(p, "Awal", BigDecimal.valueOf(item.initialStock()), BigDecimal.valueOf(item.maxStock()),
                        false, n -> run(p, "shop initialstock " + key + " " + n), back));
        int index = 28;
        for (String mode : List.of("BUY", "SELL", "BUY_SELL")) {
            m.button(index++, item.mode().name().equals(mode) ? Material.LIME_DYE : Material.GRAY_DYE, mode, () -> {
                if (!EditorValues.validPrice(mode, buy, sell)) p.sendMessage("Atur harga aktif terlebih dahulu.");
                else confirm(p, mode, "shop mode " + key + " " + mode);
            });
        }
        m.button(32, Material.HOPPER, "Pindah slot • " + item.slot(), () ->
                slots(p, plugin.findRuntimeShop(shop).orElseThrow(),
                        slot -> confirm(p, "Slot " + slot, "shop slot " + key + " " + slot), back));
        m.button(38, Material.CLOCK, "Restock dan stok tanpa batas", () -> supply(p, shop, item));
        m.button(42, Material.GOLD_BLOCK, "Harga dinamis", () -> pricing(p, shop, item));
        m.button(34, Material.BARRIER, "Hapus", () -> confirm(p, "Hapus " + key, "shop removeitem " + key + " CONFIRM"));
        m.button(49, Material.ARROW, "Kembali", () -> shop(p, shop, 0));
        p.openInventory(m.inventory);
    }

    private void apply(Player p, String title,
                       java.util.function.Supplier<id.cdr.vephilimeconomy.admin.ShopAdminService.Result> action) {
        Menu m = new Menu("Konfirmasi perubahan");
        m.button(21, Material.LIME_CONCRETE, title, () -> {
            p.closeInventory();
            if (!p.hasPermission(ADMIN)) return;
            var result = action.get();
            p.sendMessage((result.success() ? "§a" : "§c") + result.message());
        });
        m.button(23, Material.RED_CONCRETE, "Batal", () -> open(p));
        p.openInventory(m.inventory);
    }

    private void rule(Player p, String shop, String listing, String key, int value) {
        String display = key.endsWith("-minute") ? java.time.LocalTime.ofSecondOfDay(value * 60L) + " WIB"
                : String.valueOf(value);
        apply(p, shop + " • " + key + " = " + display,
                () -> plugin.shopAdminService().rules(p.getName(), shop, listing, key, value));
    }

    private void hours(Player p, Shop shop) {
        Menu m = new Menu("Jam • " + shop.hours().label());
        Runnable back = () -> hours(p, shop);
        for (boolean start : new boolean[]{true, false}) {
            int minute = start ? shop.hours().start() : shop.hours().end();
            String title = start ? "Buka" : "Tutup";
            m.button(start ? 20 : 22, start ? Material.SUNFLOWER : Material.CLOCK,
                    title + " • " + java.time.LocalTime.ofSecondOfDay(60L * minute) + " WIB",
                    () -> keyboard(p, title + " HHMM", "", "0123456789", 4, raw -> {
                        int n = Integer.parseInt(raw);
                        if (raw.length() != 4 || n / 100 > 23 || n % 100 >= 60) {
                            p.sendMessage("Masukkan 4 digit, misalnya 0830.");
                            return;
                        }
                        rule(p, shop.id(), null, start ? "open-minute" : "close-minute", n / 100 * 60 + n % 100);
                    }, back));
        }
        int limit = shop.hours().dailyLimit();
        m.button(24, Material.PAPER, "Item per pemain/hari • " + limit + " (0 = bebas)",
                () -> number(p, "Kuota", BigDecimal.valueOf(limit), MAX, false,
                        n -> rule(p, shop.id(), null, "daily-limit", n.intValueExact()), back));
        m.button(31, Material.BOOK, "Jam buka sama dengan jam tutup = 24 jam", () -> {});
        m.button(49, Material.ARROW, "Kembali", () -> settings(p, shop));
        p.openInventory(m.inventory);
    }

    private void supply(Player p, String shop, ShopListing item) {
        var current = item.supply();
        Runnable back = () -> supply(p, shop, item);
        Menu m = new Menu("Pasokan • " + item.id());
        m.button(20, Material.BEACON, current.unlimited() ? "Kembali ke stok terbatas" : "Tanpa batas BUY dan SELL",
                () -> rule(p, shop, item.id(), "unlimited", current.unlimited() ? 0 : 1));
        m.button(22, Material.CLOCK, "Interval menit • " + current.minutes() + " (0 = mati)",
                () -> number(p, "Menit", BigDecimal.valueOf(current.minutes()), BigDecimal.valueOf(525600),
                        false, n -> rule(p, shop, item.id(), "restock-minutes", n.intValueExact()), back));
        m.button(24, Material.HOPPER, "Tambah • " + current.amount() + " (0 = isi penuh)",
                () -> number(p, "Jumlah", BigDecimal.valueOf(current.amount()), MAX, false,
                        n -> rule(p, shop, item.id(), "restock-amount", n.intValueExact()), back));
        m.button(49, Material.ARROW, "Kembali", () -> edit(p, shop, item));
        p.openInventory(m.inventory);
    }

    private void pricing(Player p, String shop, ShopListing item) {
        String raw;
        var config = new YamlConfiguration();
        try {
            raw = java.nio.file.Files.readString(plugin.getDataFolder().toPath().resolve("settings/pricing.yml"));
            config.loadFromString(raw);
        } catch (Exception ex) {
            p.sendMessage("Gagal membuka pricing.yml: " + ex.getMessage());
            return;
        }
        String path = "shops." + shop + "." + item.id() + ".";
        Menu m = new Menu("Harga dinamis • " + item.id());
        for (boolean global : new boolean[]{true, false}) {
            boolean active = config.getBoolean(global ? "enabled" : path + "enabled", false);
            String label = global ? "SEMUA TOKO" : item.id();
            m.button(global ? 12 : 14, active ? Material.LIME_DYE : Material.GRAY_DYE,
                    label + (active ? " • ON" : " • OFF"), () ->
                            apply(p, (active ? "Matikan " : "Aktifkan ") + label, () ->
                                plugin.shopAdminService().pricing(p.getName(), shop, item.id(),
                                        global ? "global" : "enabled", active ? 0 : 1, raw)));
        }
        String[] keys = {"target-stock-ratio", "sensitivity", "min-multiplier", "max-multiplier"};
        double[] defaults = {0.5, 0.5, 0.75, 1.5};
        for (int i = 0; i < keys.length; i++) {
            String key = keys[i];
            var value = BigDecimal.valueOf(config.getDouble(path + key, defaults[i]));
            var max = BigDecimal.valueOf(i == 0 ? 0.95 : i == 1 ? 5 : 10);
            m.button(28 + i * 2, Material.GOLD_INGOT, key + " • " + value,
                    () -> number(p, key, value, max, true, n -> apply(p, key + " = " + n, () ->
                        plugin.shopAdminService().pricing(p.getName(), shop, item.id(), key, n.doubleValue(), raw)),
                        () -> pricing(p, shop, item)));
        }
        m.button(49, Material.ARROW, "Kembali", () -> edit(p, shop, item));
        p.openInventory(m.inventory);
    }

    private final class Layout {
        final int npc;
        final NpcRoute before;
        boolean sell;
        int size = 27;
        String title;
        final Map<String,NpcRoute.Entry> entries = new LinkedHashMap<>();
        Layout(int npc) {
            this.npc = npc;
            before = plugin.npcRoutes().get(npc);
            title = "Pedagang #" + npc;
            if (before == null) return;
            sell = before.selling();
            size = before.size();
            title = before.title().isBlank() ? "Pengepul" : before.title();
            before.entries().forEach((id, entry) -> entries.put(id, entry.slot() < 0
                    ? new NpcRoute.Entry(entries.size(), entry.icon()) : entry));
        }
    }

    private void routes(Player p, Layout d, int page) {
        Menu m = new Menu("NPC #" + d.npc + " • " + (d.sell ? "SELL" : "BUY") + " • " + d.entries.size());
        List<String> ids = plugin.runtimeShopIds().stream().filter(id -> {
            var shop = plugin.findRuntimeShop(id).orElseThrow();
            return d.entries.containsKey(id) || (d.sell ? shop.sells() : shop.buys());
        }).toList();
        for (int i = page * 45; i < Math.min(ids.size(), page * 45 + 45); i++) {
            String id = ids.get(i);
            var entry = d.entries.get(id);
            m.button(i % 45, entry == null ? Material.PAPER : Material.LIME_DYE,
                    id + (entry == null ? " • Tambah" : " • Slot " + entry.slot() + " • Edit"),
                    () -> routeItem(p, d, id, page));
        }
        if (page > 0) m.button(45, Material.ARROW, "Sebelumnya", () -> routes(p, d, page - 1));
        if (ids.size() > page * 45 + 45) m.button(53, Material.ARROW, "Berikutnya", () -> routes(p, d, page + 1));
        m.button(46, Material.LEVER, "Ganti BUY/SELL saat daftar kosong", () -> {
            if (!d.entries.isEmpty()) { p.sendMessage("Kosongkan pilihan terlebih dahulu."); return; }
            d.sell = !d.sell;
            routes(p, d, 0);
        });
        m.button(47, Material.CHEST, "Ukuran • " + d.size, () -> {
            d.size = d.size == 54 ? 9 : d.size + 9;
            routes(p, d, page);
        });
        m.button(48, Material.NAME_TAG, "Nama • " + d.title, () ->
            keyboard(p, "Nama NPC", "", "abcdefghijklmnopqrstuvwxyz0123456789_- ", 40,
                    title -> { d.title = title; routes(p, d, page); }, () -> routes(p, d, page)));
        m.button(49, Material.OAK_DOOR, "Batal", () -> open(p));
        m.button(50, Material.EMERALD, "Simpan daftar khusus NPC #" + d.npc, () -> {
            if (d.entries.isEmpty() || d.entries.values().stream().anyMatch(e -> e.slot() >= d.size)
                    || d.entries.size() > d.size - (d.sell ? 2 : 0)) {
                p.sendMessage("Periksa kategori dan slot. SELL perlu 2 slot kosong.");
                return;
            }
            apply(p, "Simpan " + d.entries.size() + " kategori", () -> plugin.shopAdminService()
                    .saveNpc(p.getName(), d.npc, d.sell, d.title, d.size, d.entries, false));
        });
        if (d.before != null && d.before.file() != null)
            m.button(51, Material.BARRIER, "Hapus file khusus • kembali ke binding lama", () ->
                apply(p, "Reset #" + d.npc, () -> plugin.shopAdminService()
                        .saveNpc(p.getName(), d.npc, d.sell, d.title, d.size, d.entries, true)));
        m.button(52, Material.BOOK, "Hijau = terpilih • klik untuk mengatur", () -> {});
        p.openInventory(m.inventory);
    }

    private void routeItem(Player p, Layout d, String id, int page) {
        Menu m = new Menu("Kategori • " + id);
        var current = d.entries.get(id);
        m.button(20, Material.HOPPER, "Pilih slot", () -> {
            Menu slots = new Menu(d.size, Component.text("Pilih posisi " + id));
            for (int i = 0; i < d.size; i++) {
                int slot = i;
                String used = d.entries.entrySet().stream().filter(e -> e.getValue().slot() == slot)
                        .map(Map.Entry::getKey).findFirst().orElse(null);
                if (used != null && !used.equals(id)) slots.button(i, Material.GRAY_DYE, used, () -> {});
                else slots.button(i, Material.LIGHT_BLUE_STAINED_GLASS_PANE, "Slot " + i, () -> {
                    d.entries.put(id, new NpcRoute.Entry(slot, current == null ? "AUTO" : current.icon()));
                    routes(p, d, page);
                });
            }
            p.openInventory(slots.inventory);
        });
        if (current != null) {
            m.button(22, Material.ITEM_FRAME, "Ubah ikon • " + current.icon(), () -> {
                Menu icons = new Menu("Klik item ikon di inventory");
                icons.pick = stack -> {
                    try {
                        var source = ItemSource.capture(stack);
                        String icon = source.ia().isEmpty() ? stack.getType().name() : source.ia();
                        d.entries.put(id, new NpcRoute.Entry(current.slot(), icon));
                        routes(p, d, page);
                    } catch (RuntimeException ex) { p.sendMessage("Ikon tidak tersedia."); }
                };
                icons.button(49, Material.ARROW, "Kembali", () -> routeItem(p, d, id, page));
                p.openInventory(icons.inventory);
            });
            m.button(24, Material.RED_DYE, "Lepas dari daftar", () -> {
                d.entries.remove(id);
                routes(p, d, 0);
            });
        }
        m.button(49, Material.ARROW, "Kembali", () -> routes(p, d, page));
        p.openInventory(m.inventory);
    }

    public boolean select(NPCRightClickEvent event) {
        Player p = event.getClicker();
        String id = selecting.remove(p.getUniqueId());
        if (id == null) return false;
        event.setCancelled(true);
        if (p.hasPermission(ADMIN)) {
            int npc = event.getNPC().getId();
            if (id.equals("@multi")) routes(p, new Layout(npc), 0);
            else if (id.equals("@collector")) confirm(p, "Pengepul → NPC #" + npc, "collector " + npc);
            else confirm(p, id + " → NPC #" + npc + " " + event.getNPC().getName(), "shop bind " + id + " " + npc);
        }
        return true;
    }
}
