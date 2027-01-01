package ltd.pepper.pepperminecart.type;

import java.util.Set;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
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
    public boolean requiresUseProtection() {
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
        Sound instrument = instrumentUnder(loc.getBlock());
        minecart.getWorld().playSound(loc, instrument, SoundCategory.RECORDS, 3.0F, pitch);
        try {
            minecart.getWorld().spawnParticle(Particle.NOTE, loc.clone().add(0, 1.2, 0), 0, note / 24.0, 0, 0, 1);
        } catch (RuntimeException ignored) {
            // 仅装饰粒子，测试环境或不支持粒子实现时忽略
        }
    }

    static Sound instrumentUnder(Block railBlock) {
        Material under = railBlock.getRelative(BlockFace.DOWN).getType();
        if (Tag.PLANKS.isTagged(under) || Tag.LOGS.isTagged(under)) {
            return Sound.BLOCK_NOTE_BLOCK_BASS;
        }
        if (Tag.SAND.isTagged(under)) {
            return Sound.BLOCK_NOTE_BLOCK_SNARE;
        }
        if (Tag.WOOL.isTagged(under)) {
            return Sound.BLOCK_NOTE_BLOCK_GUITAR;
        }
        return switch (under) {
            case STONE, COBBLESTONE, DEEPSLATE, OBSIDIAN, NETHERRACK -> Sound.BLOCK_NOTE_BLOCK_BASEDRUM;
            case GLASS, TINTED_GLASS, SEA_LANTERN -> Sound.BLOCK_NOTE_BLOCK_HAT;
            case GOLD_BLOCK -> Sound.BLOCK_NOTE_BLOCK_BELL;
            case CLAY -> Sound.BLOCK_NOTE_BLOCK_FLUTE;
            case PACKED_ICE, BLUE_ICE -> Sound.BLOCK_NOTE_BLOCK_CHIME;
            case BONE_BLOCK -> Sound.BLOCK_NOTE_BLOCK_XYLOPHONE;
            case IRON_BLOCK -> Sound.BLOCK_NOTE_BLOCK_IRON_XYLOPHONE;
            default -> Sound.BLOCK_NOTE_BLOCK_HARP;
        };
    }
}
