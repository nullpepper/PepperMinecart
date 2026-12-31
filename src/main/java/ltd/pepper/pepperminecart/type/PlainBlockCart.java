package ltd.pepper.pepperminecart.type;

import java.util.Set;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;

/** 没有专门类型的方块：仅在矿车上显示、可取下、被破坏时掉落。 */
public final class PlainBlockCart implements CartType {

    public static final NamespacedKey ID = new NamespacedKey("pepperminecart", "generic");

    @Override
    public NamespacedKey id() {
        return ID;
    }

    @Override
    public Set<Material> blocks() {
        return Set.of();
    }
}
