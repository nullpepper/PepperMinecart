package ltd.pepper.pepperminecart.cart;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Minecart;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.MenuType;
import org.bukkit.inventory.view.builder.LocationInventoryViewBuilder;
import org.jetbrains.annotations.Nullable;

/**
 * 记录玩家正在使用的矿车界面，并按原版规则关闭它们。
 *
 * <p>原版的方块界面每 tick 检查“方块还在、玩家没走远”（{@code AbstractContainerMenu#stillValid}），
 * 箱子矿车的界面检查“矿车还在、玩家没走远”。矿车上的方块界面没有真实方块可查，
 * 所以打开时关闭原版检查，改由这里按矿车做同样的检查：矿车消失、方块被取下或换了类型、
 * 玩家离开 8 格，界面就关闭。界面里的物品如何归还由原版界面自己负责（关闭时退回玩家背包）。</p>
 */
public final class CartMenus implements Listener {

    /** 与原版容器的可用距离一致：8 格。 */
    private static final double MAX_DISTANCE_SQUARED = 8.0 * 8.0;

    private final Logger logger;
    private final Map<UUID, OpenMenu> openMenus = new HashMap<>();
    private final Set<OpenMenu> closing = new HashSet<>();

    public CartMenus() {
        this(Logger.getLogger("PepperMinecart"));
    }

    public CartMenus(Logger logger) {
        this.logger = logger;
    }

    private record OpenMenu(Player player, Minecart cart, NamespacedKey type, InventoryView view,
                            @Nullable Runnable onClose) {

        boolean stillValid() {
            return cart.isValid()
                    && type.equals(CartData.type(cart))
                    && player.getWorld().equals(cart.getWorld())
                    && player.getLocation().distanceSquared(cart.getLocation()) <= MAX_DISTANCE_SQUARED;
        }

        void closed(Logger logger) {
            if (onClose != null) {
                try {
                    onClose.run();
                } catch (RuntimeException e) {
                    logger.log(Level.WARNING, "关闭矿车界面回调出错: " + cart.getUniqueId(), e);
                }
            }
        }
    }

    @Nullable InventoryView openMenu(Player player, Minecart cart, NamespacedKey type,
                                     MenuType.Typed<?, ? extends LocationInventoryViewBuilder<?>> menu,
                                     @Nullable Runnable onClose) {
        InventoryView view = menu.builder()
                .location(cart.getLocation())
                .checkReachable(false) // 矿车处没有真实方块，可用性改由 tick() 按矿车检查
                .build(player);
        player.openInventory(view);
        return track(player, cart, type, view, onClose);
    }

    @Nullable InventoryView openInventory(Player player, Minecart cart, NamespacedKey type, Inventory inventory,
                                          @Nullable Runnable onClose) {
        InventoryView view = player.openInventory(inventory);
        return view == null ? null : track(player, cart, type, view, onClose);
    }

    /** 打开界面可能被其他插件取消（InventoryOpenEvent），只登记真正打开且仍然有效的界面。 */
    private @Nullable InventoryView track(Player player, Minecart cart, NamespacedKey type, InventoryView view,
                                          @Nullable Runnable onClose) {
        if (player.getOpenInventory().getTopInventory() != view.getTopInventory()) {
            return null;
        }
        OpenMenu next = new OpenMenu(player, cart, type, view, onClose);
        // 打开过程（InventoryOpenEvent 或旧界面 InventoryCloseEvent）可能同步移除或取下矿车；
        // 此时必须立即关闭刚打开的界面且不得登记，防止玩家继续操作已失效的容器导致复制。
        if (!next.stillValid()) {
            player.closeInventory(InventoryCloseEvent.Reason.CANT_USE);
            return null;
        }
        OpenMenu previous = openMenus.put(player.getUniqueId(), next);
        if (previous != null) {
            closing.remove(previous);
            previous.closed(logger);
        }
        return view;
    }

    /** 关闭某辆矿车的全部界面（方块即将取下或矿车被摧毁时）：界面中的改动先于后续流程写回。 */
    boolean closeAll(Minecart cart) {
        boolean closed = false;
        for (OpenMenu menu : List.copyOf(openMenus.values())) {
            if (menu.cart().getUniqueId().equals(cart.getUniqueId())) {
                close(menu, InventoryCloseEvent.Reason.CANT_USE);
                closed = true;
            }
        }
        return closed;
    }

    private void close(OpenMenu menu, InventoryCloseEvent.Reason reason) {
        Player player = menu.player();
        if (openMenus.get(player.getUniqueId()) != menu) {
            return; // 之前的回调已关闭或替换了这个界面
        }
        if (!closing.add(menu)) {
            // 关闭事件中矿车被移除，销毁掉落前需立即写回，不能再次触发关闭事件。
            forget(menu);
            return;
        }
        try {
            if (player.getOpenInventory().getTopInventory() == menu.view().getTopInventory()) {
                player.closeInventory(reason);
            }
        } finally {
            closing.remove(menu);
            forget(menu); // 禁用期间可能不再收到 InventoryCloseEvent
        }
    }

    /** 每 tick：关闭已经不能再用的界面。 */
    void tick() {
        if (openMenus.isEmpty()) {
            return; // 绝大多数 tick 没有打开的界面，别为它复制一份空集合
        }
        for (OpenMenu menu : List.copyOf(openMenus.values())) {
            if (!menu.player().isOnline()) {
                forget(menu); // 正常情况下下线时原版已关闭界面；这里只是兜底，保证写回不被漏掉
            } else if (!menu.stillValid()) {
                close(menu, InventoryCloseEvent.Reason.CANT_USE);
            }
        }
    }

    /** 插件禁用时：写回并关闭全部界面。 */
    void closeEverything() {
        for (OpenMenu menu : List.copyOf(openMenus.values())) {
            close(menu, InventoryCloseEvent.Reason.PLUGIN);
        }
    }

    private void forget(OpenMenu menu) {
        if (openMenus.remove(menu.player().getUniqueId(), menu)) {
            menu.closed(logger);
        }
    }

    /**
     * 先监听到关闭事件时（NORMAL 之前用 LOWEST），把该菜单标为“正在关闭”，
     * 这样别的插件在 InventoryCloseEvent 里同步移除矿车、取下方块时，{@link #close} 不会再调一次
     * {@code player.closeInventory} 触发嵌套的第二次关闭事件。
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onCloseStarted(InventoryCloseEvent event) {
        OpenMenu menu = openMenus.get(event.getPlayer().getUniqueId());
        if (menu != null && menu.view() == event.getView()) {
            closing.add(menu);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClose(InventoryCloseEvent event) {
        OpenMenu menu = openMenus.get(event.getPlayer().getUniqueId());
        if (menu != null && menu.view() == event.getView()) {
            try {
                forget(menu);
            } finally {
                closing.remove(menu);
            }
        } else {
            closing.removeIf(m -> m.view() == event.getView()
                    && m.player().getUniqueId().equals(event.getPlayer().getUniqueId()));
        }
    }
}
