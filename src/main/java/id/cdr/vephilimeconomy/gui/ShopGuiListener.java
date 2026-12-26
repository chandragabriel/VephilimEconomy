package id.cdr.vephilimeconomy.gui;

import id.cdr.vephilimeconomy.economy.EconomyBridge;
import id.cdr.vephilimeconomy.pricing.DynamicPricingService;
import id.cdr.vephilimeconomy.shop.Shop;
import id.cdr.vephilimeconomy.shop.ShopListing;
import id.cdr.vephilimeconomy.shop.ShopRegistry;
import id.cdr.vephilimeconomy.transaction.TransactionFailure;
import id.cdr.vephilimeconomy.transaction.TransactionResult;
import id.cdr.vephilimeconomy.transaction.TransactionService;
import id.cdr.vephilimeconomy.transaction.TransactionType;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.Locale;

public final class ShopGuiListener implements Listener {
    private final JavaPlugin plugin;
    private final ShopRegistry registry;
    private final ShopGuiService gui;
    private final TransactionService transactions;
    private final EconomyBridge economy;
    private final MiniMessage miniMessage = MiniMessage.miniMessage();
    private final int bulkAmount;
    private final double maxNpcDistanceSquared;

    public ShopGuiListener(JavaPlugin plugin, ShopRegistry registry, ShopGuiService gui,
                           TransactionService transactions, EconomyBridge economy,
                           int bulkAmount, double maxNpcDistance) {
        this.plugin = plugin;
        this.registry = registry;
        this.gui = gui;
        this.transactions = transactions;
        this.economy = economy;
        this.bulkAmount = Math.max(1, bulkAmount);
        double normalizedDistance = Math.max(1.0D, Math.min(32.0D, maxNpcDistance));
        this.maxNpcDistanceSquared = normalizedDistance * normalizedDistance;
        gui.collector(new CollectorMenu(plugin, registry, gui, transactions, economy, this::near));
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof ShopInventoryHolder holder)) {
            return;
        }

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        var route = registry.routes().get(holder.npcId);
        if (route == null || route.selling() != holder.selling) return;
        if (holder.shopId().isEmpty()) {
            if (holder.busy || !near(player, holder.npcId)) return;
            Runnable action = holder.actions.get(event.getRawSlot());
            if (holder.select != null && event.getClickedInventory() == event.getView().getBottomInventory()
                    && event.getSlot() >= 0 && event.getSlot() < 36) {
                int slot = event.getSlot();
                action = () -> holder.select.accept(slot);
            }
            Runnable chosen = action;
            if (chosen != null) plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (!holder.busy && player.isOnline() && player.getOpenInventory().getTopInventory().getHolder() == holder
                        && near(player, holder.npcId)) chosen.run();
            });
            return;
        }
        if (event.getClickedInventory() == null || event.getClickedInventory() != top) {
            return;
        }

        Shop shop = registry.findById(holder.shopId()).orElse(null);
        if (shop == null || !route.accepts(shop)) {
            player.closeInventory();
            return;
        }

        if (!near(player, holder.npcId)) {
            player.closeInventory();
            sendConfigured(player, "messages.too-far", "<red>Kamu terlalu jauh dari pedagang.</red>");
            return;
        }

        if (holder.back != null && (holder.actions.containsKey(event.getRawSlot()) || event.getClick() == ClickType.DROP)) {
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (player.isOnline() && player.getOpenInventory().getTopInventory().getHolder() == holder
                        && near(player, holder.npcId)) holder.back.run();
            });
            return;
        }
        ShopListing listing = shop.listingBySlot(event.getRawSlot());
        if (listing == null || !ShopGuiService.allowed(holder.selling, listing.mode())) {
            return;
        }

        TransactionType type;
        int amount;
        ClickType click = event.getClick();
        if (click == ClickType.LEFT) {
            type = TransactionType.BUY;
            amount = 1;
        } else if (click == ClickType.SHIFT_LEFT) {
            type = TransactionType.BUY;
            amount = bulkAmount;
        } else if (click == ClickType.RIGHT) {
            type = TransactionType.SELL;
            amount = 1;
        } else if (click == ClickType.SHIFT_RIGHT) {
            type = TransactionType.SELL;
            amount = bulkAmount;
        } else {
            return;
        }

        if (holder.selling != (type == TransactionType.SELL)) {
            player.sendMessage(holder.selling ? "Klik kanan untuk menjual." : "Klik kiri untuk membeli.");
            return;
        }
        if (!shop.hours().open(java.time.Instant.now())) {
            player.sendMessage("Toko tutup. Jam buka " + shop.hours().label());
            player.closeInventory();
            return;
        }
        if (event.getCurrentItem() != null && event.getCurrentItem().getType() == Material.BARRIER
                && listing.template() == null) {
            player.sendMessage("Item tidak tersedia. Hubungi admin toko.");
            return;
        }
        ItemStack clicked = event.getCurrentItem();
        double displayedPrice = gui.displayedPrice(clicked, type);
        if (!Double.isFinite(displayedPrice)) {
            sendConfigured(player, "messages.price-changed",
                    "<yellow>Harga pasar perlu diperbarui. Silakan klik lagi.</yellow>");
            refreshOrClose(player, shop, holder);
            return;
        }

        DynamicPricingService.ChurnDecision churn = gui.checkMarketChurn(player, shop, listing, type);
        if (!churn.allowed()) {
            long seconds = Math.max(1L, (churn.remainingMillis() + 999L) / 1000L);
            String message = plugin.getConfig().getString("messages.market-churn",
                            "<yellow>Tunggu {seconds} detik sebelum membalik arah transaksi pada komoditas ini.</yellow>")
                    .replace("{seconds}", Long.toString(seconds));
            sendRaw(player, message);
            return;
        }

        TransactionResult result = transactions.execute(player, shop, listing, type, amount, displayedPrice);
        sendResult(player, listing, type, result);

        if (result.failure() == TransactionFailure.SAFETY_STOP) {
            player.closeInventory();
            return;
        }

        if (result.success()) {
            gui.recordSuccessfulMarketTransaction(player, shop, listing, type);
        }

        if (result.success() || result.failure() == TransactionFailure.PRICE_CHANGED) {
            refreshOrClose(player, shop, holder);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (top.getHolder() instanceof ShopInventoryHolder) {
            event.setCancelled(true);
        }
    }

    private void refreshOrClose(Player player, Shop shop, ShopInventoryHolder original) {
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || player.getOpenInventory().getTopInventory().getHolder() != original) return;
            if (shop.hours().open(java.time.Instant.now()) && near(player, original.npcId)) {
                gui.open(player, shop, original.selling, original.npcId, original.back);
            } else if (player.isOnline()) {
                player.closeInventory();
            }
        });
    }

    private boolean near(Player player, int npcId) {
        if (npcId < 0) {
            return false;
        }

        NPC npc = CitizensAPI.getNPCRegistry().getById(npcId);
        if (npc == null || !npc.isSpawned() || npc.getEntity() == null) {
            return false;
        }

        Location npcLocation = npc.getEntity().getLocation();
        Location playerLocation = player.getLocation();
        if (npcLocation.getWorld() == null || playerLocation.getWorld() == null
                || !npcLocation.getWorld().equals(playerLocation.getWorld())) {
            return false;
        }

        return npcLocation.distanceSquared(playerLocation) <= maxNpcDistanceSquared;
    }

    private void sendResult(Player player, ShopListing listing, TransactionType type, TransactionResult result) {
        String message;
        if (result.success()) {
            String key = type == TransactionType.BUY ? "messages.buy-success" : "messages.sell-success";
            message = plugin.getConfig().getString(key, "<green>Transaksi berhasil.</green>")
                    .replace("{amount}", Integer.toString(result.amount()))
                    .replace("{item}", listing.source().equals(id.cdr.vephilimeconomy.shop.ItemSource.PLAIN) ? prettyName(listing.material()) : listing.id())
                    .replace("{total}", escapeMini(economy.format(result.total())));
        } else {
            message = plugin.getConfig().getString(messagePath(result.failure()), "<red>Transaksi tidak dapat dilakukan.</red>");
        }

        sendRaw(player, message);
    }

    private void sendConfigured(Player player, String path, String fallback) {
        sendRaw(player, plugin.getConfig().getString(path, fallback));
    }

    private void sendRaw(Player player, String message) {
        String prefix = plugin.getConfig().getString("messages.prefix", "");
        player.sendMessage(miniMessage.deserialize(prefix + message));
    }

    private static String messagePath(TransactionFailure failure) {
        return switch (failure) {
            case INSUFFICIENT_MONEY -> "messages.insufficient-money";
            case INSUFFICIENT_STOCK -> "messages.insufficient-stock";
            case INSUFFICIENT_ITEMS -> "messages.insufficient-items";
            case INVENTORY_FULL -> "messages.inventory-full";
            case MAX_STOCK -> "messages.max-stock";
            case BUSY -> "messages.busy";
            case PRICE_CHANGED -> "messages.price-changed";
            case NOT_ALLOWED -> "messages.not-allowed";
            case SAFETY_STOP -> "messages.safety-stop";
            case INTERNAL_ERROR, NONE -> "messages.internal-error";
        };
    }

    private static String prettyName(Material material) {
        String[] words = material.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder builder = new StringBuilder();
        for (String word : words) {
            if (!builder.isEmpty()) {
                builder.append(' ');
            }
            builder.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return builder.toString();
    }

    private static String escapeMini(String value) {
        return value.replace("<", "\\<").replace(">", "\\>");
    }
}
