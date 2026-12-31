package ltd.pepper.pepperminecart.cart;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import ltd.pepper.pepperminecart.config.PluginConfig;
import ltd.pepper.pepperminecart.cooldown.InteractionCooldown;
import ltd.pepper.pepperminecart.protection.BukkitEventProtection;
import ltd.pepper.pepperminecart.type.CartType;
import ltd.pepper.pepperminecart.type.ManagedCart;
import ltd.pepper.pepperminecart.type.PlainBlockCart;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.SoundCategory;
import org.bukkit.SoundGroup;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.RideableMinecart;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

/**
 * 载着方块的矿车的完整生命周期：放上、使用、取下、摧毁与界面巡检。
 */
public final class CartManager {

    private final Plugin plugin;
    private final PluginConfig config;
    private final CartMenus menus;
    private final BukkitEventProtection protection;
    private final InteractionCooldown cooldown;
    private final PlainBlockCart defaultType;

    private final List<CartType> allTypes;
    private final Map<NamespacedKey, CartType> typesById = new HashMap<>();
    private final Map<Material, CartType> typesByBlock = new HashMap<>();

    /** Bukkit 会在一次交互中同步派发保护、关界面和生成物品等事件。 */
    private final Set<UUID> interacting = new HashSet<>();
    /** 交付物品的生成事件可能移除矿车；此时不能再由销毁路径掉落一次。 */
    private final Set<UUID> delivering = new HashSet<>();
    private @Nullable BukkitTask tickTask;

    public CartManager(Plugin plugin, PluginConfig config, CartMenus menus, BukkitEventProtection protection,
                       InteractionCooldown cooldown, PlainBlockCart defaultType, List<CartType> builtinTypes) {
        this.plugin = plugin;
        this.config = config;
        this.menus = menus;
        this.protection = protection;
        this.cooldown = cooldown;
        this.defaultType = defaultType;
        this.allTypes = List.copyOf(builtinTypes);
        for (CartType type : this.allTypes) {
            typesById.put(type.id(), type);
            for (Material block : type.blocks()) {
                typesByBlock.put(block, type);
            }
        }
    }

    public void start() {
        tickTask = plugin.getServer().getScheduler().runTaskTimer(plugin, menus::tick, 1L, 1L);
    }

    public void shutdown() {
        if (tickTask != null) {
            tickTask.cancel();
            tickTask = null;
        }
        menus.closeEverything();
    }

    public @Nullable ManagedCart getCart(Minecart minecart) {
        return find(minecart);
    }

    public @Nullable CartType getCartTypeForBlock(Material block) {
        return block == null ? null : typesByBlock.get(block);
    }

    // ---- 查找 ----

    @Nullable ManagedCartImpl find(Minecart minecart) {
        if (!CartData.isManaged(minecart)) {
            return null;
        }
        CartType type = typesById.get(CartData.type(minecart));
        if (type == null) {
            type = Objects.requireNonNullElse(typeForVanillaCart(minecart), defaultType);
        }
        return new ManagedCartImpl(this, minecart, type);
    }

    @Nullable ManagedCartImpl findVanillaCart(Minecart minecart) {
        CartType type = typeForVanillaCart(minecart);
        return type == null ? null : new ManagedCartImpl(this, minecart, type);
    }

    private @Nullable CartType typeForVanillaCart(Minecart minecart) {
        for (CartType type : allTypes) {
            if (type.nativeBlock(minecart) != null) {
                return type;
            }
        }
        return null;
    }

    /** 同一辆车的同步嵌套点击不能重复扣除或交付，其他矿车不受影响。 */
    boolean interact(Player player, Minecart minecart) {
        UUID id = minecart.getUniqueId();
        if (!minecart.isValid() || delivering.contains(id) || !interacting.add(id)) {
            return true;
        }
        try {
            ManagedCartImpl cart = find(minecart);
            if (!player.isSneaking()) {
                return cart != null && use(player, cart);
            }
            if (cart == null) {
                cart = findVanillaCart(minecart);
            }
            return cart == null ? place(player, minecart) : takeOff(player, cart);
        } finally {
            interacting.remove(id);
        }
    }

    // ---- 放上方块 ----

