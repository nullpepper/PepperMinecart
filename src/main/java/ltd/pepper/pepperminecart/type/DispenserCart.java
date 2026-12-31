package ltd.pepper.pepperminecart.type;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Logger;
import java.util.stream.IntStream;
import ltd.pepper.pepperminecart.config.PluginConfig;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.type.RedstoneRail;
import org.bukkit.entity.Item;
import org.bukkit.entity.Minecart;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;

/**
 * 发射器：9 格容器（行为同 {@link ContainerCart}），驶过充能的激活铁轨时随机弹出一件物品。
 */
public final class DispenserCart extends ContainerCart {

    public static final NamespacedKey ID = new NamespacedKey("pepperminecart", "dispenser");

    private static final NamespacedKey COOLDOWN = new NamespacedKey("pepperminecart", "dispenser-cooldown");

    private final PluginConfig config;
    private final Logger logger;

    public DispenserCart(PluginConfig config, Logger logger) {
        super(ID, Set.of(Material.DISPENSER));
        this.config = config;
        this.logger = logger;
    }

    @Override
    public void onMove(ManagedCart cart) {
        Minecart minecart = cart.minecart();
        if (cart.isCoolingDown(COOLDOWN) || !isOnPoweredActivatorRail(minecart)) {
            return;
        }
        if (dispense(cart)) {
            cart.startCooldown(COOLDOWN, config.dispenserCooldownTicks());
        }
    }

    private static boolean isOnPoweredActivatorRail(Minecart minecart) {
        Block block = minecart.getLocation().getBlock();
        return isPoweredActivatorRail(block) || isPoweredActivatorRail(block.getRelative(BlockFace.DOWN));
    }

    private static boolean isPoweredActivatorRail(Block block) {
        return block.getType() == Material.ACTIVATOR_RAIL
                && block.getBlockData() instanceof RedstoneRail rail
                && rail.isPowered();
    }

    private boolean dispense(ManagedCart cart) {
        Inventory inventory = inventory(cart);
        if (inventory == null) {
            return false;
        }
        List<Integer> filledSlots = IntStream.range(0, inventory.getSize())
                .filter(slot -> {
                    ItemStack item = inventory.getItem(slot);
                    return item != null && !item.isEmpty();
                })
                .boxed()
                .toList();
        if (filledSlots.isEmpty()) {
            return false;
        }
        ThreadLocalRandom random = ThreadLocalRandom.current();
        int slot = filledSlots.get(random.nextInt(filledSlots.size()));
        ItemStack stack = inventory.getItem(slot);

        Minecart minecart = cart.minecart();
        double offset = config.dispenserEjectOffset();
        Location from = minecart.getLocation().add(
                random.nextDouble(-1, 1) * offset,
                0.4 + random.nextDouble() * offset * 0.5,
                random.nextDouble(-1, 1) * offset);
        Vector direction = new Vector(random.nextDouble() - 0.5, random.nextDouble() * 0.4 + 0.2, random.nextDouble() - 0.5);
        Vector velocity = direction.normalize().multiply(config.dispenserEjectSpeed());
        // 先扣库存并落盘再弹出，避免 ItemSpawnEvent 重入读到未扣减的旧快照
        inventory.setItem(slot, stack.getAmount() > 1 ? stack.asQuantity(stack.getAmount() - 1) : null);
        save(cart, inventory);
        Item ejected;
        try {
            ejected = minecart.getWorld().dropItem(from, stack.asOne(), item -> item.setVelocity(velocity));
        } catch (RuntimeException e) {
            inventory.setItem(slot, stack);
            save(cart, inventory);
            logger.warning("发射器矿车 " + minecart.getUniqueId() + " 弹射物品时出错，已保留库存");
            return false;
        }
        if (ejected == null || !ejected.isValid()) {
            inventory.setItem(slot, stack);
            save(cart, inventory);
            return false;
        }
        minecart.getWorld().playSound(minecart.getLocation(), Sound.BLOCK_DISPENSER_DISPENSE, SoundCategory.BLOCKS, 1.0F, 1.0F);
        return true;
    }
}
