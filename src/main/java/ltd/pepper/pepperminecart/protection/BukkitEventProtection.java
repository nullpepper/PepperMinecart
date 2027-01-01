package ltd.pepper.pepperminecart.protection;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import ltd.pepper.pepperminecart.event.CartBlockPlaceEvent;
import ltd.pepper.pepperminecart.event.CartBlockTakeOffEvent;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 领地保护：发出矿车语义事件（{@link CartBlockPlaceEvent} / {@link CartBlockTakeOffEvent}）
 * 并模拟原版 {@link BlockPlaceEvent} / {@link BlockBreakEvent}，兼容常规领地/保护插件。
 */
public final class BukkitEventProtection {

    private final BooleanSupplier respectProtection;

    public BukkitEventProtection(BooleanSupplier respectProtection) {
        this.respectProtection = Objects.requireNonNull(respectProtection, "respectProtection");
    }

    /** 放置方块到矿车；返回 {@code true} 表示被保护插件拒绝。 */
    public boolean denyPlace(Player player, Location location, @Nullable Minecart cart, Material material) {
        if (!respectProtection.getAsBoolean()) {
            return false;
        }
        if (player == null || location == null || location.getWorld() == null) {
            return true;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        ItemStack item = material != null && !material.isAir() && hand.getType() != material
                ? new ItemStack(material)
                : hand.asOne();
        Material eventMaterial = material != null && !material.isAir() ? material : item.getType();
        if (cart != null) {
            CartBlockPlaceEvent cartEvent = new CartBlockPlaceEvent(player, cart, eventMaterial);
            player.getServer().getPluginManager().callEvent(cartEvent);
            if (cartEvent.isCancelled()) {
                return true;
            }
        }
        Block block = location.getBlock();
        Block against = block.getRelative(BlockFace.DOWN);
        BlockPlaceEvent event = new BlockPlaceEvent(block, block.getState(), against, item, player, true,
                EquipmentSlot.HAND);
        player.getServer().getPluginManager().callEvent(event);
        return event.isCancelled() || !event.canBuild();
    }

    /** 从矿车取下方块；返回 {@code true} 表示被保护插件拒绝。 */
    public boolean denyTakeOff(Player player, Location location, @Nullable Minecart cart, Material material) {
        if (!respectProtection.getAsBoolean()) {
            return false;
        }
        if (player == null || location == null || location.getWorld() == null) {
            return true;
        }
        if (cart != null) {
            CartBlockTakeOffEvent cartEvent = new CartBlockTakeOffEvent(player, cart, material);
            player.getServer().getPluginManager().callEvent(cartEvent);
            if (cartEvent.isCancelled()) {
                return true;
            }
        }
        BlockBreakEvent event = new BlockBreakEvent(location.getBlock(), player);
        player.getServer().getPluginManager().callEvent(event);
        return event.isCancelled();
    }

    /** 右键使用会修改矿车状态或读写内容物的方块；返回 {@code true} 表示被保护插件拒绝。 */
    public boolean denyUse(Player player, Location location, @Nullable Minecart cart, Material material) {
        if (!respectProtection.getAsBoolean()) {
            return false;
        }
        if (player == null || location == null || location.getWorld() == null) {
            return true;
        }
        PlayerInteractEvent event = new PlayerInteractEvent(
                player, Action.RIGHT_CLICK_BLOCK, ItemStack.empty(), location.getBlock(), BlockFace.UP,
                EquipmentSlot.HAND);
        player.getServer().getPluginManager().callEvent(event);
        return event.useInteractedBlock() == Event.Result.DENY;
    }
}
