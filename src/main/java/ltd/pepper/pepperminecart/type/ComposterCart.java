package ltd.pepper.pepperminecart.type;

import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.DoubleSupplier;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Levelled;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.jetbrains.annotations.Nullable;

/**
 * 堆肥桶矿车：右键喂入可堆肥物品累积层数（0~7，实时同步展示方块高度），
 * 满 7 层时右键收获 1 个骨粉并归零，无库存界面。
 */
public final class ComposterCart implements CartType {

    public static final NamespacedKey ID = new NamespacedKey("pepperminecart", "composter");

    private static final NamespacedKey LEVEL_KEY = new NamespacedKey("pepperminecart", "compost-level");
    private static final int MAX_LEVEL = 7;

    private final DoubleSupplier random;

    public ComposterCart() {
        this(() -> ThreadLocalRandom.current().nextDouble());
    }

    ComposterCart(DoubleSupplier random) {
        this.random = random;
    }

    @Override
    public NamespacedKey id() {
        return ID;
    }

    @Override
    public Set<Material> blocks() {
        return Set.of(Material.COMPOSTER);
    }

    @Override
    public @Nullable BlockData displayBlock(ManagedCart cart, ItemStack blockItem) {
        BlockData data = displayBlock(blockItem);
        if (data instanceof Levelled levelled) {
            levelled.setLevel(Math.min(levelled.getMaximumLevel(), level(cart.minecart())));
        }
        return data;
    }

    @Override
    public boolean requiresUseProtection() {
        return true;
    }

    @Override
    public boolean onUse(ManagedCart cart, Player player) {
        Minecart minecart = cart.minecart();
        int current = level(minecart);
        Location loc = minecart.getLocation();
        if (current >= MAX_LEVEL) {
            setLevel(minecart, 0);
            cart.dropItem(new ItemStack(Material.BONE_MEAL));
            minecart.getWorld().playSound(loc, Sound.BLOCK_COMPOSTER_EMPTY, SoundCategory.BLOCKS, 1.0F, 1.0F);
            return true;
        }
        ItemStack hand = player.getInventory().getItemInMainHand();
        if (hand.isEmpty() || !hand.getType().isCompostable()) {
            return false;
        }
        float chance = hand.getType().getCompostChance();
        if (player.getGameMode() != GameMode.CREATIVE) {
            player.getInventory().setItemInMainHand(hand.getAmount() > 1 ? hand.asQuantity(hand.getAmount() - 1) : null);
        }
        if (random.getAsDouble() < chance) {
            int next = Math.min(MAX_LEVEL, current + 1);
            setLevel(minecart, next);
            Sound sound = next >= MAX_LEVEL ? Sound.BLOCK_COMPOSTER_READY : Sound.BLOCK_COMPOSTER_FILL_SUCCESS;
            minecart.getWorld().playSound(loc, sound, SoundCategory.BLOCKS, 1.0F, 1.0F);
        } else {
            minecart.getWorld().playSound(loc, Sound.BLOCK_COMPOSTER_FILL, SoundCategory.BLOCKS, 1.0F, 1.0F);
        }
        return true;
    }

    static int level(Minecart minecart) {
        int raw = minecart.getPersistentDataContainer().getOrDefault(LEVEL_KEY, PersistentDataType.INTEGER, 0);
        return Math.max(0, Math.min(MAX_LEVEL, raw));
    }

    private static void setLevel(Minecart minecart, int level) {
        minecart.getPersistentDataContainer().set(LEVEL_KEY, PersistentDataType.INTEGER, level);
        if (minecart.getDisplayBlockData() instanceof Levelled levelled) {
            levelled.setLevel(level);
            minecart.setDisplayBlockData(levelled);
        }
    }
}