    private boolean place(Player player, Minecart minecart) {
        ItemStack hand = player.getInventory().getItemInMainHand().clone();
        Material material = hand.getType();
        if (!canCarryBlock(minecart) || material.isAir() || !material.isBlock() || !config.isBlockAllowed(material)) {
            return false;
        }
        ItemStack block = hand.asOne();
        CartType type = Objects.requireNonNullElse(typesByBlock.get(material), defaultType);
        Location location = minecart.getLocation();
        if (protection.denyPlace(player, location, minecart, material)) {
            return false;
        }
        // 保护事件可能同步修改主手或矿车，不能用旧快照覆盖回调的改动。
        if (!stillAt(minecart, location) || !canCarryBlock(minecart)
                || !hand.equals(player.getInventory().getItemInMainHand())) {
            return true;
        }
        if (!cooldown.tryUse(player)) {
            return true;
        }

        boolean consumed = player.getGameMode() != GameMode.CREATIVE;
        ItemStack remainder = consumed ? consumeOne(player, hand) : null;
        ManagedCartImpl cart = new ManagedCartImpl(this, minecart, type);
        try {
            CartData.write(minecart, type.id(), block);
            cart.showBlock(block);
            type.onPlaced(cart, player);
        } catch (RuntimeException e) {
            if (!cart.minecart().isValid()) {
                plugin.getLogger().log(Level.WARNING, "放置回调出错，矿车已移除，跳过退款", e);
                return true;
            }
            try {
                if (!(cart.minecart() instanceof RideableMinecart)) {
                    cart.convertTo(RideableMinecart.class);
                }
                cart.removeBlock();
            } catch (RuntimeException rollbackFailure) {
                e.addSuppressed(rollbackFailure);
                plugin.getLogger().log(Level.WARNING, "放置失败且无法还原空矿车，保留现有矿车和方块", e);
                return true;
            }
            if (consumed) {
                refundHand(player, hand, remainder);
            }
            plugin.getLogger().log(Level.WARNING, "放置方块到矿车 " + minecart.getUniqueId() + " 时出错，已回滚", e);
            return false;
        }

        if (config.soundPlace()) {
            playBlockSound(cart.minecart().getLocation(), block, true);
        }
        return true;
    }

    private static boolean stillAt(Minecart minecart, Location checked) {
        if (!minecart.isValid()) {
            return false;
        }
        Location now = minecart.getLocation();
        return now.getWorld() == checked.getWorld()
                && now.getBlockX() == checked.getBlockX()
                && now.getBlockY() == checked.getBlockY()
                && now.getBlockZ() == checked.getBlockZ();
    }

    private static boolean canCarryBlock(Minecart minecart) {
        return minecart instanceof RideableMinecart
                && !CartData.isManaged(minecart)
                && minecart.getPassengers().isEmpty()
                && !showsBlock(minecart);
    }

    private static boolean showsBlock(Minecart minecart) {
        BlockData display = minecart.getDisplayBlockData();
        return display != null && !display.getMaterial().isAir();
    }

    private static @Nullable ItemStack consumeOne(Player player, ItemStack hand) {
        ItemStack remainder = hand.getAmount() > 1 ? hand.asQuantity(hand.getAmount() - 1) : null;
        player.getInventory().setItemInMainHand(remainder);
        return remainder;
    }

    private static void refundHand(Player player, ItemStack hand, @Nullable ItemStack remainder) {
        ItemStack current = player.getInventory().getItemInMainHand();
        boolean handUntouched = remainder == null
                ? current.isEmpty()
                : current.isSimilar(remainder) && current.getAmount() == remainder.getAmount();
        if (handUntouched) {
            player.getInventory().setItemInMainHand(hand);
            return;
        }
        for (ItemStack leftover : player.getInventory().addItem(hand.asOne()).values()) {
            player.getWorld().dropItem(player.getLocation(), leftover);
        }
    }

    // ---- 使用（打开界面等） ----

    private boolean use(Player player, ManagedCartImpl cart) {
        Minecart minecart = cart.minecart();
        if (!(minecart instanceof RideableMinecart)) {
            return cart.type().onUse(cart, player);
        }
        if (!cooldown.tryUse(player)) {
            return true;
        }
        return cart.type().onUse(cart, player);
    }

    private record InteractionTarget(Minecart entity, Location location, boolean managed,
                                     @Nullable NamespacedKey typeId, Material material) {
        InteractionTarget(ManagedCartImpl cart) {
            this(cart.minecart(), cart.minecart().getLocation(), CartData.isManaged(cart.minecart()),
                    CartData.type(cart.minecart()), cart.blockType());
        }

        boolean stillMatches(CartManager manager, ManagedCartImpl cart) {
            if (entity != cart.minecart() || !stillAt(entity, location)
                    || managed != CartData.isManaged(entity) || !Objects.equals(typeId, CartData.type(entity))) {
                return false;
            }
            ManagedCartImpl current = managed ? manager.find(entity) : manager.findVanillaCart(entity);
            return current != null && current.type() == cart.type() && current.blockType() == material;
        }

        boolean canStillTakeOff(CartManager manager, ManagedCartImpl cart) {
            return stillMatches(manager, cart) && entity.getPassengers().isEmpty();
        }
    }

