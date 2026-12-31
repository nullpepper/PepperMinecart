package ltd.pepper.pepperminecart;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import ltd.pepper.pepperminecart.type.ContainerCart;
import ltd.pepper.pepperminecart.type.ManagedCart;
import ltd.pepper.pepperminecart.type.PlainBlockCart;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.minecart.HopperMinecart;
import org.bukkit.entity.minecart.RideableMinecart;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** 坏数据与实体转换失败场景的健壮性回归。 */
class RobustnessTest extends CartTestSupport {

    private static final NamespacedKey TYPE_KEY = new NamespacedKey("pepperminecart", "cart-type");
    private static final NamespacedKey ITEM_KEY = new NamespacedKey("pepperminecart", "item");

    @Test
    void unreadableCartTypeIdFallsBackToTheDefaultType() {
        PlayerMock player = newPlayer();
        Minecart cart = placeOnNewCart(player, Material.GRINDSTONE);
        cart.getPersistentDataContainer().set(TYPE_KEY, PersistentDataType.STRING, "too:many:parts:here");

        ManagedCart managed = assertDoesNotThrow(() -> carts.getCart(cart));

        assertNotNull(managed);
        assertEquals(PlainBlockCart.ID, managed.type().id());
        assertTrue(cart.isValid());
    }

    @Test
    void wrongPrimitiveTypeDoesNotMakeCartStateUnreadable() {
        Minecart cart = placeOnNewCart(newPlayer(), Material.GRINDSTONE);
        cart.getPersistentDataContainer().set(TYPE_KEY, PersistentDataType.INTEGER, 9);

        assertEquals(PlainBlockCart.ID, managed(cart).type().id());
        assertEquals(Material.GRINDSTONE, managed(cart).blockType());
    }

    @Test
    void unreadableBlockItemDoesNotBreakTheCart() {
        PlayerMock player = newPlayer();
        Minecart cart = placeOnNewCart(player, Material.GRINDSTONE);
        cart.getPersistentDataContainer().set(ITEM_KEY, PersistentDataType.BYTE_ARRAY, new byte[] {1, 2, 3, 4});

        assertNotNull(managed(cart));
        assertDoesNotThrow(() -> managed(cart).blockType());
        assertDoesNotThrow(() -> server.getScheduler().performTicks(2));
        assertTrue(cart.isValid());
    }

    @Test
    void failedVanillaPlacementRefundsTheChestAndRestoresEmptyCart() {
        PlayerMock player = newPlayer();
        RideableMinecart cart = spawnCart();
        player.getInventory().setItemInMainHand(new ItemStack(Material.CHEST, 3));
        cancelMinecartSpawns();

        assertFalse(sneakRightClick(player, cart).isCancelled());

        assertNull(carts.getCart(cart));
        assertFalse(showsBlock(cart));
        assertTrue(cart.isValid());
        assertEquals(3, countInInventory(player, Material.CHEST));
        assertTrue(droppedItems(Material.CHEST).isEmpty());
    }

    @Test
    void cancelledConversionDoesNotDropTheBlockItWasCarrying() {
        PlayerMock player = newPlayer();
        Minecart cart = placeOnNewCart(player, Material.OAK_STAIRS);
        cancelMinecartSpawns();

        assertThrows(IllegalStateException.class, () -> managed(cart).convertTo(HopperMinecart.class));

        assertTrue(droppedItems(Material.OAK_STAIRS).isEmpty());
        assertTrue(cart.isValid());
        assertNotNull(carts.getCart(cart));
        assertTrue(showsBlock(cart));
        assertEquals(0, countInInventory(player, Material.OAK_STAIRS));
    }

    @Test
    void convertingToAPlainCartKeepsTheDisplayedBlock() {
        PlayerMock player = newPlayer();
        Minecart cart = placeOnNewCart(player, Material.GRINDSTONE);
        assertTrue(showsBlock(cart));

        Minecart replacement = managed(cart).convertTo(RideableMinecart.class);

        assertTrue(showsBlock(replacement));
        assertNotNull(carts.getCart(replacement));
    }

    @Test
    void enteringTheWorldRestoresAMissingDisplayBlock() {
        PlayerMock player = newPlayer();
        Minecart cart = placeOnNewCart(player, Material.GRINDSTONE);
        cart.setDisplayBlockData(null);
        assertFalse(showsBlock(cart));

        server.getPluginManager().callEvent(new EntityAddToWorldEvent(cart, world));

        assertTrue(showsBlock(cart));
    }

    @Test
    void workstationBlocksAreNoLongerContainerCarts() {
        assertNull(carts.getCartTypeForBlock(Material.SMOKER));
        assertNull(carts.getCartTypeForBlock(Material.BLAST_FURNACE));
        assertNull(carts.getCartTypeForBlock(Material.BREWING_STAND));
        assertEquals(ContainerCart.ID, carts.getCartTypeForBlock(Material.BARREL).id());

        PlayerMock player = newPlayer();
        Minecart cart = placeOnNewCart(player, Material.BREWING_STAND);
        assertEquals(PlainBlockCart.ID, managed(cart).type().id());
    }

    @Test
    void alreadyCancelledMountEventIsLeftAlone() {
        Minecart cart = placeOnNewCart(newPlayer(), Material.BOOKSHELF);

        EntityMountEvent event = new EntityMountEvent(newPlayer(), cart);
        event.setCancelled(true);
        server.getPluginManager().callEvent(event);

        assertTrue(event.isCancelled());
    }
}
