package ltd.pepper.pepperminecart;

import java.util.List;
import ltd.pepper.pepperminecart.cart.CartListener;
import ltd.pepper.pepperminecart.cart.CartManager;
import ltd.pepper.pepperminecart.cart.CartMenus;
import ltd.pepper.pepperminecart.command.PepperMinecartCommand;
import ltd.pepper.pepperminecart.config.PluginConfig;
import ltd.pepper.pepperminecart.cooldown.InteractionCooldown;
import ltd.pepper.pepperminecart.protection.BukkitEventProtection;
import ltd.pepper.pepperminecart.type.AnvilCart;
import ltd.pepper.pepperminecart.type.BellCart;
import ltd.pepper.pepperminecart.type.CakeCart;
import ltd.pepper.pepperminecart.type.CampfireCart;
import ltd.pepper.pepperminecart.type.ComposterCart;
import ltd.pepper.pepperminecart.type.EnderChestCart;
import ltd.pepper.pepperminecart.type.JukeboxCart;
import ltd.pepper.pepperminecart.type.NoteBlockCart;
import ltd.pepper.pepperminecart.type.CartType;
import ltd.pepper.pepperminecart.type.ContainerCart;
import ltd.pepper.pepperminecart.type.DispenserCart;
import ltd.pepper.pepperminecart.type.PlainBlockCart;
import ltd.pepper.pepperminecart.type.VanillaMinecartCart;
import ltd.pepper.pepperminecart.type.WorkstationCart;
import org.bstats.bukkit.Metrics;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * PepperMinecart 主类：组装配置、伪事件保护、封闭的内置矿车类型、引擎与命令。
 * 注意：类不可声明为 final（MockBukkit 会子类化主类来加载插件）。
 */
public class PepperMinecartPlugin extends JavaPlugin {

    private static final int BSTATS_PLUGIN_ID = 21763;

    private PluginConfig config;
    private CartManager carts;

    PluginConfig pluginConfig() {
        return config;
    }

    CartManager carts() {
        return carts;
    }

    @Override
    public void onEnable() {
        this.config = new PluginConfig(this);
        BukkitEventProtection protection = new BukkitEventProtection(config::respectProtection);
        InteractionCooldown cooldown = new InteractionCooldown(config);
        CartMenus menus = new CartMenus(getLogger());

        PlainBlockCart plainBlock = new PlainBlockCart();
        List<CartType> builtinTypes = List.of(
                plainBlock,
                new WorkstationCart(),
                new AnvilCart(config),
                new ContainerCart(),
                new DispenserCart(config, getLogger()),
                new VanillaMinecartCart(config, getLogger()),
                new EnderChestCart(),
                new NoteBlockCart(),
                new BellCart(),
                new JukeboxCart(),
                new ComposterCart(),
                new CampfireCart(),
                new CakeCart()
        );
        this.carts = new CartManager(this, config, menus, protection, cooldown, plainBlock, builtinTypes);

        registerListeners(new CartListener(carts), menus, cooldown);
        for (CartType type : builtinTypes) {
            if (type instanceof Listener listener) {
                registerListeners(listener);
            }
        }
        carts.start();

        var command = getCommand("pepperminecart");
        if (command != null) {
            command.setExecutor(new PepperMinecartCommand(config, cooldown));
        } else {
            getLogger().severe("未找到命令 'pepperminecart'，请检查 plugin.yml 的 commands 段");
        }

        if (BSTATS_PLUGIN_ID > 0) {
            try {
                new Metrics(this, BSTATS_PLUGIN_ID);
            } catch (RuntimeException e) {
                getLogger().warning("bStats 统计初始化失败，已跳过：" + e);
            }
        }
        getLogger().info("PepperMinecart v" + getPluginMeta().getVersion() + " 已启用");
    }

    @Override
    public void onDisable() {
        if (carts != null) {
            carts.shutdown();
        }
        getLogger().info("PepperMinecart 已禁用");
    }

    private void registerListeners(Listener... listeners) {
        for (Listener listener : listeners) {
            getServer().getPluginManager().registerEvents(listener, this);
        }
    }
}