    // ---- 取下方块 ----

    private boolean takeOff(Player player, ManagedCartImpl cart) {
        Minecart minecart = cart.minecart();
        InteractionTarget target = new InteractionTarget(cart);
        if (!cart.type().canTakeOff(cart, player)) {
            return false;
        }
        if (!minecart.getPassengers().isEmpty()) {
            player.sendMessage("矿车上有人乘坐，无法取下");
            return true;
        }
        if (protection.denyTakeOff(player, target.location(), minecart, target.material())
                || !target.canStillTakeOff(this, cart)
                || !cooldown.tryUse(player)) {
            return true;
        }

        // 关闭界面会同步执行写回回调，写回后再确认矿车与容器仍满足取下条件。
        if (menus.closeAll(minecart) && (!target.canStillTakeOff(this, cart) || !cart.type().canTakeOff(cart, player))) {
            return true;
        }
        ItemStack block;
        try {
            block = cart.type().takeOff(cart);
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "矿车 " + minecart.getUniqueId() + " 的取下回调出错，已保持原样", e);
            player.sendMessage("取下矿车方块时出错，矿车保持原样");
            return true;
        }
        if (block == null || block.isEmpty()) {
            if (cart.minecart().isValid()) {
                plugin.getLogger().warning("矿车 " + minecart.getUniqueId() + " 没有可取下的方块物品（数据损坏？），已保持原样");
            }
            return true;
        }

