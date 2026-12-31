package ltd.pepper.pepperminecart.type;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicInteger;
import ltd.pepper.pepperminecart.config.TestConfigs;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.RedstoneRail;
import org.bukkit.entity.Item;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.MockBukkit;

class DispenserCartTest extends TypeTestSupport {

    private DispenserCart dispenser() {
        return new DispenserCart(TestConfigs.defaults(), logger);
    }

    private InMemoryCart loadedDispenserOnRail(DispenserCart type, boolean powered, ItemStack... contents) {
        InMemoryCart cart = new InMemoryCart(spawnCart(), type, containerWith(Material.DISPENSER, contents));
        placeActivatorRail(cart.minecart().getLocation(), powered);
        return cart;
    }

    @Test
    void poweredActivatorRailEjectsOneItem() {
        DispenserCart type = dispenser();
        InMemoryCart cart = loadedDispenserOnRail(type, true, new ItemStack(Material.ARROW, 3));

        type.onMove(cart);

        assertEquals(1, droppedCount(Material.ARROW));
        assertEquals(2, count(BlockItems.contents(cart.blockItem()), Material.ARROW));
        assertTrue(cart.isCoolingDown(new org.bukkit.NamespacedKey("pepperminecart", "dispenser-cooldown")));
    }

    @Test
    void cancelledEjectionExposesOnlyTheRemainingStockThenRestoresIt() {
        DispenserCart type = dispenser();
        InMemoryCart cart = loadedDispenserOnRail(type, true, new ItemStack(Material.ARROW, 3));
        AtomicInteger observed = new AtomicInteger(-1);
        server.getPluginManager().registerEvents(new Listener() {
            @EventHandler
            public void onSpawn(ItemSpawnEvent event) {
                observed.set(count(BlockItems.contents(cart.blockItem()), Material.ARROW));
                event.setCancelled(true);
            }
        }, MockBukkit.createMockPlugin("cancel-ejection"));

        type.onMove(cart);

        assertEquals(2, observed.get());
        assertEquals(3, count(BlockItems.contents(cart.blockItem()), Material.ARROW));
        assertEquals(0, droppedCount(Material.ARROW));
    }

    @Test
    void cooldownSpacesOutTheEjections() {
        DispenserCart type = dispenser();
        InMemoryCart cart = loadedDispenserOnRail(type, true, new ItemStack(Material.ARROW, 3));

        type.onMove(cart);
        type.onMove(cart);

        assertEquals(1, droppedCount(Material.ARROW));
    }

    @Test
    void unpoweredRailDoesNothing() {
        DispenserCart type = dispenser();
        InMemoryCart cart = loadedDispenserOnRail(type, false, new ItemStack(Material.ARROW, 3));

        type.onMove(cart);

        assertEquals(0, droppedCount(Material.ARROW));
    }

    @Test
    void emptyDispenserDoesNotStartTheCooldown() {
        DispenserCart type = dispenser();
        InMemoryCart cart = loadedDispenserOnRail(type, true);

        type.onMove(cart);
        cart.setBlockItem(containerWith(Material.DISPENSER, new ItemStack(Material.ARROW)));
        type.onMove(cart);

        assertEquals(1, droppedCount(Material.ARROW));
    }

    @Test
    void openMenuShowsTheEjectionImmediately() {
        DispenserCart type = dispenser();
        InMemoryCart cart = loadedDispenserOnRail(type, true, new ItemStack(Material.ARROW, 3));
        var player = server.addPlayer();
        type.onUse(cart, player);

        type.onMove(cart);

        assertEquals(2, count(player.getOpenInventory().getTopInventory().getContents(), Material.ARROW));
    }

    private int droppedCount(Material material) {
        return world.getEntitiesByClass(Item.class).stream()
                .map(Item::getItemStack)
                .filter(item -> item.getType() == material)
                .mapToInt(ItemStack::getAmount)
                .sum();
    }

    private void placeActivatorRail(Location location, boolean powered) {
        RedstoneRail rail = (RedstoneRail) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {RedstoneRail.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "isPowered" -> powered;
                    case "getMaterial", "getPlacementMaterial" -> Material.ACTIVATOR_RAIL;
                    case "clone" -> proxy;
                    case "getAsString" -> "minecraft:activator_rail[powered=" + powered + "]";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    case "toString" -> "ActivatorRail(powered=" + powered + ")";
                    default -> method.getReturnType() == boolean.class ? false
                            : method.getReturnType() == int.class ? 0 : null;
                });
        Block block = location.getBlock();
        block.setType(Material.ACTIVATOR_RAIL);
        block.setBlockData(rail);
    }
}
