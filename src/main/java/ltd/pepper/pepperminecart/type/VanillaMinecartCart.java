package ltd.pepper.pepperminecart.type;

import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import ltd.pepper.pepperminecart.config.PluginConfig;
import org.bukkit.GameRule;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.CommandMinecart;
import org.bukkit.entity.minecart.ExplosiveMinecart;
import org.bukkit.entity.minecart.HopperMinecart;
import org.bukkit.entity.minecart.PoweredMinecart;
import org.bukkit.entity.minecart.RideableMinecart;
import org.bukkit.entity.minecart.StorageMinecart;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 原版特殊矿车双向转换：箱子、漏斗、熔炉、TNT、命令方块放上后变成对应原版矿车；
 * 取下时与普通容器统一规则——带库存的箱子/漏斗矿车必须先清空才允许取下并还原为普通矿车。
 */
public final class VanillaMinecartCart implements CartType {

    public static final NamespacedKey ID = new NamespacedKey("pepperminecart", "special");

    private static final Map<Material, Class<? extends Minecart>> MINECART_FOR_BLOCK = Map.of(
            Material.CHEST, StorageMinecart.class,
            Material.HOPPER, HopperMinecart.class,
            Material.FURNACE, PoweredMinecart.class,
            Material.TNT, ExplosiveMinecart.class,
            Material.COMMAND_BLOCK, CommandMinecart.class,
            Material.CHAIN_COMMAND_BLOCK, CommandMinecart.class,
            Material.REPEATING_COMMAND_BLOCK, CommandMinecart.class
    );

    private static final Map<EntityType, Material> BLOCK_FOR_MINECART = Map.of(
            EntityType.CHEST_MINECART, Material.CHEST,
            EntityType.HOPPER_MINECART, Material.HOPPER,
            EntityType.FURNACE_MINECART, Material.FURNACE,
            EntityType.TNT_MINECART, Material.TNT,
            EntityType.COMMAND_BLOCK_MINECART, Material.COMMAND_BLOCK
    );

    private final PluginConfig config;
    private final Logger logger;

    public VanillaMinecartCart(PluginConfig config, Logger logger) {
        this.config = config;
        this.logger = logger;
    }

    @Override
    public NamespacedKey id() {
        return ID;
    }

    @Override
    public Set<Material> blocks() {
        return MINECART_FOR_BLOCK.keySet();
    }

    @Override
    public @Nullable BlockData displayBlock(ItemStack blockItem) {
        return null;
    }

    @Override
    public @Nullable ItemStack nativeBlock(Minecart minecart) {
        Material block = BLOCK_FOR_MINECART.get(minecart.getType());
        return block == null ? null : new ItemStack(block);
    }

    @Override
    public void onPlaced(ManagedCart cart, Player player) {
        ItemStack block = cart.blockItem();
        Minecart minecart = cart.convertTo(MINECART_FOR_BLOCK.get(block.getType()));
        if (minecart instanceof CommandMinecart commandMinecart) {
            commandMinecart.setCommand(BlockItems.command(block));
        }
        ItemStack[] contents = BlockItems.contents(block);
        if (contents.length == 0) {
            return;
        }
        Inventory inventory = minecart instanceof InventoryHolder holder ? holder.getInventory() : null;
        ItemStack[] remaining = contents.clone();
        for (int slot = 0; slot < remaining.length; slot++) {
            ItemStack content = remaining[slot];
            if (content != null && !content.isEmpty() && inventory != null && slot < inventory.getSize()) {
                inventory.setItem(slot, content);
                remaining[slot] = null;
            }
        }
        dropOverflow(cart, block, remaining);
    }

    private void dropOverflow(ManagedCart cart, ItemStack block, ItemStack[] remaining) {
        cart.setBlockItem(BlockItems.withContents(block, remaining));
        boolean anyKept = false;
        for (int slot = 0; slot < remaining.length; slot++) {
            ItemStack content = remaining[slot];
            if (content == null || content.isEmpty()) {
                continue;
            }
            remaining[slot] = null;
            cart.setBlockItem(BlockItems.withContents(block, remaining));
            boolean dropped = false;
            try {
                dropped = cart.dropItem(content);
            } catch (RuntimeException e) {
                logger.log(Level.WARNING, "原版矿车 " + cart.minecart().getUniqueId() + " 放置时溢出物品掉落出错，已留在方块数据中", e);
            }
            if (!dropped) {
                remaining[slot] = content;
                anyKept = true;
                if (cart.minecart().isValid()) {
                    cart.setBlockItem(BlockItems.withContents(block, remaining));
                }
            }
            if (!cart.minecart().isValid()) {
                return;
            }
        }
        cart.setBlockItem(BlockItems.withContents(block, anyKept ? remaining : new ItemStack[0]));
    }

    @Override
    public boolean canTakeOff(ManagedCart cart, Player player) {
        if (!config.vanillaCartPickupAllowed()) {
            return false;
        }
        if (hasInventoryContents(cart.minecart())) {
            player.sendMessage("矿车内有物品，请先清空后再取下");
            return false;
        }
        return true;
    }

    @Override
    public @Nullable ItemStack takeOff(ManagedCart cart) {
        if (hasInventoryContents(cart.minecart())) {
            return null;
        }
        ItemStack block = cart.blockItem();
        if (block == null) {
            return null;
        }
        if (cart.minecart() instanceof CommandMinecart command) {
            block = BlockItems.withCommand(block, command.getCommand());
        }
        if (!(cart.minecart() instanceof RideableMinecart)) {
            cart.convertTo(RideableMinecart.class);
        }
        return block;
    }

    @Override
    public void onDestroyed(ManagedCart cart, EntityRemoveEvent.Cause cause) {
        Minecart minecart = cart.minecart();
        if (cause == EntityRemoveEvent.Cause.EXPLODE) {
            return;
        }
        if (cause == EntityRemoveEvent.Cause.DEATH && BLOCK_FOR_MINECART.containsKey(minecart.getType())
                && Boolean.TRUE.equals(minecart.getWorld().getGameRuleValue(GameRule.DO_ENTITY_DROPS))) {
            return;
        }
        if (minecart instanceof InventoryHolder holder) {
            for (ItemStack content : BlockItems.nonEmpty(holder.getInventory().getContents())) {
                if (!cart.dropItem(content)) {
                    logger.warning("矿车 " + minecart.getUniqueId() + " 被摧毁时内容物掉落被取消，"
                            + content.getType() + " x" + content.getAmount() + " 已丢失");
                }
            }
            holder.getInventory().clear();
        }
        ItemStack block = cart.blockItem();
        if (block != null && minecart instanceof CommandMinecart command) {
            block = BlockItems.withCommand(block, command.getCommand());
        }
        if (block != null && !cart.dropItem(block)) {
            logger.warning("矿车 " + minecart.getUniqueId() + " 被摧毁时方块掉落被取消，"
                    + block.getType() + " x" + block.getAmount() + " 已丢失");
        }
    }

    private static boolean hasInventoryContents(Minecart minecart) {
        return minecart instanceof InventoryHolder holder
                && !BlockItems.nonEmpty(holder.getInventory().getContents()).isEmpty();
    }
}