        Minecart destination = cart.minecart();
        if (!destination.isValid()) {
            return true;
        }
        Location location = destination.getLocation();
        ItemStack undelivered;
        delivering.add(destination.getUniqueId());
        try {
            undelivered = deliver(player, block, plugin.getLogger(), destination.getUniqueId());
        } finally {
            delivering.remove(destination.getUniqueId());
        }
        if (undelivered != null) {
            if (!destination.isValid()) {
                plugin.getLogger().warning("交付失败且矿车 " + destination.getUniqueId() + " 已被移除，无法放回 " + undelivered);
                return true;
            }
            if (CartData.isManaged(destination)) {
                CartData.setBlockItem(destination, undelivered);
            } else {
                CartData.write(destination, cart.type().id(), undelivered);
            }
            if (undelivered.getType().isBlock()) {
                cart.showBlock(undelivered);
                if (destination != minecart && destination instanceof RideableMinecart && !showsBlock(destination)) {
                    new ManagedCartImpl(this, destination, defaultType).showBlock(undelivered);
                }
            }
            plugin.getLogger().warning("矿车 " + destination.getUniqueId() + " 交付失败，未交付的部分已放回矿车");
            player.sendMessage("交付矿车方块失败，未交付的物品已放回矿车");
            return true;
        }
        cart.removeBlock();
        if (config.soundTakeOff() && block.getType().isBlock()) {
            playBlockSound(location, block, false);
        }
        return true;
    }

    /** 与原版 /give 一致：先放进背包，放不下的掉在玩家脚下；返回仍未交付的部分（全部交付返回 null）。 */
    private static @Nullable ItemStack deliver(Player player, ItemStack item, Logger logger, UUID cartId) {
        ItemStack undelivered = null;
        Map<Integer, ItemStack> leftovers;
        try {
            leftovers = player.getInventory().addItem(item.clone());
        } catch (RuntimeException e) {
            logger.log(Level.WARNING, "矿车 " + cartId + " 的取下入包抛出异常", e);
            return item;
        }
        for (ItemStack leftover : leftovers.values()) {
            boolean delivered = false;
            try {
                var dropped = player.getWorld().dropItem(player.getLocation(), leftover);
                delivered = dropped != null && dropped.isValid();
            } catch (RuntimeException e) {
                logger.log(Level.WARNING, "矿车 " + cartId + " 的取下溢出掉落抛出异常", e);
            }
            if (delivered) {
                continue;
            }
            if (undelivered == null) {
                undelivered = leftover.clone();
            } else {
                undelivered.setAmount(undelivered.getAmount() + leftover.getAmount());
            }
        }
        return undelivered;
    }

    private static void playBlockSound(Location location, ItemStack block, boolean placing) {
        SoundGroup sounds = block.getType().createBlockData().getSoundGroup();
        float volume = (sounds.getVolume() + 1.0F) / 2.0F;
        float pitch = sounds.getPitch() * 0.8F;
        location.getWorld().playSound(location, placing ? sounds.getPlaceSound() : sounds.getBreakSound(),
                SoundCategory.BLOCKS, volume, pitch);
    }

    // ---- 矿车移除 ----

    void onRemoved(Minecart minecart, EntityRemoveEvent.Cause cause) {
        ManagedCartImpl cart = find(minecart);
        if (cart == null) {
            return;
        }
        menus.closeAll(minecart);
        if (cause == EntityRemoveEvent.Cause.UNLOAD || cause == EntityRemoveEvent.Cause.PLAYER_QUIT
                || delivering.contains(minecart.getUniqueId())) {
            return;
        }
        cart.type().onDestroyed(cart, cause);
    }

    // ---- 实体转换 ----

    <T extends Minecart> T replaceEntity(Minecart old, Class<T> minecartClass, String typeNamespace) {
        List<Entity> passengers = List.copyOf(old.getPassengers());
        T replacement = old.getWorld().spawn(old.getLocation(), minecartClass, created -> {
            created.setVelocity(old.getVelocity());
            created.setRotation(old.getLocation().getYaw(), old.getLocation().getPitch());
            created.customName(old.customName());
            created.setCustomNameVisible(old.isCustomNameVisible());
            created.setGlowing(old.isGlowing());
            created.setSilent(old.isSilent());
            created.setGravity(old.hasGravity());
            created.setInvulnerable(old.isInvulnerable());
            created.setPersistent(old.isPersistent());
            created.setFireTicks(old.getFireTicks());
            created.setMaxSpeed(old.getMaxSpeed());
            created.setSlowWhenEmpty(old.isSlowWhenEmpty());
            created.setFlyingVelocityMod(old.getFlyingVelocityMod());
            created.setDerailedVelocityMod(old.getDerailedVelocityMod());
            old.getScoreboardTags().forEach(created::addScoreboardTag);
            if (created.getType() == EntityType.MINECART) {
                created.setDisplayBlockData(old.getDisplayBlockData());
                created.setDisplayBlockOffset(old.getDisplayBlockOffset());
            }
        });
        if (!replacement.isValid()) {
            throw new IllegalStateException("无法生成 " + minecartClass.getSimpleName() + "（可能被其他插件取消）");
        }
        if (!old.isValid()) {
            replacement.remove();
            throw new IllegalStateException("生成替换实体时原矿车已被移除");
        }
        try {
            old.getPersistentDataContainer().copyTo(replacement.getPersistentDataContainer(), true);
            for (Entity passenger : passengers) {
                if (passenger.isInsideVehicle()) {
                    passenger.leaveVehicle();
                }
                if (!replacement.addPassenger(passenger)) {
                    throw new IllegalStateException("乘客 " + passenger.getUniqueId() + " 无法换乘（可能被其他插件取消）");
                }
            }
        } catch (RuntimeException e) {
            for (Entity passenger : passengers) {
                if (passenger.isInsideVehicle()) {
                    passenger.leaveVehicle();
                }
                if (!old.addPassenger(passenger)) {
                    plugin.getLogger().warning("乘客 " + passenger.getUniqueId() + " 换乘被拒，已留在原地");
                    passenger.teleport(old.getLocation());
                }
            }
            CartData.clear(replacement, typeNamespace);
            replacement.remove();
            throw e;
        }
        CartData.clear(old, typeNamespace);
        if (old instanceof InventoryHolder holder) {
            holder.getInventory().clear();
        }
        old.remove();
        return replacement;
    }

    // ---- 世界进入 / 移动 / 乘坐 ----

    void onAddToWorld(Minecart minecart) {
        if (CartData.isManaged(minecart)) {
            restoreDisplayIfLost(minecart);
        }
    }

    private void restoreDisplayIfLost(Minecart minecart) {
        if (showsBlock(minecart)) {
            return;
        }
        ManagedCartImpl cart;
        try {
            cart = find(minecart);
        } catch (RuntimeException e) {
            return;
        }
        if (cart == null) {
            return;
        }
        ItemStack block = cart.blockItem();
        if (block != null && !block.getType().isAir() && block.getType().isBlock()) {
            cart.showBlock(block);
        }
    }

    void onMove(Minecart minecart) {
        ManagedCartImpl cart = find(minecart);
        if (cart != null) {
            cart.type().onMove(cart);
        }
    }

    boolean allowsPassengers(Minecart minecart) {
        return !CartData.isManaged(minecart);
    }

    boolean dropItemFromCart(Minecart minecart, ItemStack item) {
        var dropped = minecart.getWorld().dropItemNaturally(minecart.getLocation(), item);
        return dropped != null && dropped.isValid();
    }

    // ---- 供 ManagedCartImpl 使用 ----

    PluginConfig config() {
        return config;
    }

    CartMenus menus() {
        return menus;
    }

    Logger logger() {
        return plugin.getLogger();
    }
}
