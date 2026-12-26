package id.cdr.vephilimeconomy.shop;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import java.util.Base64;

/** An empty reference means a plain vanilla item. Never downgrade a broken reference. */
public record ItemSource(String ia, String data) {
    public static final ItemSource PLAIN = new ItemSource("", "");

    public ItemSource {
        if (ia == null || data == null || (!ia.isEmpty() && !ia.matches("[a-z0-9_-]+:[a-z0-9_./-]+")))
            throw new IllegalArgumentException("ID ItemsAdder tidak valid");
        if (!data.isEmpty() && (data.length() > 65536 || Base64.getDecoder().decode(data).length == 0))
            throw new IllegalArgumentException("Snapshot item tidak valid");
    }

    public static Class<?> api(String name) throws ReflectiveOperationException {
        var plugin = Bukkit.getPluginManager().getPlugin("ItemsAdder");
        if (plugin == null || !plugin.isEnabled()) throw new ClassNotFoundException("ItemsAdder");
        return Class.forName("dev.lone.itemsadder.api." + name, true, plugin.getClass().getClassLoader());
    }

    private static String identify(ItemStack item) throws ReflectiveOperationException {
        Class<?> api = api("CustomStack");
        Object custom = api.getMethod("byItemStack", ItemStack.class).invoke(null, item);
        return custom == null ? "" : (String) api.getMethod("getNamespacedID").invoke(custom);
    }

    public static ItemSource capture(ItemStack stack) {
        ItemStack one = stack.clone();
        one.setAmount(1);
        if (!one.hasItemMeta() && one.isSimilar(new ItemStack(one.getType()))) return PLAIN;
        try {
            String id = Bukkit.getPluginManager().isPluginEnabled("ItemsAdder") ? identify(one) : "";
            ItemSource source = new ItemSource(id, Base64.getEncoder().encodeToString(one.serializeAsBytes()));
            if (!one.isSimilar(source.resolve(one.getType()))) throw new IllegalArgumentException("Item berbeda dari template");
            return source;
        } catch (ReflectiveOperationException | LinkageError ex) {
            throw new IllegalArgumentException("API ItemsAdder tidak tersedia", ex);
        }
    }

    public ItemStack resolve(Material expected) {
        if (equals(PLAIN)) return new ItemStack(expected);
        try {
            ItemStack item = data.isEmpty() ? null : ItemStack.deserializeBytes(Base64.getDecoder().decode(data));
            if (!ia.isEmpty()) {
                Class<?> api = api("CustomStack");
                Object custom = api.getMethod("getInstance", String.class).invoke(null, ia);
                if (custom == null) return null;
                ItemStack current = ((ItemStack) api.getMethod("getItemStack").invoke(custom)).clone();
                if (!ia.equals(identify(current)) || (item != null && !item.isSimilar(current))) return null;
                item = current;
            }
            if (item == null || item.getType() != expected) return null;
            item.setAmount(1);
            return item;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            return null;
        }
    }
}
