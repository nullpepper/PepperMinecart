package ltd.pepper.pepperminecart.type;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.Material;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

class ContainerCartTest extends TypeTestSupport {

    private final ContainerCart type = new ContainerCart();

    private InMemoryCart barrelCart(ItemStack... contents) {
        return new InMemoryCart(spawnCart(), type, containerWith(Material.BARREL, contents));
    }

    @Test
    void openingShowsTheContentsInTheBlocksOwnMenuType() {
        InMemoryCart cart = barrelCart(new ItemStack(Material.DIAMOND, 5));
        PlayerMock player = server.addPlayer();

        assertTrue(type.onUse(cart, player));

        Inventory open = player.getOpenInventory().getTopInventory();
        assertEquals(InventoryType.BARREL, open.getType());
        assertEquals(5, count(open.getContents(), Material.DIAMOND));
    }

    @Test
    void closingTheMenuSavesTheChangesIntoTheBlockItem() {
        InMemoryCart cart = barrelCart();
        PlayerMock player = server.addPlayer();
        type.onUse(cart, player);

        player.getOpenInventory().getTopInventory().setItem(3, new ItemStack(Material.EMERALD, 2));
        cart.closeMenus();

        assertEquals(2, count(BlockItems.contents(cart.blockItem()), Material.EMERALD));
    }

    @Test
    void everyoneLooksAtTheSameInventory() {
        InMemoryCart cart = barrelCart();
        PlayerMock first = server.addPlayer();
        PlayerMock second = server.addPlayer();

        type.onUse(cart, first);
        type.onUse(cart, second);

        assertSame(first.getOpenInventory().getTopInventory(), second.getOpenInventory().getTopInventory());
    }

    @Test
    void nonEmptyRegularContainerRefusesTakeOff() {
        InMemoryCart cart = barrelCart(new ItemStack(Material.DIAMOND, 5));
        PlayerMock player = server.addPlayer();

        assertFalse(type.canTakeOff(cart, player));
        assertEquals("容器非空，请先清空后再取下", player.nextMessage());
        assertNull(type.takeOff(cart));
    }

    @Test
    void emptyRegularContainerCanBeTakenOff() {
        InMemoryCart cart = barrelCart();
        PlayerMock player = server.addPlayer();

        assertTrue(type.canTakeOff(cart, player));
        ItemStack returned = type.takeOff(cart);
        assertNotNull(returned);
        assertEquals(Material.BARREL, returned.getType());
    }

    @Test
    void shulkerBoxesAreAlwaysTakenOffWithTheirContents() {
        PlayerMock player = server.addPlayer();
        InMemoryCart cart = new InMemoryCart(spawnCart(), type,
                containerWith(Material.SHULKER_BOX, new ItemStack(Material.DIAMOND, 5)));

        assertTrue(type.canTakeOff(cart, player));
        assertEquals(5, count(BlockItems.contents(type.takeOff(cart)), Material.DIAMOND));
    }

    @Test
    void destroyedRegularContainerDropsContentsSeparatelyAndEmptiedBlock() {
        InMemoryCart cart = barrelCart(new ItemStack(Material.DIAMOND, 5));

        type.onDestroyed(cart, EntityRemoveEvent.Cause.DEATH);

        assertEquals(2, cart.drops.size());
        assertEquals(5, count(cart.drops.toArray(ItemStack[]::new), Material.DIAMOND));
        ItemStack droppedBarrel = cart.drops.stream()
                .filter(item -> item.getType() == Material.BARREL)
                .findFirst()
                .orElseThrow();
        assertTrue(BlockItems.nonEmptyContents(droppedBarrel).isEmpty(), "非潜影盒容器被摧毁时不得掉出带 NBT 库存的方块");
    }

    @Test
    void destroyedShulkerBoxDropsWithContentsInside() {
        InMemoryCart cart = new InMemoryCart(spawnCart(), type,
                containerWith(Material.SHULKER_BOX, new ItemStack(Material.DIAMOND, 5)));

        type.onDestroyed(cart, EntityRemoveEvent.Cause.DEATH);

        assertEquals(1, cart.drops.size());
        assertEquals(Material.SHULKER_BOX, cart.drops.get(0).getType());
        assertEquals(5, count(BlockItems.contents(cart.drops.get(0)), Material.DIAMOND));
    }

    @Test
    void shulkerBoxesAndBarrelsAreContainerBlocks() {
        assertTrue(type.blocks().containsAll(java.util.Set.of(Material.BARREL, Material.SHULKER_BOX,
                Material.RED_SHULKER_BOX, Material.DROPPER, Material.TRAPPED_CHEST)));
        assertFalse(type.blocks().contains(Material.CHEST));
        assertFalse(type.blocks().contains(Material.HOPPER));
    }
}
