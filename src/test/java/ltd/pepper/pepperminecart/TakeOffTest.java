package ltd.pepper.pepperminecart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicBoolean;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.minecart.RideableMinecart;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** 潜行右键载着方块的矿车取下方块。 */
class TakeOffTest extends CartTestSupport {

    @Test
    void inventoryModeHandsTheBlockBack() {
        PlayerMock player = newPlayer();
        Minecart cart = placeOnNewCart(player, new ItemStack(Material.GRINDSTONE, 3));

        assertTrue(sneakRightClick(player, cart).isCancelled());

        assertEquals(3, countInInventory(player, Material.GRINDSTONE));
        assertNull(carts.getCart(cart), "取下后是普通矿车");
        assertFalse(showsBlock(cart), "显示恢复为原版的空矿车");
        assertTrue(droppedItems(Material.GRINDSTONE).isEmpty());
    }

    @Test
    void leftoversOfAFullInventoryLandAtThePlayersFeet() {
        PlayerMock player = newPlayer();
        Minecart cart = placeOnNewCart(player, Material.GRINDSTONE);
        fillInventory(player);

        sneakRightClick(player, cart);

        assertEquals(1, droppedItems(Material.GRINDSTONE).size(), "与原版 /give 一致：背包放不下就掉在玩家脚下");
        assertNull(carts.getCart(cart));
    }

    @Test
    void nestedClickDuringDeliveryCannotTakeTheSameBlockTwice() {
        PlayerMock player = newPlayer();
        PlayerMock other = newPlayer();
        Minecart cart = placeOnNewCart(player, Material.STONE);
        fillInventory(player);
        AtomicBoolean nested = new AtomicBoolean();
        listen(ItemSpawnEvent.class, event -> {
            if (nested.compareAndSet(false, true)) {
                sneakRightClick(other, cart);
            }
        });

        sneakRightClick(player, cart);

        assertTrue(nested.get());
        assertEquals(1, droppedItems(Material.STONE).size());
        assertEquals(0, countInInventory(other, Material.STONE));
        assertNull(carts.getCart(cart));
    }

    @Test
    void removingTheCartDuringDeliveryDoesNotDuplicateTheDrop() {
        PlayerMock player = newPlayer();
        Minecart cart = placeOnNewCart(player, Material.STONE);
        fillInventory(player);
        AtomicBoolean removed = new AtomicBoolean();
        listen(ItemSpawnEvent.class, event -> {
            if (removed.compareAndSet(false, true)) {
                cart.remove();
            }
        });

        sneakRightClick(player, cart);

        assertFalse(cart.isValid());
        assertEquals(1, droppedItems(Material.STONE).size());
    }

    @Test
    void cancelledDeliveryFromAFullInventoryKeepsTheBlock() {
        PlayerMock player = newPlayer();
        Minecart cart = placeOnNewCart(player, Material.GRINDSTONE);
        fillInventory(player);
        cancelItemSpawns();

        sneakRightClick(player, cart);

        assertEquals(Material.GRINDSTONE, managed(cart).blockType(), "背包满了、掉落又被取消时也不能把方块弄丢");
        assertTrue(showsBlock(cart));
        assertEquals(0, countInInventory(player, Material.GRINDSTONE));
    }

    @Test
    void takingOffClearsPluginDataButKeepsOtherPluginsData() {
        PlayerMock player = newPlayer();
        Minecart cart = placeOnNewCart(player, Material.DISPENSER);
        NamespacedKey pluginData = new NamespacedKey("pepperminecart", "dispenser-cooldown");
        NamespacedKey otherData = new NamespacedKey("someoneelse", "owner");
        cart.getPersistentDataContainer().set(pluginData, PersistentDataType.LONG, 999L);
        cart.getPersistentDataContainer().set(otherData, PersistentDataType.STRING, "Steve");

        sneakRightClick(player, cart);

        assertFalse(cart.getPersistentDataContainer().has(pluginData), "本插件命名空间下的数据随方块一起清除");
        assertTrue(cart.getPersistentDataContainer().has(otherData), "其他插件的数据不受影响");
    }

    @Test
    void cartsWithUnknownLegacyTypeIdStillGiveTheirBlockBack() {
        PlayerMock player = newPlayer();
        Minecart cart = placeOnNewCart(player, Material.OAK_STAIRS);
        cart.getPersistentDataContainer().set(
                new NamespacedKey("pepperminecart", "cart-type"),
                PersistentDataType.STRING,
                "legacyplugin:custom");

        assertTrue(sneakRightClick(player, cart).isCancelled());

        assertEquals(1, countInInventory(player, Material.OAK_STAIRS), "历史未知类型按普通方块兜底，方块不会丢");
        assertNull(carts.getCart(cart));
    }

    @Test
    void sneakClickingAnEmptyCartWithEmptyHandsDoesNothing() {
        PlayerMock player = newPlayer();
        RideableMinecart cart = spawnCart();

        assertFalse(sneakRightClick(player, cart).isCancelled());
        assertNull(carts.getCart(cart));
    }

    @Test
    void returnedItemKeepsItsName() {
        PlayerMock player = newPlayer();
        ItemStack named = new ItemStack(Material.STONE);
        named.editMeta(meta -> meta.customName(net.kyori.adventure.text.Component.text("基石")));
        Minecart cart = placeOnNewCart(player, named);

        sneakRightClick(player, cart);

        ItemStack returned = findInInventory(player, Material.STONE);
        assertNotNull(returned);
        assertEquals(net.kyori.adventure.text.Component.text("基石"), returned.getItemMeta().customName());
    }
}
