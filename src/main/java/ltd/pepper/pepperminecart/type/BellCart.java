package ltd.pepper.pepperminecart.type;

import java.util.Set;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;

/** 钟矿车：右键敲响或驶过充能激活铁轨时自动鸣钟（报站铃 / 列车鸣笛）。 */
public final class BellCart implements CartType {

    public static final NamespacedKey ID = new NamespacedKey("pepperminecart", "bell");

    private static final NamespacedKey COOLDOWN = new NamespacedKey("pepperminecart", "bell-cooldown");
    private static final int RAIL_COOLDOWN_TICKS = 20;

    @Override
    public NamespacedKey id() {
        return ID;
    }

    @Override
    public Set<Material> blocks() {
        return Set.of(Material.BELL);
    }

    @Override
    public boolean handlesMove() {
        return true;
    }

    @Override
    public boolean onUse(ManagedCart cart, Player player) {
        ring(cart.minecart());
        return true;
    }

    @Override
    public void onMove(ManagedCart cart) {
        Minecart minecart = cart.minecart();
        if (cart.isCoolingDown(COOLDOWN) || !ActivatorRails.isPowered(minecart)) {
            return;
        }
        ring(minecart);
        cart.startCooldown(COOLDOWN, RAIL_COOLDOWN_TICKS);
    }

    private static void ring(Minecart minecart) {
        minecart.getWorld().playSound(minecart.getLocation(), Sound.BLOCK_BELL_USE, SoundCategory.BLOCKS, 2.0F, 1.0F);
    }
}
