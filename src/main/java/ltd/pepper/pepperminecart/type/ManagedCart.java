package ltd.pepper.pepperminecart.type;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MenuType;
import org.bukkit.inventory.view.builder.LocationInventoryViewBuilder;
import org.jetbrains.annotations.Nullable;

/**
 * 载着方块的矿车视图：封装 PDC 方块读写、界面绑定与实体转换。
 */
public interface ManagedCart {

    Minecart minecart();

    CartType type();

    @Nullable ItemStack blockItem();

    Material blockType();

    void setBlockItem(ItemStack blockItem);

    void removeBlock();

    boolean dropItem(ItemStack item);

    default @Nullable InventoryView openMenu(Player player, MenuType.Typed<?, ? extends LocationInventoryViewBuilder<?>> menu) {
        return openMenu(player, menu, null);
    }

    @Nullable InventoryView openMenu(Player player, MenuType.Typed<?, ? extends LocationInventoryViewBuilder<?>> menu,
                                     @Nullable Runnable onClose);

    @Nullable InventoryView openInventory(Player player, Inventory inventory, @Nullable Runnable onClose);

    <T extends Minecart> T convertTo(Class<T> minecartClass);

    boolean isCoolingDown(NamespacedKey key);

    void startCooldown(NamespacedKey key, int ticks);
}
