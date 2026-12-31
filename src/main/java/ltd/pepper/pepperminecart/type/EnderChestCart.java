package ltd.pepper.pepperminecart.type;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;

/** 末影箱矿车：右键直接打开玩家自己的原版末影箱，零自定义库存状态。 */
public final class EnderChestCart implements CartType {

    public static final NamespacedKey ID = new NamespacedKey("pepperminecart", "ender_chest");

    @Override
    public NamespacedKey id() {
        return ID;
    }

    @Override
    public Set<Material> blocks() {
        return Set.of(Material.ENDER_CHEST);
    }

    @Override
    public boolean onUse(ManagedCart cart, Player player) {
        if (cart.openInventory(player, player.getEnderChest(), () -> playSound(cart, false)) != null) {
            playSound(cart, true);
        }
        return true;
    }

    private static void playSound(ManagedCart cart, boolean opening) {
        Sound sound = opening ? Sound.BLOCK_ENDER_CHEST_OPEN : Sound.BLOCK_ENDER_CHEST_CLOSE;
        float pitch = 0.9F + ThreadLocalRandom.current().nextFloat() * 0.1F;
        cart.minecart().getWorld().playSound(cart.minecart().getLocation(), sound, SoundCategory.BLOCKS, 0.5F, pitch);
    }
}
