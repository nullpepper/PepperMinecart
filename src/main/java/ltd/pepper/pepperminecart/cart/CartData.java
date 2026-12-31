package ltd.pepper.pepperminecart.cart;

import java.util.List;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Minecart;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

/**
 * 插件写在矿车实体上的数据（PersistentDataContainer，随实体一起保存）。
 */
public final class CartData {

    static final String NAMESPACE = "pepperminecart";

    private static final NamespacedKey TYPE = new NamespacedKey(NAMESPACE, "cart-type");
    private static final NamespacedKey BLOCK_ITEM = new NamespacedKey(NAMESPACE, "item");

    private CartData() {
    }

    public static boolean isManaged(Minecart minecart) {
        return minecart.getPersistentDataContainer().has(TYPE);
    }

    /** 矿车类型 id；未受管或 id 已损坏时返回 null。 */
    public static @Nullable NamespacedKey type(Minecart minecart) {
        PersistentDataContainer data = minecart.getPersistentDataContainer();
        if (!data.has(TYPE, PersistentDataType.STRING)) {
            return null;
        }
        String id = data.get(TYPE, PersistentDataType.STRING);
        return id == null ? null : NamespacedKey.fromString(id);
    }

    public static @Nullable ItemStack blockItem(Minecart minecart) {
        byte[] bytes = minecart.getPersistentDataContainer().get(BLOCK_ITEM, PersistentDataType.BYTE_ARRAY);
        return bytes == null ? null : ItemStack.deserializeBytes(bytes);
    }

    static void write(Minecart minecart, NamespacedKey type, ItemStack blockItem) {
        minecart.getPersistentDataContainer().set(TYPE, PersistentDataType.STRING, type.toString());
        setBlockItem(minecart, blockItem);
    }

    static void setBlockItem(Minecart minecart, ItemStack blockItem) {
        minecart.getPersistentDataContainer().set(BLOCK_ITEM, PersistentDataType.BYTE_ARRAY, blockItem.serializeAsBytes());
    }

    static void clear(Minecart minecart, String typeNamespace) {
        PersistentDataContainer data = minecart.getPersistentDataContainer();
        for (NamespacedKey key : List.copyOf(data.getKeys())) {
            if (key.getNamespace().equals(NAMESPACE) || key.getNamespace().equals(typeNamespace)) {
                data.remove(key);
            }
        }
    }
}
