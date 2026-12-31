package ltd.pepper.pepperminecart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.Consumer;
import ltd.pepper.pepperminecart.cart.CartManager;
import ltd.pepper.pepperminecart.type.ManagedCart;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.entity.minecart.RideableMinecart;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.entity.EntitySpawnEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockbukkit.mockbukkit.MockBukkit;
import org.mockbukkit.mockbukkit.ServerMock;
import org.mockbukkit.mockbukkit.entity.PlayerMock;
import org.mockbukkit.mockbukkit.world.WorldMock;

abstract class CartTestSupport {

    protected ServerMock server;
    protected PepperMinecartPlugin plugin;
    protected WorldMock world;
    protected CartManager carts;

    @BeforeEach
    void startServer() {
        server = MockBukkit.mock();
        plugin = MockBukkit.load(PepperMinecartPlugin.class);
        world = server.addSimpleWorld("carts");
        carts = plugin.carts();
        setConfig("interaction-cooldown-ms", 0);
        setConfig("sounds.place", false);
        setConfig("sounds.take-off", false);
    }

    @AfterEach
    void stopServer() {
        MockBukkit.unmock();
    }

    protected void setConfig(String path, Object value) {
        plugin.getConfig().set(path, value);
        plugin.pluginConfig().apply(plugin.getConfig().getValues(true));
    }

    protected Location cartLocation() {
        return new Location(world, 0.5, 64, 0.5);
    }

    protected RideableMinecart spawnCart() {
        return world.spawn(cartLocation(), RideableMinecart.class);
    }

    protected PlayerMock newPlayer() {
        PlayerMock player = server.addPlayer();
        player.teleport(new Location(world, 0.5, 64, 2.5));
        return player;
    }

    protected void fillInventory(Player player) {
        for (int slot = 0; slot < player.getInventory().getSize(); slot++) {
            player.getInventory().setItem(slot, new ItemStack(Material.DIRT, 64));
        }
    }

    protected PlayerInteractEntityEvent rightClick(Player player, Entity target) {
        PlayerInteractEntityEvent event = new PlayerInteractEntityEvent(player, target, EquipmentSlot.HAND);
        server.getPluginManager().callEvent(event);
        return event;
    }

    protected PlayerInteractEntityEvent sneakRightClick(PlayerMock player, Entity target) {
        player.setSneaking(true);
        PlayerInteractEntityEvent event = rightClick(player, target);
        player.setSneaking(false);
        return event;
    }

    protected Minecart placeOnNewCart(PlayerMock player, ItemStack block) {
        RideableMinecart cart = spawnCart();
        player.getInventory().setItemInMainHand(block);
        assertTrue(sneakRightClick(player, cart).isCancelled(), "前置：潜行手持方块右键空矿车应放上方块");
        return onlyMinecart();
    }

    protected Minecart placeOnNewCart(PlayerMock player, Material block) {
        return placeOnNewCart(player, new ItemStack(block));
    }

    protected Minecart onlyMinecart() {
        List<Minecart> minecarts = world.getEntitiesByClass(Minecart.class).stream()
                .filter(Entity::isValid)
                .toList();
        assertEquals(1, minecarts.size(), "世界里应恰好有一辆矿车");
        return minecarts.get(0);
    }

    protected ManagedCart managed(Minecart minecart) {
        ManagedCart cart = carts.getCart(minecart);
        assertNotNull(cart, "矿车应载着方块");
        return cart;
    }

    protected void removeCart(Minecart minecart, EntityRemoveEvent.Cause cause) {
        server.getPluginManager().callEvent(new EntityRemoveEvent(minecart, cause));
    }

    protected <E extends Event> Runnable listen(Class<E> eventClass, Consumer<E> handler) {
        Listener listener = new Listener() {};
        server.getPluginManager().registerEvent(eventClass, listener, EventPriority.NORMAL, (ignored, event) -> {
            if (eventClass.isInstance(event)) {
                handler.accept(eventClass.cast(event));
            }
        }, plugin);
        return () -> HandlerList.unregisterAll(listener);
    }

    protected void cancelItemSpawns() {
        cancelItemSpawnsOf(null);
    }

    protected void cancelItemSpawnsOf(Material material) {
        server.getPluginManager().registerEvents(new Listener() {
            @EventHandler
            public void onItemSpawn(ItemSpawnEvent event) {
                if (material == null || event.getEntity().getItemStack().getType() == material) {
                    event.setCancelled(true);
                }
            }
        }, MockBukkit.createMockPlugin("no-drops"));
    }

    protected Runnable cancelMinecartSpawns() {
        Listener listener = new Listener() {
            @EventHandler
            public void onSpawn(EntitySpawnEvent event) {
                if (event.getEntity() instanceof Minecart) {
                    event.setCancelled(true);
                }
            }
        };
        server.getPluginManager().registerEvents(listener, MockBukkit.createMockPlugin("no-minecart-spawns"));
        return () -> HandlerList.unregisterAll(listener);
    }

    protected int countInInventory(Inventory inventory, Material material) {
        int total = 0;
        for (ItemStack item : inventory.getContents()) {
            if (item != null && item.getType() == material) {
                total += item.getAmount();
            }
        }
        return total;
    }

    protected List<ItemStack> droppedItems(Material material) {
        return world.getEntitiesByClass(Item.class).stream()
                .filter(Entity::isValid)
                .map(Item::getItemStack)
                .filter(item -> item.getType() == material)
                .toList();
    }

    protected int countInInventory(Player player, Material material) {
        int total = 0;
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && item.getType() == material) {
                total += item.getAmount();
            }
        }
        return total;
    }

    protected ItemStack findInInventory(Player player, Material material) {
        for (ItemStack item : player.getInventory().getContents()) {
            if (item != null && item.getType() == material) {
                return item;
            }
        }
        return null;
    }

    protected static boolean showsBlock(Minecart minecart) {
        return minecart.getDisplayBlockData() != null && !minecart.getDisplayBlockData().getMaterial().isAir();
    }
}
