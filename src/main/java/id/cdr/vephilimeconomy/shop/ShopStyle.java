package id.cdr.vephilimeconomy.shop;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public record ShopStyle(String icon, String decoration, String pattern, String theme) {
    public static final ShopStyle DEFAULT = new ShopStyle("AUTO", "NONE", "border", "none");

    public static ShopStyle read(ConfigurationSection shop) {
        return new ShopStyle(shop.getString("gui.icon", "AUTO"), shop.getString("gui.decoration", "NONE"),
                shop.getString("gui.pattern", "border"), shop.getString("gui.theme", "none"));
    }

    public ShopStyle {
        if (!pattern.matches("border|bottom|empty") || !theme.matches("none|ocean|amber"))
            throw new IllegalArgumentException("Pola atau tema GUI tidak valid");
        if (!icon.equals("AUTO")) validate(icon);
        if (!decoration.equals("NONE")) validate(decoration);
    }

    private static void validate(String value) {
        if (value.matches("[a-z0-9_-]+:[a-z0-9_./-]+")) return;
        Material material = Material.matchMaterial(value);
        if (material == null || material.isAir() || !material.isItem())
            throw new IllegalArgumentException("Ikon GUI tidak valid: " + value);
    }

    public static ItemStack visual(String value, Material fallback) {
        if (value.contains(":")) {
            try {
                Class<?> api = ItemSource.api("CustomStack");
                Object custom = api.getMethod("getInstance", String.class).invoke(null, value);
                if (custom != null) {
                    ItemStack item = ((ItemStack) api.getMethod("getItemStack").invoke(custom)).clone();
                    item.setAmount(1);
                    return item;
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {}
            return new ItemStack(fallback);
        }
        return new ItemStack(value.equals("AUTO") ? fallback : Material.matchMaterial(value));
    }

    public Component title(Shop shop) {
        Component plain = MiniMessage.miniMessage().deserialize(shop.displayName());
        if (theme.equals("none")) return plain;
        try {
            Class<?> api = ItemSource.api("FontImages.FontImageWrapper");
            String id = "vephilim_economy:" + theme + "_" + (shop.size() / 9);
            Object image = api.getConstructor(String.class).newInstance(id);
            api.getMethod("setOffset", int.class).invoke(image, -8);
            String glyph = (String) api.getMethod("getString").invoke(image);
            String rewind = (String) api.getMethod("replaceFontImages", String.class).invoke(null, ":offset_-169:");
            if (glyph == null || glyph.isEmpty() || rewind == null || rewind.contains(":offset_")) return plain;
            return Component.text(glyph + rewind, NamedTextColor.WHITE).append(plain);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return plain;
        }
    }

    static boolean covers(String pattern, int size, int slot) {
        return "empty".equals(pattern) || slot >= size - 9
                || ("border".equals(pattern) && (slot < 9 || slot % 9 == 0 || slot % 9 == 8));
    }

    public void decorate(Inventory inventory) {
        if (decoration.equals("NONE")) return;
        ItemStack pane = visual(decoration, Material.GRAY_STAINED_GLASS_PANE);
        pane.editMeta(meta -> meta.displayName(Component.empty()));
        for (int i = 0; i < inventory.getSize(); i++)
            if (inventory.getItem(i) == null && covers(pattern, inventory.getSize(), i))
                inventory.setItem(i, pane.clone());
    }
}
