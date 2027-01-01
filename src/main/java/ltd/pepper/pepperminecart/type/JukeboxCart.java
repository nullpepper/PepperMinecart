package ltd.pepper.pepperminecart.type;

import java.util.Locale;
import java.util.Set;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

/**
 * 唱片机矿车：手持唱片右键放入并将音乐绑定到矿车实体随车播放，再次右键取出；
 * 取下前须先取出唱片，摧毁时自动停音并分别掉落唱片与空唱片机。
 */
public final class JukeboxCart implements CartType {

    public static final NamespacedKey ID = new NamespacedKey("pepperminecart", "jukebox");

    private static final NamespacedKey DISC_KEY = new NamespacedKey("pepperminecart", "disc");

    @Override
    public NamespacedKey id() {
        return ID;
    }

    @Override
    public Set<Material> blocks() {
        return Set.of(Material.JUKEBOX);
    }

    @Override
    public boolean requiresUseProtection() {
        return true;
    }

    @Override
    public boolean onUse(ManagedCart cart, Player player) {
        Minecart minecart = cart.minecart();
        ItemStack current = disc(minecart);
        if (current != null) {
            eject(cart, current, player);
            return true;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.isEmpty() || !hand.getType().isRecord()) {
            return false;
        }
        ItemStack inserted = hand.asOne();
        if (player.getGameMode() != GameMode.CREATIVE) {
            player.getInventory().setItemInMainHand(hand.getAmount() > 1 ? hand.asQuantity(hand.getAmount() - 1) : null);
        }
        setDisc(minecart, inserted);
        String soundKey = soundKeyFor(inserted.getType());
        if (soundKey != null) {
            try {
                minecart.getWorld().playSound(minecart, soundKey, SoundCategory.RECORDS, 4.0F, 1.0F);
            } catch (RuntimeException ignored) {
                minecart.getWorld().playSound(minecart.getLocation(), soundKey, SoundCategory.RECORDS, 4.0F, 1.0F);
            }
        }
        return true;
    }

    @Override
    public boolean canTakeOff(ManagedCart cart, Player player) {
        if (hasDisc(cart.minecart())) {
            player.sendMessage("唱片机内还有唱片，请先右键取出后再取下");
            return false;
        }
        return true;
    }

    @Override
    public @Nullable ItemStack takeOff(ManagedCart cart) {
        if (hasDisc(cart.minecart())) {
            return null;
        }
        return cart.blockItem();
    }

    @Override
    public void onDestroyed(ManagedCart cart, EntityRemoveEvent.Cause cause) {
        Minecart minecart = cart.minecart();
        ItemStack current = disc(minecart);
        if (current != null) {
            stopMusic(minecart, current.getType());
            clearDisc(minecart);
            cart.dropItem(current);
        }
        ItemStack block = cart.blockItem();
        if (block != null && !block.isEmpty()) {
            cart.dropItem(block);
        }
    }

    static boolean hasDisc(Minecart minecart) {
        return minecart.getPersistentDataContainer().has(DISC_KEY, PersistentDataType.BYTE_ARRAY);
    }

    static @Nullable ItemStack disc(Minecart minecart) {
        byte[] bytes = minecart.getPersistentDataContainer().get(DISC_KEY, PersistentDataType.BYTE_ARRAY);
        return bytes == null ? null : ItemStack.deserializeBytes(bytes);
    }

    private static void setDisc(Minecart minecart, ItemStack disc) {
        minecart.getPersistentDataContainer().set(DISC_KEY, PersistentDataType.BYTE_ARRAY, disc.serializeAsBytes());
    }

    private static void clearDisc(Minecart minecart) {
        minecart.getPersistentDataContainer().remove(DISC_KEY);
    }

    private static final double STOP_SOUND_RADIUS_SQUARED = 96.0 * 96.0;

    private static void eject(ManagedCart cart, ItemStack disc, Player player) {
        Minecart minecart = cart.minecart();
        var leftovers = player.getInventory().addItem(disc.clone());
        if (!leftovers.isEmpty()) {
            boolean allDropped = true;
            for (ItemStack leftover : leftovers.values()) {
                if (!cart.dropItem(leftover)) {
                    allDropped = false;
                }
            }
            if (!allDropped) {
                setDisc(minecart, disc);
                player.sendMessage("背包已满且无法掉落唱片，已保留在唱片机内");
                return;
            }
        }
        stopMusic(minecart, disc.getType());
        clearDisc(minecart);
    }

    private static void stopMusic(Minecart minecart, Material discType) {
        String soundKey = soundKeyFor(discType);
        if (soundKey == null) {
            return;
        }
        var origin = minecart.getLocation();
        for (Player viewer : minecart.getWorld().getPlayers()) {
            if (viewer.getLocation().distanceSquared(origin) > STOP_SOUND_RADIUS_SQUARED) {
                continue;
            }
            try {
                viewer.stopSound(soundKey, SoundCategory.RECORDS);
            } catch (RuntimeException ignored) {
                // 测试环境未实现 stopSound 时忽略
            }
        }
    }

    static @Nullable String soundKeyFor(Material material) {
        String name = material.name();
        if (!name.startsWith("MUSIC_DISC_")) {
            return null;
        }
        return "minecraft:music_disc." + name.substring("MUSIC_DISC_".length()).toLowerCase(Locale.ROOT);
    }
}
