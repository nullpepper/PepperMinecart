package ltd.pepper.pepperminecart.type;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.RedstoneRail;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.GameMode;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.Damageable;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

/** 末影箱、音符盒、钟、唱片机、堆肥桶、营火 6 种扩展矿车类型的行为测试。 */
class ExtraCartTypesTest extends TypeTestSupport {

    @Test
    void enderChestCartOpensPlayersOwnEnderChest() {
        EnderChestCart type = new EnderChestCart();
        InMemoryCart cart = new InMemoryCart(spawnCart(), type, new ItemStack(Material.ENDER_CHEST));
        PlayerMock player = server.addPlayer();

        assertTrue(type.onUse(cart, player));
        assertSame(player.getEnderChest(), player.getOpenInventory().getTopInventory());
    }

    @Test
    void noteBlockCartCyclesNoteAndHonorsRailCooldown() {
        NoteBlockCart type = new NoteBlockCart();
        InMemoryCart cart = new InMemoryCart(spawnCart(), type, new ItemStack(Material.NOTE_BLOCK));
        PlayerMock player = server.addPlayer();

        assertEquals(0, NoteBlockCart.note(cart.minecart()));
        assertTrue(type.onUse(cart, player));
        assertEquals(1, NoteBlockCart.note(cart.minecart()));

        placeActivatorRail(cart.minecart().getLocation(), true);
        type.onMove(cart);
        assertTrue(type.handlesMove());
        assertTrue(cart.isCoolingDown(new NamespacedKey("pepperminecart", "note-cooldown")));
    }

    @Test
    void bellCartRingsOnUseAndPoweredActivatorRail() {
        BellCart type = new BellCart();
        InMemoryCart cart = new InMemoryCart(spawnCart(), type, new ItemStack(Material.BELL));
        PlayerMock player = server.addPlayer();

        assertTrue(type.handlesMove());
        assertTrue(type.onUse(cart, player));

        placeActivatorRail(cart.minecart().getLocation(), true);
        type.onMove(cart);
        assertTrue(cart.isCoolingDown(new NamespacedKey("pepperminecart", "bell-cooldown")));
    }

    @Test
    void jukeboxCartInsertsBlocksTakeOffAndEjectsOrDropsDisc() {
        JukeboxCart type = new JukeboxCart();
        InMemoryCart cart = new InMemoryCart(spawnCart(), type, new ItemStack(Material.JUKEBOX));
        PlayerMock player = server.addPlayer();

        player.getInventory().setItemInMainHand(new ItemStack(Material.MUSIC_DISC_CAT));
        assertTrue(type.onUse(cart, player));
        assertTrue(JukeboxCart.hasDisc(cart.minecart()));
        assertTrue(player.getInventory().getItemInMainHand().isEmpty());

        assertFalse(type.canTakeOff(cart, player));
        assertEquals("唱片机内还有唱片，请先右键取出后再取下", player.nextMessage());
        assertNull(type.takeOff(cart));

        // 再次右键取出唱片
        assertTrue(type.onUse(cart, player));
        assertFalse(JukeboxCart.hasDisc(cart.minecart()));
        assertEquals(1, count(player.getInventory().getContents(), Material.MUSIC_DISC_CAT));
        assertTrue(type.canTakeOff(cart, player));
        assertNotNull(type.takeOff(cart));

        // 放回唱片后摧毁矿车，唱片和空唱片机分别掉落
        player.getInventory().setItemInMainHand(new ItemStack(Material.MUSIC_DISC_PIGSTEP));
        assertTrue(type.onUse(cart, player));
        type.onDestroyed(cart, EntityRemoveEvent.Cause.DEATH);
        assertEquals(2, cart.drops.size());
        assertEquals(1, count(cart.drops.toArray(ItemStack[]::new), Material.MUSIC_DISC_PIGSTEP));
        assertEquals(1, count(cart.drops.toArray(ItemStack[]::new), Material.JUKEBOX));
    }

