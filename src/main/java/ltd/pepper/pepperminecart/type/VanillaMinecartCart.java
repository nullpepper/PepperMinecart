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
 * 原版特殊矿车双向转换：箱子、漏斗、熔炉、TNT、命令方块放上后变成对应原版矿车，
 * 取下时将内容或命令写回方块物品并还原为普通矿车。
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

        ItemStack[] contents = BlockItems.contents(block);
        Inventory inventory = minecart instanceof InventoryHolder holder ? holder.getInventory() : null;
        if (minecart instanceof CommandMinecart commandMinecart) {
            commandMinecart.setCommand(BlockItems.command(block));
        }
        ItemStack[] remaining = contents.clone();
        for (int slot = 0; slot < remaining.length; slot++) {
            ItemStack content = remaining[slot];
            if (content == null || content.isEmpty()) {
                continue;
            }
            if (inventory != null && slot < inventory.getSize()) {
                inventory.setItem(slot, content);
                remaining[slot] = null;
            }
        }
        cart.setBlockItem(BlockItems.withContents(block, remaining));
        boolean anyKept = false;
        for (int slot = 0; slot < remaining.length; slot++) {
            ItemStack content = remaining[slot];
            if (content == null || content.isEmpty()) {
                continue;
            }
            // 先扣减并落盘再掉落；掉落被取消或抛异常时保留在 remaining 中而不回滚整笔放置，
            // 避免已经掉出的前几件物品与退款的完整容器重复（刷物）。
            remaining[slot] = null;
            cart.setBlockItem(BlockItems.withContents(block, remaining));
            boolean dropped = false;
            try {
                dropped = cart.dropItem(content);
            } catch (RuntimeException e) {
                logger.log(Level.WARNING, "原版矿车 " + minecart.getUniqueId() + " 放置时溢出物品掉落出错，已留在方块数据中", e);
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
        return config.vanillaCartPickupAllowed();
    }

    @Override
    public @Nullable ItemStack takeOff(ManagedCart cart) {
        ItemStack block = withCartState(cart);
        if (block == null) {
            return null;
        }
        Inventory oldInventory = cart.minecart() instanceof InventoryHolder holder ? holder.getInventory() : null;
        if (!(cart.minecart() instanceof RideableMinecart)) {
            cart.convertTo(RideableMinecart.class);
        }
        if (oldInventory != null) {
            oldInventory.clear();
        }
        cart.setBlockItem(block);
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
        ItemStack block = withCartState(cart);
        if (block != null && !cart.dropItem(block)) {
            logger.warning("矿车 " + minecart.getUniqueId() + " 被摧毁时方块掉落被取消，"
                    + block.getType() + " x" + block.getAmount() + " 已丢失");
        }
    }

    private @Nullable ItemStack withCartState(ManagedCart cart) {
        ItemStack block = cart.blockItem();
        if (block == null) {
            return null;
        }
        Minecart minecart = cart.minecart();
        if (minecart instanceof InventoryHolder holder) {
            block = BlockItems.withContents(block,
                    mergeContents(BlockItems.contents(block), holder.getInventory().getContents()));
        }
        if (minecart instanceof CommandMinecart command) {
            block = BlockItems.withCommand(block, command.getCommand());
        }
        return block;
    }

    private ItemStack[] mergeContents(ItemStack[] kept, ItemStack[] live) {
        int size = Math.max(kept.length, live.length);
        ItemStack[] merged = new ItemStack[size];
        for (int slot = 0; slot < size; slot++) {
            ItemStack fromCart = slot < live.length ? live[slot] : null;
            ItemStack fromBlock = slot < kept.length ? kept[slot] : null;
            boolean cartHas = fromCart != null && !fromCart.isEmpty();
            merged[slot] = cartHas ? fromCart : fromBlock;
            if (cartHas && fromBlock != null && !fromBlock.isEmpty() && !fromBlock.isSimilar(fromCart)) {
                logger.warning("原版矿车取下时槽位 " + slot + " 两边都有东西，以矿车里的为准："
                        + fromBlock.getType() + " ×" + fromBlock.getAmount());
            }
        }
        return merged;
    }
}
