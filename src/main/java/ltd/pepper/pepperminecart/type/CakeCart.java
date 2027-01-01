package ltd.pepper.pepperminecart.type;

import java.util.Set;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.type.Cake;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

/**
 * 蛋糕矿车（回转甜品车）：非潜行右键吃一口（回 2 饥饿、0.4 饱和度），展示方块实时减少，
 * 第 7 口吃完后自动消失；吃过的蛋糕不允许取下且摧毁不掉落，与原版一致防止无限刷食物。
 */
public final class CakeCart implements CartType {

    public static final NamespacedKey ID = new NamespacedKey("pepperminecart", "cake");

    private static final NamespacedKey BITES_KEY = new NamespacedKey("pepperminecart", "cake-bites");
    private static final int MAX_SLICES = 7;

    @Override
    public NamespacedKey id() {
        return ID;
    }

    @Override
    public Set<Material> blocks() {
        return Set.of(Material.CAKE);
    }

    @Override
    public @Nullable BlockData displayBlock(ManagedCart cart, ItemStack blockItem) {
        BlockData data = displayBlock(blockItem);
        if (data instanceof Cake cake) {
            cake.setBites(Math.min(cake.getMaximumBites(), bites(cart.minecart())));
        }
        return data;
    }

    @Override
    public boolean requiresUseProtection() {
        return true;
    }

    @Override
    public boolean onUse(ManagedCart cart, Player player) {
        if (player.getFoodLevel() >= 20 && player.getGameMode() != GameMode.CREATIVE) {
            return false;
        }
        Minecart minecart = cart.minecart();
        int newFood = Math.min(20, player.getFoodLevel() + 2);
        player.setFoodLevel(newFood);
        player.setSaturation(Math.min(newFood, player.getSaturation() + 0.4F));
        minecart.getWorld().playSound(minecart.getLocation(), Sound.ENTITY_GENERIC_EAT, SoundCategory.PLAYERS, 0.8F, 1.0F);

        int nextBites = bites(minecart) + 1;
        if (nextBites >= MAX_SLICES) {
            cart.removeBlock();
            return true;
        }
        minecart.getPersistentDataContainer().set(BITES_KEY, PersistentDataType.INTEGER, nextBites);
        if (minecart.getDisplayBlockData() instanceof Cake cake) {
            cake.setBites(Math.min(cake.getMaximumBites(), nextBites));
            minecart.setDisplayBlockData(cake);
        }
        return true;
    }

    @Override
    public boolean canTakeOff(ManagedCart cart, Player player) {
        if (bites(cart.minecart()) > 0) {
            player.sendMessage("蛋糕已经吃过啦，无法取下");
            return false;
        }
        return true;
    }

    @Override
    public @Nullable ItemStack takeOff(ManagedCart cart) {
        if (bites(cart.minecart()) > 0) {
            return null;
        }
        return cart.blockItem();
    }

    @Override
    public void onDestroyed(ManagedCart cart, EntityRemoveEvent.Cause cause) {
        if (bites(cart.minecart()) > 0) {
            return; // 与原版一致：吃过的蛋糕被破坏不掉落
        }
        ItemStack block = cart.blockItem();
        if (block != null && !block.isEmpty()) {
            cart.dropItem(block);
        }
    }

    static int bites(Minecart minecart) {
        int raw = minecart.getPersistentDataContainer().getOrDefault(BITES_KEY, PersistentDataType.INTEGER, 0);
        return Math.max(0, Math.min(MAX_SLICES - 1, raw));
    }
}
