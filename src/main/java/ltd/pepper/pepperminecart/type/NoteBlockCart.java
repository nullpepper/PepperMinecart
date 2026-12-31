package ltd.pepper.pepperminecart.type;

import java.util.Set;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

/** 音符盒矿车：右键调音（0~24）并试音，驶过充能激活铁轨时按当前音高发声。 */
public final class NoteBlockCart implements CartType {

    public static final NamespacedKey ID = new NamespacedKey("pepperminecart", "note_block");

    private static final NamespacedKey NOTE_KEY = new NamespacedKey("pepperminecart", "note");
    private static final NamespacedKey COOLDOWN = new NamespacedKey("pepperminecart", "note-cooldown");
    private static final int NOTE_COUNT = 25;
    private static final int RAIL_COOLDOWN_TICKS = 10;

    @Override
    public NamespacedKey id() {
        return ID;
    }

    @Override
    public Set<Material> blocks() {
        return Set.of(Material.NOTE_BLOCK);
    }

    @Override
    public boolean handlesMove() {
        return true;
    }

    @Override
    public boolean onUse(ManagedCart cart, Player player) {
        int next = (note(cart.minecart()) + 1) % NOTE_COUNT;
        cart.minecart().getPersistentDataContainer().set(NOTE_KEY, PersistentDataType.INTEGER, next);
        playNote(cart.minecart(), next);
        return true;
    }

    @Override
    public void onMove(ManagedCart cart) {
        Minecart minecart = cart.minecart();
        if (cart.isCoolingDown(COOLDOWN) || !ActivatorRails.isPowered(minecart)) {
            return;
        }
        playNote(minecart, note(minecart));
        cart.startCooldown(COOLDOWN, RAIL_COOLDOWN_TICKS);
    }

    static int note(Minecart minecart) {
        int raw = minecart.getPersistentDataContainer().getOrDefault(NOTE_KEY, PersistentDataType.INTEGER, 0);
        return Math.floorMod(raw, NOTE_COUNT);
    }

    private static void playNote(Minecart minecart, int note) {
        float pitch = (float) Math.pow(2.0, (note - 12) / 12.0);
        Location loc = minecart.getLocation();
        minecart.getWorld().playSound(loc, Sound.BLOCK_NOTE_BLOCK_HARP, SoundCategory.RECORDS, 3.0F, pitch);
        try {
            minecart.getWorld().spawnParticle(Particle.NOTE, loc.clone().add(0, 1.2, 0), 0, note / 24.0, 0, 0, 1);
        } catch (RuntimeException ignored) {
            // 仅装饰粒子，测试环境或不支持粒子实现时忽略
        }
    }
}
