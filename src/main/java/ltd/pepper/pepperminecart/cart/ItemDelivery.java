package ltd.pepper.pepperminecart.cart;

import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.SoundGroup;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 方块物品交付与音效辅助：按原版 {@code /give} 语义先入背包、溢出掉脚下，返回未能交付的剩余部分。
 */
final class ItemDelivery {

    private ItemDelivery() {
    }

    static @Nullable ItemStack deliver(Player player, ItemStack item, Logger logger, UUID cartId) {
        ItemStack undelivered = null;
        Map<Integer, ItemStack> leftovers;
        try {
            leftovers = player.getInventory().addItem(item.clone());
        } catch (RuntimeException e) {
            logger.log(Level.WARNING, "矿车 " + cartId + " 的取下入包抛出异常", e);
            return item;
        }
        for (ItemStack leftover : leftovers.values()) {
            boolean delivered = false;
            try {
                var dropped = player.getWorld().dropItem(player.getLocation(), leftover);
                delivered = dropped != null && dropped.isValid();
            } catch (RuntimeException e) {
                logger.log(Level.WARNING, "矿车 " + cartId + " 的取下溢出掉落抛出异常", e);
            }
            if (delivered) {
                continue;
            }
            if (undelivered == null) {
                undelivered = leftover.clone();
            } else {
                undelivered.setAmount(undelivered.getAmount() + leftover.getAmount());
            }
        }
        return undelivered;
    }

    static void playBlockSound(Location location, ItemStack block, boolean placing) {
        SoundGroup sounds = block.getType().createBlockData().getSoundGroup();
        float volume = (sounds.getVolume() + 1.0F) / 2.0F;
        float pitch = sounds.getPitch() * 0.8F;
        location.getWorld().playSound(location, placing ? sounds.getPlaceSound() : sounds.getBreakSound(),
                SoundCategory.BLOCKS, volume, pitch);
    }
}
