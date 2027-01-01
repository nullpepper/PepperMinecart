package ltd.pepper.pepperminecart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import ltd.pepper.pepperminecart.event.CartBlockPlaceEvent;
import ltd.pepper.pepperminecart.event.CartBlockTakeOffEvent;
import org.bukkit.Material;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.minecart.RideableMinecart;
import org.bukkit.entity.minecart.StorageMinecart;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.Event.Result;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** 领地保护：放上与取下均通过矿车语义事件 + 原版伪方块事件校验。 */
class ProtectionIntegrationTest extends CartTestSupport {

    private void cancelEvery(Class<? extends Event> eventClass) {
        listen(eventClass, event -> ((Cancellable) event).setCancelled(true));
    }

    @Test
    void protectionCallbackChangingHandAbortsPlacement() {
        PlayerMock player = newPlayer();
        RideableMinecart cart = spawnCart();
        player.getInventory().setItemInMainHand(new ItemStack(Material.STONE, 3));
        listen(BlockPlaceEvent.class, event -> player.getInventory().setItemInMainHand(new ItemStack(Material.DIAMOND)));

        assertTrue(sneakRightClick(player, cart).isCancelled());
        assertNull(carts.getCart(cart));
        assertEquals(Material.DIAMOND, player.getInventory().getItemInMainHand().getType());
    }

    @Test
    void removedCartCannotConsumeAnItemDuringPlacement() {
        listen(CartBlockPlaceEvent.class, event -> event.getCart().remove());
        assertPlacementBlocked();
        assertTrue(world.getEntitiesByClass(Minecart.class).stream().noneMatch(Minecart::isValid));
    }

    @Test
    void boardingAnEmptyCartDuringPlacementPreservesTheHand() {
        PlayerMock rider = newPlayer();
        listen(CartBlockPlaceEvent.class, event -> event.getCart().addPassenger(rider));
        assertPlacementBlocked();
        assertTrue(onlyMinecart().getPassengers().contains(rider));
    }

    @Test
    void buildFlagAloneCanDenyPlacement() {
        listen(BlockPlaceEvent.class, event -> event.setBuild(false));
        assertPlacementBlocked();
    }

    @Test
    void adjacentCartsUseTheClickedEntityForBothProtectionEvents() {
        PlayerMock player = newPlayer();
        Minecart first = spawnCart();
        Minecart second = spawnCart();
        AtomicReference<Minecart> placed = new AtomicReference<>();
        AtomicReference<Minecart> taken = new AtomicReference<>();
        listen(CartBlockPlaceEvent.class, event -> placed.set(event.getCart()));
        listen(CartBlockTakeOffEvent.class, event -> taken.set(event.getCart()));

        for (Minecart target : List.of(first, second)) {
            player.getInventory().setItemInMainHand(new ItemStack(Material.STONE));
            sneakRightClick(player, target);
            assertSame(target, placed.get());
            sneakRightClick(player, target);
            assertSame(target, taken.get());
        }
    }

    @Test
    void protectionEventUsesTheNativeBlockOfACraftedCart() {
        PlayerMock player = newPlayer();
        Minecart cart = world.spawn(cartLocation(), StorageMinecart.class);
        AtomicReference<Material> checked = new AtomicReference<>();
        listen(CartBlockTakeOffEvent.class, event -> {
            checked.set(event.getMaterial());
            event.setCancelled(true);
        });

        sneakRightClick(player, cart);

        assertEquals(Material.CHEST, checked.get());
        assertTrue(cart.isValid());
    }

    @Test
    void movingToAnotherBlockDuringProtectionCheckAbortsPlacement() {
        listen(CartBlockPlaceEvent.class, event -> event.getCart().teleport(cartLocation().add(2, 0, 0)));
        assertPlacementBlocked();
    }

    @Test
    void movingToAnotherBlockDuringProtectionCheckAbortsTakeOff() {
        PlayerMock player = newPlayer();
        Minecart cart = placeOnNewCart(player, Material.STONE);
        listen(BlockBreakEvent.class, event -> cart.teleport(cartLocation().add(2, 0, 0)));
        sneakRightClick(player, cart);
        assertEquals(Material.STONE, managed(cart).blockType());
        assertEquals(0, countInInventory(player, Material.STONE));
    }

    @Test
    void cancelledCartBlockPlaceEventStopsThePlacement() {
        cancelEvery(CartBlockPlaceEvent.class);
        assertPlacementBlocked();
    }

    @Test
    void cancelledBlockPlaceEventStopsThePlacement() {
        cancelEvery(BlockPlaceEvent.class);
        assertPlacementBlocked();
    }

