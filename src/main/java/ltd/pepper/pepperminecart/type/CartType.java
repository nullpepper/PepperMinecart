package ltd.pepper.pepperminecart.type;

import java.util.Set;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockDataMeta;
import org.jetbrains.annotations.Nullable;

/**
 * 封闭的内置矿车类型集合：描述方块放到矿车上之后的行为。
 */
public sealed interface CartType
        permits PlainBlockCart, WorkstationCart, AnvilCart, ContainerCart, VanillaMinecartCart,
                EnderChestCart, NoteBlockCart, BellCart, JukeboxCart, ComposterCart, CampfireCart, CakeCart {

    NamespacedKey id();

    Set<Material> blocks();

    default void onPlaced(ManagedCart cart, Player player) {
    }

    default boolean onUse(ManagedCart cart, Player player) {
        return false;
    }

    /** 右键使用是否会修改矿车状态或读写内容物，需要经过领地保护校验。 */
    default boolean requiresUseProtection() {
        return false;
    }

    default boolean canTakeOff(ManagedCart cart, Player player) {
        return true;
    }

    default @Nullable ItemStack takeOff(ManagedCart cart) {
        return cart.blockItem();
    }

    default void onDestroyed(ManagedCart cart, EntityRemoveEvent.Cause cause) {
        ItemStack block = cart.blockItem();
        if (block != null && !block.isEmpty()) {
            cart.dropItem(block);
        }
    }

    /** 是否需要接收 {@link #onMove}；返回 {@code false} 的类型在移动热路径上直接零分配早退。 */
    default boolean handlesMove() {
        return false;
    }

    default void onMove(ManagedCart cart) {
    }

    default @Nullable BlockData displayBlock(ManagedCart cart, ItemStack blockItem) {
        return displayBlock(blockItem);
    }

    default @Nullable BlockData displayBlock(ItemStack blockItem) {
        Material material = blockItem.getType();
        if (!material.isBlock()) {
            return null;
        }
        if (blockItem.getItemMeta() instanceof BlockDataMeta meta && meta.hasBlockData()) {
            return meta.getBlockData(material);
        }
        return material.createBlockData();
    }

    default @Nullable ItemStack nativeBlock(Minecart minecart) {
        return null;
    }
}
