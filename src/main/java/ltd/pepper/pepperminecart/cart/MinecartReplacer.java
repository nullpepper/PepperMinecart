package ltd.pepper.pepperminecart.cart;

import java.util.List;
import java.util.logging.Logger;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Minecart;
import org.bukkit.inventory.InventoryHolder;

/**
 * 原版矿车实体双向转换：生成目标矿车实体，迁移属性、标签、PDC 与乘客；
 * 任一步失败时将乘客迁回原矿车并清除新实体，避免实体或物品丢失。
 */
final class MinecartReplacer {

    private MinecartReplacer() {
    }

    static <T extends Minecart> T replace(Minecart old, Class<T> minecartClass, String typeNamespace, Logger logger) {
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
                    logger.warning("乘客 " + passenger.getUniqueId() + " 换乘被拒，已留在原地");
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
}
