package ltd.pepper.pepperminecart.cart;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.entity.EntityRemoveEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.inventory.EquipmentSlot;

/** 把 Bukkit 事件转发给 {@link CartManager}。 */
public final class CartListener implements Listener {

    private final CartManager carts;

    public CartListener(CartManager carts) {
        this.carts = carts;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEntityEvent event) {
        if (event.getHand() != EquipmentSlot.HAND || !(event.getRightClicked() instanceof Minecart minecart)) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.hasPermission("pepperminecart.use")) {
            return;
        }
        if (carts.interact(player, minecart)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMount(EntityMountEvent event) {
        if (event.getMount() instanceof Minecart minecart && !carts.allowsPassengers(minecart)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onMove(VehicleMoveEvent event) {
        if (event.getVehicle() instanceof Minecart minecart) {
            carts.onMove(minecart);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRemove(EntityRemoveEvent event) {
        if (event.getEntity() instanceof Minecart minecart) {
            carts.onRemoved(minecart, event.getCause());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onAddToWorld(EntityAddToWorldEvent event) {
        if (event.getEntity() instanceof Minecart minecart) {
            carts.onAddToWorld(minecart);
        }
    }
}
