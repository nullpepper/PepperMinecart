package ltd.pepper.pepperminecart.type;

import java.util.Map;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.inventory.MenuType;
import org.bukkit.inventory.view.builder.LocationInventoryViewBuilder;
import org.jetbrains.annotations.Nullable;

/** 工作站（工作台、砂轮、织布机……）：右键打开原版界面。 */
public final class WorkstationCart implements CartType {

    public static final NamespacedKey ID = new NamespacedKey("pepperminecart", "workstation");

    private static final Map<Material, MenuType.Typed<?, ? extends LocationInventoryViewBuilder<?>>> MENUS = Map.of(
            Material.CRAFTING_TABLE, MenuType.CRAFTING,
            Material.GRINDSTONE, MenuType.GRINDSTONE,
            Material.LOOM, MenuType.LOOM,
            Material.CARTOGRAPHY_TABLE, MenuType.CARTOGRAPHY_TABLE,
            Material.SMITHING_TABLE, MenuType.SMITHING,
            Material.STONECUTTER, MenuType.STONECUTTER,
            Material.ENCHANTING_TABLE, MenuType.ENCHANTMENT
    );

    @Override
    public NamespacedKey id() {
        return ID;
    }

    @Override
    public Set<Material> blocks() {
        return MENUS.keySet();
    }

    @Override
    public boolean onUse(ManagedCart cart, Player player) {
        MenuType.Typed<?, ? extends LocationInventoryViewBuilder<?>> menu = menuFor(cart.blockType());
        if (menu == null) {
            return false;
        }
        cart.openMenu(player, menu);
        return true;
    }

    static @Nullable MenuType.Typed<?, ? extends LocationInventoryViewBuilder<?>> menuFor(Material block) {
        return MENUS.get(block);
    }
}
