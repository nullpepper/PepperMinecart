package ltd.pepper.pepperminecart;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Minecart;
import org.bukkit.event.entity.EntityRemoveEvent.Cause;
import org.bukkit.persistence.PersistentDataType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** 矿车被摧毁时方块掉落；只是暂时离开世界时不掉落。 */
class DestroyTest extends CartTestSupport {

    @ParameterizedTest
    @EnumSource(value = Cause.class, names = {"DEATH", "DISCARD", "EXPLODE"})
    void destroyedCartDropsItsBlockExactlyOnce(Cause cause) {
        Minecart cart = placeOnNewCart(newPlayer(), Material.GRINDSTONE);

        removeCart(cart, cause);

        assertEquals(1, droppedItems(Material.GRINDSTONE).size());
    }

    @ParameterizedTest
    @EnumSource(value = Cause.class, names = {"UNLOAD", "PLAYER_QUIT", "PLUGIN", "OUT_OF_WORLD"})
    void nonDestructiveRemovalDoesNotDropBlock(Cause cause) {
        Minecart cart = placeOnNewCart(newPlayer(), Material.GRINDSTONE);

        removeCart(cart, cause);

        assertTrue(droppedItems(Material.GRINDSTONE).isEmpty());
        assertNotNull(carts.getCart(cart));
    }

    @Test
    void cartOfAnUnknownLegacyTypeStillDropsItsBlock() {
        Minecart cart = placeOnNewCart(newPlayer(), Material.OAK_STAIRS);
        cart.getPersistentDataContainer().set(
                new NamespacedKey("pepperminecart", "cart-type"),
                PersistentDataType.STRING,
                "legacyplugin:custom");

        removeCart(cart, Cause.DEATH);

        assertEquals(1, droppedItems(Material.OAK_STAIRS).size());
    }

    @Test
    void containerCartDropsItsBlockWithTheContentsInside() {
        Minecart cart = placeOnNewCart(newPlayer(), Material.BARREL);

        removeCart(cart, Cause.DEATH);

        assertEquals(1, droppedItems(Material.BARREL).size());
    }
}
