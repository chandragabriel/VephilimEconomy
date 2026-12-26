package id.cdr.vephilimeconomy.gui;

import id.cdr.vephilimeconomy.shop.*;
import id.cdr.vephilimeconomy.transaction.*;
import id.cdr.vephilimeconomy.economy.EconomyBridge;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.time.Instant;
import java.util.*;
import java.util.function.BiPredicate;

final class CollectorMenu {
    private final JavaPlugin plugin;
    private final ShopRegistry registry;
    private final ShopGuiService gui;
    private final TransactionService trades;
    private final EconomyBridge economy;
    private final BiPredicate<Player,Integer> near;
    private final YamlConfiguration labels;

    CollectorMenu(JavaPlugin plugin, ShopRegistry registry, ShopGuiService gui,
                  TransactionService trades, EconomyBridge economy, BiPredicate<Player,Integer> near) {
        this.plugin = plugin;
        this.registry = registry;
        this.gui = gui;
        this.trades = trades;
        this.economy = economy;
        this.near = near;
        labels = YamlConfiguration.loadConfiguration(new java.io.File(plugin.getDataFolder(), "gui/sell-categories.yml"));
    }

    private ShopInventoryHolder menu(String title) {
        var holder = new ShopInventoryHolder("", true);
        holder.attach(Bukkit.createInventory(holder, 54, Component.text(title)));
        return holder;
    }

    private void button(ShopInventoryHolder h, int slot, ItemStack icon, String name, Runnable click) {
        ItemStack display = icon.clone();
        display.editMeta(meta -> meta.displayName(Component.text(name)));
        h.getInventory().setItem(slot, display);
        h.actions.put(slot, click);
    }

    private List<Shop> available() {
        Instant now = Instant.now();
        return registry.all().stream().filter(s -> s.enabled() && s.sells() && s.hours().open(now))
                .sorted(Comparator.comparing(Shop::id)).toList();
    }

    void categories(Player p, int page) {
        var shops = available();
        var h = menu(labels.getString("title", "Pengepul") + " • " + (page + 1));
        for (int i = page * 45; i < Math.min(shops.size(), page * 45 + 45); i++) {
            Shop shop = shops.get(i);
            ItemStack icon = ShopStyle.visual(shop.style().icon(), Material.CHEST);
            button(h, i % 45, icon, shop.id(), () -> {
                if (shop.hours().open(Instant.now())) gui.open(p, shop, true);
                else categories(p, 0);
            });
            var display = h.getInventory().getItem(i % 45);
            display.editMeta(meta -> meta.displayName(net.kyori.adventure.text.minimessage.MiniMessage
                    .miniMessage().deserialize(shop.displayName())));
        }
        if (shops.isEmpty()) button(h, 22, new ItemStack(Material.BARRIER), "Belum ada kategori buka", () -> {});
        if (page > 0) button(h, 45, new ItemStack(Material.ARROW), "Sebelumnya", () -> categories(p, page - 1));
        if (shops.size() > page * 45 + 45) button(h, 53, new ItemStack(Material.ARROW), "Berikutnya", () -> categories(p, page + 1));
        button(h, 48, new ItemStack(Material.HOPPER), labels.getString("selection", "Pilih barang"),
                () -> selection(p, new HashMap<>()));
        button(h, 50, new ItemStack(Material.EMERALD), labels.getString("sell-all", "Jual semua"),
                () -> preview(p, null, 0, null));
        p.openInventory(h.getInventory());
    }

    // Virtual selection only. No escrow, drops or inventory mutations before confirmation.
    private void selection(Player p, Map<Integer,ItemStack> chosen) {
        var h = menu("Klik barang di inventory bawah");
        h.select = slot -> {
            ItemStack stack = p.getInventory().getItem(slot);
            if (chosen.remove(slot) == null && stack != null && !stack.getType().isAir())
                chosen.put(slot, stack.clone());
            selection(p, chosen);
        };
        chosen.forEach((slot, item) -> button(h, slot, item, "Batalkan pilihan • slot " + slot, () -> {
            chosen.remove(slot);
            selection(p, chosen);
        }));
        button(h, 45, new ItemStack(Material.ARROW), "Kembali", () -> categories(p, 0));
        button(h, 49, new ItemStack(Material.PAPER), "Lihat estimasi", () -> preview(p, chosen, 0, null));
        p.openInventory(h.getInventory());
    }

    private record Offer(Shop shop, ShopListing item, ItemStack template, double price) {}
    private record Line(Offer offer, int amount, Set<Integer> slots) {}