    @Test
    void composterCartFillsToSevenAndHarvestsBoneMeal() {
        ComposterCart type = new ComposterCart(() -> 0.0);
        InMemoryCart cart = new InMemoryCart(spawnCart(), type, new ItemStack(Material.COMPOSTER));
        PlayerMock player = server.addPlayer();
        player.getInventory().setItemInMainHand(new ItemStack(Material.WHEAT, 8));

        for (int i = 1; i <= 7; i++) {
            assertTrue(type.onUse(cart, player));
            assertEquals(i, ComposterCart.level(cart.minecart()));
        }
        assertEquals(1, player.getInventory().getItemInMainHand().getAmount());

        // 满 7 层再次右键收获骨粉并归零
        assertTrue(type.onUse(cart, player));
        assertEquals(0, ComposterCart.level(cart.minecart()));
        assertEquals(1, count(cart.drops.toArray(ItemStack[]::new), Material.BONE_MEAL));
    }

    @Test
    void campfireCartExtinguishesWithShovelAndRelightsWithFlintAndSteel() {
        CampfireCart type = new CampfireCart();
        InMemoryCart cart = new InMemoryCart(spawnCart(), type, new ItemStack(Material.CAMPFIRE));
        PlayerMock player = server.addPlayer();

        assertTrue(type.handlesMove());
        assertTrue(CampfireCart.isLit(cart.minecart()));

        player.getInventory().setItemInMainHand(new ItemStack(Material.IRON_SHOVEL));
        assertTrue(type.onUse(cart, player));
        assertFalse(CampfireCart.isLit(cart.minecart()));
        assertEquals(1, ((Damageable) player.getInventory().getItemInMainHand().getItemMeta()).getDamage());

        player.getInventory().setItemInMainHand(new ItemStack(Material.FLINT_AND_STEEL));
        assertTrue(type.onUse(cart, player));
        assertTrue(CampfireCart.isLit(cart.minecart()));
        assertEquals(1, ((Damageable) player.getInventory().getItemInMainHand().getItemMeta()).getDamage());

        type.onMove(cart);
        assertTrue(cart.isCoolingDown(new NamespacedKey("pepperminecart", "campfire-smoke-cooldown")));

        // 创造模式不扣耐久
        player.setGameMode(GameMode.CREATIVE);
        player.getInventory().setItemInMainHand(new ItemStack(Material.IRON_SHOVEL));
        assertTrue(type.onUse(cart, player));
        assertFalse(CampfireCart.isLit(cart.minecart()));
        assertEquals(0, ((Damageable) player.getInventory().getItemInMainHand().getItemMeta()).getDamage());
    }

    @Test
    void cakeCartFeedsPlayerBlocksTakeOffAfterBiteAndDisappearsOnSeventhSlice() {
        CakeCart type = new CakeCart();
        InMemoryCart cart = new InMemoryCart(spawnCart(), type, new ItemStack(Material.CAKE));
        PlayerMock player = server.addPlayer();

        // 满饥饿度不能吃
        player.setFoodLevel(20);
        assertFalse(type.onUse(cart, player));
        assertTrue(type.canTakeOff(cart, player));

        // 吃第一口：回 2 饥饿，不能再取下，摧毁也不掉落
        player.setFoodLevel(10);
        assertTrue(type.onUse(cart, player));
        assertEquals(12, player.getFoodLevel());
        assertEquals(1, CakeCart.bites(cart.minecart()));
        assertFalse(type.canTakeOff(cart, player));
        assertEquals("蛋糕已经吃过啦，无法取下", player.nextMessage());
        assertNull(type.takeOff(cart));

        type.onDestroyed(cart, EntityRemoveEvent.Cause.DEATH);
        assertTrue(cart.drops.isEmpty(), "吃过的蛋糕摧毁不得掉落");

        // 吃满剩余 6 口，第 7 口吃完蛋糕从矿车上消失
        for (int i = 2; i <= 7; i++) {
            player.setFoodLevel(10);
            assertTrue(type.onUse(cart, player));
        }
        assertNull(cart.blockItem());
    }

    @Test
    void campfireCartConsumesFireChargeWhenRelighting() {
        CampfireCart type = new CampfireCart();
        InMemoryCart cart = new InMemoryCart(spawnCart(), type, new ItemStack(Material.CAMPFIRE));
        PlayerMock player = server.addPlayer();

        player.getInventory().setItemInMainHand(new ItemStack(Material.IRON_SHOVEL));
        assertTrue(type.onUse(cart, player));
        assertFalse(CampfireCart.isLit(cart.minecart()));

        player.getInventory().setItemInMainHand(new ItemStack(Material.FIRE_CHARGE, 2));
        assertTrue(type.onUse(cart, player));
        assertTrue(CampfireCart.isLit(cart.minecart()));
        assertEquals(1, player.getInventory().getItemInMainHand().getAmount());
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
