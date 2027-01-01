package ltd.pepper.pepperminecart.type;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import ltd.pepper.pepperminecart.config.PluginConfig;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.MenuType;
import org.jetbrains.annotations.Nullable;

/**
 * 铁砧：右键打开原版铁砧界面；按原版规则在生存模式下每次取走结果按几率受损，
 * 报废时直接消失并播放铁砧损毁音效。
 */
public final class AnvilCart implements CartType, Listener {

    public static final NamespacedKey ID = new NamespacedKey("pepperminecart", "anvil");

    private final PluginConfig config;
    private final Map<UUID, ManagedCart> openAnvils = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> resultClickTicks = new ConcurrentHashMap<>();

    public AnvilCart(PluginConfig config) {
        this.config = config;
    }

    @Override
    public NamespacedKey id() {
        return ID;
    }

    @Override
    public Set<Material> blocks() {
        return Set.of(Material.ANVIL, Material.CHIPPED_ANVIL, Material.DAMAGED_ANVIL);
    }

    @Override
    public boolean requiresUseProtection() {
        return true;
    }

    @Override
    public boolean onUse(ManagedCart cart, Player player) {
        UUID playerId = player.getUniqueId();
        if (cart.openMenu(player, MenuType.ANVIL, () -> closed(playerId, cart)) != null) {
            opened(player, cart);
        }
        return true;
    }

    void opened(Player player, ManagedCart cart) {
        openAnvils.put(player.getUniqueId(), cart);
    }

    private void closed(UUID playerId, ManagedCart cart) {
        if (openAnvils.remove(playerId, cart)) {
            resultClickTicks.remove(playerId);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        UUID playerId = event.getWhoClicked().getUniqueId();
        if (!openAnvils.containsKey(playerId)) {
            return;
        }
        if (event.getSlotType() == InventoryType.SlotType.RESULT) {
            resultClickTicks.put(playerId, Bukkit.getCurrentTick());
        } else {
            resultClickTicks.remove(playerId);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPrepare(PrepareAnvilEvent event) {
        if (!(event.getView().getPlayer() instanceof Player player)) {
            return;
        }
        UUID playerId = player.getUniqueId();
        ManagedCart cart = openAnvils.get(playerId);
        Integer clickTick = resultClickTicks.get(playerId);
        if (cart == null || clickTick == null || clickTick != Bukkit.getCurrentTick()) {
            return;
        }
        ItemStack firstInput = event.getInventory().getFirstItem();
        if (firstInput == null || firstInput.isEmpty()) {
            resultClickTicks.remove(playerId);
            resultTaken(cart, player);
        }
    }

    private void resultTaken(ManagedCart cart, Player player) {
        if (!config.anvilDamageEnabled() || player.getGameMode() == GameMode.CREATIVE
                || ThreadLocalRandom.current().nextDouble() >= config.anvilDamageChance()) {
            return;
        }
        ItemStack anvil = cart.blockItem();
        if (anvil == null) {
            return;
        }
        Material worn = worn(anvil.getType());
        if (worn != null) {
            cart.setBlockItem(anvil.withType(worn));
            return;
        }
        Location location = cart.minecart().getLocation();
        cart.removeBlock();
        location.getWorld().playSound(location, Sound.BLOCK_ANVIL_DESTROY, SoundCategory.BLOCKS, 1.0F, 1.0F);
    }

    private static @Nullable Material worn(Material anvil) {
        return switch (anvil) {
            case ANVIL -> Material.CHIPPED_ANVIL;
            case CHIPPED_ANVIL -> Material.DAMAGED_ANVIL;
            default -> null;
        };
    }
}