    private List<Line> plan(Player p, Map<Integer,ItemStack> chosen) {
        var contents = p.getInventory().getStorageContents();
        int[] left = new int[contents.length];
        var types = EnumSet.noneOf(Material.class);
        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            if (item == null || item.getType().isAir() || (chosen != null && !item.equals(chosen.get(i)))) continue;
            left[i] = item.getAmount();
            types.add(item.getType());
        }
        var offers = new ArrayList<Offer>();
        for (Shop s : available()) for (ShopListing item : s.listings().values()) {
            if (!item.mode().canSell() || !types.contains(item.material()) || gui.capacity(s, item) <= 0) continue;
            ItemStack template = item.template();
            if (template == null) continue;
            double price = gui.offer(s, item);
            if (Double.isFinite(price) && price > 0) offers.add(new Offer(s, item, template, price));
        }
        offers.sort(Comparator.comparingDouble(Offer::price).reversed());
        Map<Shop,Integer> quotas = new HashMap<>();
        var lines = new ArrayList<Line>();
        for (Offer o : offers) {
            int quota = quotas.computeIfAbsent(o.shop, s -> gui.remaining(p, s));
            int cap = Math.min(quota, gui.capacity(o.shop, o.item));
            Set<Integer> slots = new LinkedHashSet<>();
            int amount = 0;
            for (int i = 0; i < contents.length && amount < cap; i++) {
                if (left[i] == 0 || !contents[i].isSimilar(o.template)) continue;
                int take = Math.min(left[i], cap - amount);
                slots.add(i);
                amount += take;
                left[i] -= take;
            }
            if (amount == 0) continue;
            quotas.put(o.shop, quota - amount);
            lines.add(new Line(o, amount, slots));
        }
        return lines;
    }

    private void preview(Player p, Map<Integer,ItemStack> chosen, int page, List<Line> previous) {
        var lines = previous == null ? plan(p, chosen) : previous;
        var h = menu("Estimasi • " + (page + 1));
        double total = lines.stream().mapToDouble(line -> line.amount * line.offer.price).sum();
        for (int i = page * 45; i < Math.min(lines.size(), page * 45 + 45); i++) {
            Line line = lines.get(i);
            Offer o = line.offer;
            button(h, i % 45, o.template, o.shop.id() + "/" + o.item.id() + " × " + line.amount
                    + " • " + economy.format(line.amount * o.price), () -> {});
        }
        if (page > 0) button(h, 45, new ItemStack(Material.ARROW), "Sebelumnya", () -> preview(p, chosen, page - 1, lines));
        if (lines.size() > page * 45 + 45) button(h, 53, new ItemStack(Material.ARROW), "Berikutnya", () -> preview(p, chosen, page + 1, lines));
        button(h, 47, new ItemStack(Material.RED_DYE), "Batal", () -> categories(p, 0));
        button(h, 51, new ItemStack(Material.BOOK), "Bertahap • transaksi selesai tetap berlaku saat ditutup", () -> {});
        if (!lines.isEmpty() && Double.isFinite(total))
            button(h, 49, new ItemStack(Material.LIME_DYE), labels.getString("confirm", "Jual") + " • "
                    + economy.format(total), () -> {
                h.busy = true;
                h.getInventory().clear();
                h.getInventory().setItem(49, new ItemStack(Material.CLOCK));
                p.sendMessage("Penjualan bertahap. Tetap di dekat NPC. Tutup menu untuk menghentikan sisa transaksi.");
                sell(p, h, new ArrayDeque<>(lines), 0);
            });
        else button(h, 22, new ItemStack(Material.BARRIER), "Tidak ada barang yang bisa dijual", () -> {});
        p.openInventory(h.getInventory());
    }

    private void sell(Player p, ShopInventoryHolder h, Deque<Line> queue, double paid) {
        if (!p.isOnline() || p.getOpenInventory().getTopInventory().getHolder() != h) return;
        Line line = queue.removeFirst();
        Offer o = line.offer;
        int count = Math.min(line.amount, trades.batchSize());
        if (near.test(p, registry.collector()) && o.shop.hours().open(Instant.now())
                && o.template.isSimilar(o.item.template())
                && gui.checkMarketChurn(p, o.shop, o.item, TransactionType.SELL).allowed()) {
            var result = trades.execute(p, o.shop, o.item, TransactionType.SELL, count, o.price, line.slots);
            if (result.success()) {
                gui.recordSuccessfulMarketTransaction(p, o.shop, o.item, TransactionType.SELL);
                double next = paid + result.total();
                p.sendMessage(o.item.id() + " × " + count + " • +" + economy.format(result.total()));
                if (count < line.amount) queue.addFirst(new Line(o, line.amount - count, line.slots));
                if (!queue.isEmpty()) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> sell(p, h, queue, next), trades.batchDelay());
                    return;
                }
                p.sendMessage("Total diterima " + economy.format(next));
                p.closeInventory();
                return;
            }
            p.sendMessage("Transaksi ditolak: " + result.failure());
        }
        p.sendMessage("Penjualan berhenti. Sudah diterima " + economy.format(paid) + ". Periksa ulang estimasi.");
        p.closeInventory();
    }
}
