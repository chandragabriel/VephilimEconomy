package id.cdr.vephilimeconomy.util;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

public final class InventoryUtil {
    private InventoryUtil() {
    }

    public static boolean canFit(PlayerInventory inventory, Material material, int amount) {
        return canFit(inventory, new ItemStack(material), amount);
    }

    public static boolean canFit(PlayerInventory inventory, ItemStack template, int amount) {
        if (amount <= 0) {
            return true;
        }

        int remaining = amount;
        for (ItemStack stack : inventory.getStorageContents()) {
            if (stack == null || stack.getType().isAir()) {
                remaining -= template.getMaxStackSize();
            } else if (stack.isSimilar(template)) {
                remaining -= Math.max(0, stack.getMaxStackSize() - stack.getAmount());
            }
            if (remaining <= 0) {
                return true;
            }
        }
        return false;
    }

    public static int countPlain(PlayerInventory inventory, Material material) {
        return countPlain(inventory, new ItemStack(material));
    }

    public static int countPlain(PlayerInventory inventory, ItemStack template) {
        return countPlain(inventory, template, null);
    }

    public static int countPlain(PlayerInventory inventory, ItemStack template, java.util.Set<Integer> slots) {
        int index = 0;
        int count = 0;
        for (ItemStack stack : inventory.getStorageContents()) {
            if (slots != null && !slots.contains(index++)) continue;
            if (stack != null && stack.isSimilar(template)) {
                count += stack.getAmount();
            }
        }
        return count;
    }

    public static boolean addPlain(PlayerInventory inventory, Material material, int amount) {
        return addPlain(inventory, new ItemStack(material), amount);
    }

    public static boolean addPlain(PlayerInventory inventory, ItemStack template, int amount) {
        if (amount <= 0) {
            return true;
        }
        if (!canFit(inventory, template, amount)) {
            return false;
        }

        ItemStack[] before = cloneContents(inventory.getStorageContents());
        int remaining = amount;
        int max = template.getMaxStackSize();
        while (remaining > 0) {
            int give = Math.min(max, remaining);
            ItemStack part = template.clone();
            part.setAmount(give);
            if (!inventory.addItem(part).isEmpty()) {
                restoreStorage(inventory, before);
                return false;
            }
            remaining -= give;
        }
        return true;
    }

    public static boolean removePlain(PlayerInventory inventory, Material material, int amount) {
        return removePlain(inventory, new ItemStack(material), amount);
    }

    public static boolean removePlain(PlayerInventory inventory, ItemStack template, int amount) {
        return removePlain(inventory, template, amount, null);
    }

    public static boolean removePlain(PlayerInventory inventory, ItemStack template, int amount, java.util.Set<Integer> slots) {
        if (amount <= 0) {
            return true;
        }
        if (countPlain(inventory, template, slots) < amount) {
            return false;
        }

        ItemStack[] before = cloneContents(inventory.getStorageContents());
        int remaining = amount;
        ItemStack[] contents = inventory.getStorageContents();
        for (int slot = 0; slot < contents.length && remaining > 0; slot++) {
            if (slots != null && !slots.contains(slot)) continue;
            ItemStack stack = contents[slot];
            if (stack == null || !stack.isSimilar(template)) {
                continue;
            }

            int take = Math.min(stack.getAmount(), remaining);
            int left = stack.getAmount() - take;
            if (left <= 0) {
                inventory.setItem(slot, null);
            } else {
                ItemStack updated = stack.clone();
                updated.setAmount(left);
                inventory.setItem(slot, updated);
            }
            remaining -= take;
        }

        if (remaining != 0) {
            restoreStorage(inventory, before);
            return false;
        }
        return true;
    }

    private static ItemStack[] cloneContents(ItemStack[] contents) {
        ItemStack[] copy = new ItemStack[contents.length];
        for (int i = 0; i < contents.length; i++) {
            copy[i] = contents[i] == null ? null : contents[i].clone();
        }
        return copy;
    }

    private static void restoreStorage(PlayerInventory inventory, ItemStack[] snapshot) {
        inventory.setStorageContents(cloneContents(snapshot));
    }
}
