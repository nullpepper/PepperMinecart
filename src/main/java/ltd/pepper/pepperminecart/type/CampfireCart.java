package ltd.pepper.pepperminecart.type;

import java.util.Set;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.Tag;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Lightable;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

/**
 * 营火 / 灵魂营火矿车：点燃状态下行驶时冒出炊烟粒子（蒸汽火车头氛围），
 * 铲子右键熄灭、打火石/火焰弹右键重新点燃。
 */
public final class CampfireCart implements CartType {

    public static final NamespacedKey ID = new NamespacedKey("pepperminecart", "campfire");

    private static final NamespacedKey LIT_KEY = new NamespacedKey("pepperminecart", "campfire-lit");
    private static final NamespacedKey SMOKE_COOLDOWN = new NamespacedKey("pepperminecart", "campfire-smoke-cooldown");
    private static final int SMOKE_INTERVAL_TICKS = 8;

    @Override
    public NamespacedKey id() {
        return ID;
    }

    @Override
    public Set<Material> blocks() {
        return Set.of(Material.CAMPFIRE, Material.SOUL_CAMPFIRE);
    }

    @Override
    public @Nullable BlockData displayBlock(ManagedCart cart, ItemStack blockItem) {
        BlockData data = displayBlock(blockItem);
        if (data instanceof Lightable lightable) {
            lightable.setLit(isLit(cart.minecart()));
        }
        return data;
    }

    @Override
    public boolean handlesMove() {
        return true;
    }

    @Override
    public boolean onUse(ManagedCart cart, Player player) {
        Minecart minecart = cart.minecart();
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.isEmpty()) {
            return false;
        }
        boolean currentlyLit = isLit(minecart);
        if (currentlyLit && Tag.ITEMS_SHOVELS.isTagged(hand.getType())) {
            setLit(minecart, false);
            minecart.getWorld().playSound(minecart.getLocation(), Sound.BLOCK_FIRE_EXTINGUISH, SoundCategory.BLOCKS, 0.7F, 1.0F);
            return true;
        }
        if (!currentlyLit && (hand.getType() == Material.FLINT_AND_STEEL || hand.getType() == Material.FIRE_CHARGE)) {
            if (hand.getType() == Material.FIRE_CHARGE && player.getGameMode() != GameMode.CREATIVE) {
                player.getInventory().setItemInMainHand(hand.getAmount() > 1 ? hand.asQuantity(hand.getAmount() - 1) : null);
            }
            setLit(minecart, true);
            minecart.getWorld().playSound(minecart.getLocation(), Sound.ITEM_FLINTANDSTEEL_USE, SoundCategory.BLOCKS, 1.0F, 1.0F);
            return true;
        }
        return false;
    }

    @Override
    public void onMove(ManagedCart cart) {
        Minecart minecart = cart.minecart();
        if (!isLit(minecart) || cart.isCoolingDown(SMOKE_COOLDOWN)) {
            return;
        }
        try {
            minecart.getWorld().spawnParticle(
                    Particle.CAMPFIRE_COSY_SMOKE,
                    minecart.getLocation().add(0, 1.1, 0),
                    1, 0.05, 0.05, 0.05, 0.02);
        } catch (RuntimeException ignored) {
            // 仅装饰粒子，测试环境不支持时忽略
        }
        cart.startCooldown(SMOKE_COOLDOWN, SMOKE_INTERVAL_TICKS);
    }

    static boolean isLit(Minecart minecart) {
        return minecart.getPersistentDataContainer().getOrDefault(LIT_KEY, PersistentDataType.BYTE, (byte) 1) != 0;
    }

    private static void setLit(Minecart minecart, boolean lit) {
        minecart.getPersistentDataContainer().set(LIT_KEY, PersistentDataType.BYTE, (byte) (lit ? 1 : 0));
        if (minecart.getDisplayBlockData() instanceof Lightable lightable) {
            lightable.setLit(lit);
            minecart.setDisplayBlockData(lightable);
        }
    }
}
