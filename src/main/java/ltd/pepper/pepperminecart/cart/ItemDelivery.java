package ltd.pepper.pepperminecart.cart;

import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.SoundGroup;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

/**
 * 方块物品入包检查与音效辅助：取下要求背包有足够空间（空槽或可堆叠槽位），
 * 避免溢出掉落触发 {@code ItemSpawnEvent} 重入与半交付中间态。
 */
final class ItemDelivery {

    private ItemDelivery() {
    }

    static boolean canFit(PlayerInventory inventory, ItemStack item) {
        if (inventory.firstEmpty() != -1) {
            return true;
        }
        int remaining = item.getAmount();
        int maxStack = item.getMaxStackSize();
        if (maxStack <= 1) {
            return false;
        }
        for (ItemStack slot : inventory.getStorageContents()) {
            if (slot != null && slot.isSimilar(item)) {
                int space = maxStack - slot.getAmount();
                if (space > 0) {
                    remaining -= space;
                    if (remaining <= 0) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    static boolean giveToInventory(Player player, ItemStack item) {
        return player.getInventory().addItem(item.clone()).isEmpty();
    }

    static void playBlockSound(Location location, ItemStack block, boolean placing) {
        SoundGroup sounds = block.getType().createBlockData().getSoundGroup();
        float volume = (sounds.getVolume() + 1.0F) / 2.0F;
        float pitch = sounds.getPitch() * 0.8F;
        location.getWorld().playSound(location, placing ? sounds.getPlaceSound() : sounds.getBreakSound(),
                SoundCategory.BLOCKS, volume, pitch);
    }
}
