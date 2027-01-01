package ltd.pepper.pepperminecart.type;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.Tag;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

/**
 * 容器方块（木桶、投掷器、陷阱箱、合成器、潜影盒）：右键打开原版界面，内容保存在矿车的方块物品里。
 *
 * <p>潜影盒取下时原样携带内容物；其余容器必须先清空内容后才允许取下，避免产生带 NBT 的非原版容器物品
 * 以及逐件掉落带来的半交付中间态。</p>
 */
public sealed class ContainerCart implements CartType permits DispenserCart {

    public static final NamespacedKey ID = new NamespacedKey("pepperminecart", "container");

    private final NamespacedKey id;
    private final Set<Material> blocks;
    private final Map<UUID, Inventory> openInventories = new ConcurrentHashMap<>();

    public ContainerCart() {
        this(ID, defaultBlocks());
    }

    protected ContainerCart(NamespacedKey id, Set<Material> blocks) {
        this.id = id;
        this.blocks = Set.copyOf(blocks);
    }

    private static Set<Material> defaultBlocks() {
        Set<Material> blocks = new HashSet<>(Tag.SHULKER_BOXES.getValues());
        blocks.addAll(Set.of(Material.BARREL, Material.TRAPPED_CHEST, Material.DROPPER, Material.CRAFTER));
        return blocks;
    }

    @Override
    public NamespacedKey id() {
        return id;
    }

    @Override
    public Set<Material> blocks() {
        return blocks;
    }

    @Override
    public boolean requiresUseProtection() {
        return true;
    }

    @Override
    public boolean onUse(ManagedCart cart, Player player) {
        UUID cartId = cart.minecart().getUniqueId();
        Inventory inventory = openInventories.get(cartId);
        boolean firstViewer = inventory == null;
        if (inventory == null) {
            inventory = loadInventory(cart);
            if (inventory == null) {
                return false;
            }
        }
        Inventory shared = inventory;
        if (cart.openInventory(player, shared, () -> closed(cart, shared, player)) != null) {
            openInventories.put(cartId, shared);
            if (firstViewer) {
                playContainerSound(cart, true);
            }
        }
        return true;
    }

    private void closed(ManagedCart cart, Inventory inventory, Player player) {
        save(cart, inventory);
        boolean lastViewer = inventory.getViewers().stream().allMatch(viewer -> viewer.equals(player));
        if (lastViewer && openInventories.remove(cart.minecart().getUniqueId(), inventory)) {
            playContainerSound(cart, false);
        }
    }

    @Override
    public boolean canTakeOff(ManagedCart cart, Player player) {
        if (Tag.SHULKER_BOXES.isTagged(cart.blockType())) {
            return true;
        }
        if (hasContents(cart)) {
            player.sendMessage("容器非空，请先清空后再取下");
            return false;
        }
        return true;
    }

    @Override
    public @Nullable ItemStack takeOff(ManagedCart cart) {
        if (!Tag.SHULKER_BOXES.isTagged(cart.blockType()) && hasContents(cart)) {
            return null;
        }
        return cart.blockItem();
    }

    @Override
    public void onDestroyed(ManagedCart cart, EntityRemoveEvent.Cause cause) {
        ItemStack block = cart.blockItem();
        if (block == null || block.isEmpty()) {
            return;
        }
        if (Tag.SHULKER_BOXES.isTagged(block.getType())) {
            cart.dropItem(block);
            return;
        }
        for (ItemStack content : BlockItems.nonEmptyContents(block)) {
            cart.dropItem(content);
        }
        cart.dropItem(BlockItems.withContents(block, new ItemStack[0]));
    }

    private boolean hasContents(ManagedCart cart) {
        Inventory open = openInventories.get(cart.minecart().getUniqueId());
        if (open != null) {
            return !BlockItems.nonEmpty(open.getContents()).isEmpty();
        }
        ItemStack block = cart.blockItem();
        return block != null && !BlockItems.nonEmptyContents(block).isEmpty();
    }

    protected @Nullable Inventory inventory(ManagedCart cart) {
        Inventory open = openInventories.get(cart.minecart().getUniqueId());
        return open != null ? open : loadInventory(cart);
    }

    protected void save(ManagedCart cart, Inventory inventory) {
        ItemStack block = cart.blockItem();
        if (block != null) {
            cart.setBlockItem(BlockItems.withContents(block, inventory.getContents()));
        }
    }

    private static @Nullable Inventory loadInventory(ManagedCart cart) {
        ItemStack block = cart.blockItem();
        InventoryType type = block == null ? null : BlockItems.inventoryType(block);
        if (type == null) {
            return null;
        }
        Inventory inventory = Bukkit.createInventory(null, type, title(block));
        inventory.setContents(BlockItems.contents(block));
        return inventory;
    }

    private static Component title(ItemStack block) {
        ItemMeta meta = block.getItemMeta();
        return meta != null && meta.hasCustomName() ? meta.customName() : Component.translatable(block.getType());
    }

    private static void playContainerSound(ManagedCart cart, boolean opening) {
        Material block = cart.blockType();
        Sound sound;
        if (block == Material.BARREL) {
            sound = opening ? Sound.BLOCK_BARREL_OPEN : Sound.BLOCK_BARREL_CLOSE;
        } else if (block == Material.TRAPPED_CHEST) {
            sound = opening ? Sound.BLOCK_CHEST_OPEN : Sound.BLOCK_CHEST_CLOSE;
        } else if (Tag.SHULKER_BOXES.isTagged(block)) {
            sound = opening ? Sound.BLOCK_SHULKER_BOX_OPEN : Sound.BLOCK_SHULKER_BOX_CLOSE;
        } else {
            return;
        }
        float pitch = 0.9F + ThreadLocalRandom.current().nextFloat() * 0.1F;
        cart.minecart().getWorld().playSound(cart.minecart().getLocation(), sound, SoundCategory.BLOCKS, 0.5F, pitch);
    }
}