    @Test
    void cancelledCartBlockTakeOffEventStopsTheTakeOff() {
        PlayerMock player = newPlayer();
        Minecart cart = placeOnNewCart(player, Material.STONE);
        cancelEvery(CartBlockTakeOffEvent.class);

        sneakRightClick(player, cart);

        assertEquals(Material.STONE, managed(cart).blockType());
    }

    @Test
    void cancelledBlockBreakEventStopsTheTakeOff() {
        PlayerMock player = newPlayer();
        Minecart cart = placeOnNewCart(player, Material.STONE);
        cancelEvery(BlockBreakEvent.class);

        sneakRightClick(player, cart);

        assertEquals(Material.STONE, managed(cart).blockType());
    }

    @Test
    void cancelledInteractEventBlocksStatefulAndContainerUse() {
        PlayerMock owner = newPlayer();
        Minecart barrelCart = spawnCart();
        owner.getInventory().setItemInMainHand(new ItemStack(Material.BARREL));
        assertTrue(sneakRightClick(owner, barrelCart).isCancelled());

        Minecart cakeCart = spawnCart();
        owner.getInventory().setItemInMainHand(new ItemStack(Material.CAKE));
        assertTrue(sneakRightClick(owner, cakeCart).isCancelled());

        Minecart jukeboxCart = spawnCart();
        owner.getInventory().setItemInMainHand(new ItemStack(Material.JUKEBOX));
        assertTrue(sneakRightClick(owner, jukeboxCart).isCancelled());

        PlayerMock outsider = newPlayer();
        outsider.setFoodLevel(10);
        outsider.getInventory().setItemInMainHand(new ItemStack(Material.MUSIC_DISC_13));
        listen(PlayerInteractEvent.class, event -> event.setUseInteractedBlock(Result.DENY));

        assertTrue(rightClick(outsider, barrelCart).isCancelled());
        assertEquals(InventoryType.CRAFTING, outsider.getOpenInventory().getType());

        assertTrue(rightClick(outsider, cakeCart).isCancelled());
        assertEquals(10, outsider.getFoodLevel());

        assertTrue(rightClick(outsider, jukeboxCart).isCancelled());
        assertEquals(Material.MUSIC_DISC_13, outsider.getInventory().getItemInMainHand().getType());
    }

    @Test
    void cancelledInteractEventAllowsStatelessEnderChestUse() {
        PlayerMock owner = newPlayer();
        Minecart enderCart = placeOnNewCart(owner, Material.ENDER_CHEST);
        PlayerMock visitor = newPlayer();
        listen(PlayerInteractEvent.class, event -> event.setUseInteractedBlock(Result.DENY));

        assertTrue(rightClick(visitor, enderCart).isCancelled());
        assertEquals(InventoryType.ENDER_CHEST, visitor.getOpenInventory().getType());
    }

    @Test
    void movingToAnotherBlockDuringUseProtectionCheckAbortsUse() {
        PlayerMock player = newPlayer();
        Minecart cakeCart = placeOnNewCart(player, Material.CAKE);
        player.setFoodLevel(10);
        listen(PlayerInteractEvent.class, event -> cakeCart.teleport(cartLocation().add(2, 0, 0)));

        assertTrue(rightClick(player, cakeCart).isCancelled());
        assertEquals(10, player.getFoodLevel());
    }

    @Test
    void respectProtectionOffSkipsEveryCheck() {
        setConfig("respect-protection", false);
        cancelEvery(BlockPlaceEvent.class);
        cancelEvery(BlockBreakEvent.class);
        listen(PlayerInteractEvent.class, event -> event.setUseInteractedBlock(Result.DENY));
        PlayerMock player = newPlayer();
        Minecart cakeCart = spawnCart();
        player.getInventory().setItemInMainHand(new ItemStack(Material.CAKE));
        assertTrue(sneakRightClick(player, cakeCart).isCancelled());
        player.setFoodLevel(10);

        rightClick(player, cakeCart);
        assertEquals(12, player.getFoodLevel());

        Minecart cart = spawnCart();
        player.getInventory().setItemInMainHand(new ItemStack(Material.STONE));
        assertTrue(sneakRightClick(player, cart).isCancelled());
        sneakRightClick(player, cart);

        assertNull(carts.getCart(cart));
        assertEquals(1, countInInventory(player, Material.STONE));
    }

    private void assertPlacementBlocked() {
        PlayerMock player = newPlayer();
        RideableMinecart cart = spawnCart();
        player.getInventory().setItemInMainHand(new ItemStack(Material.STONE, 3));

        sneakRightClick(player, cart);

        assertNull(carts.getCart(cart));
        assertEquals(3, player.getInventory().getItemInMainHand().getAmount());
    }
}
