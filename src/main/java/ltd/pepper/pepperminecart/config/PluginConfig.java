package ltd.pepper.pepperminecart.config;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import ltd.pepper.lib.config.Bindings;
import ltd.pepper.lib.config.ConfigComment;
import ltd.pepper.lib.config.ConfigFileStore;
import ltd.pepper.lib.config.ConfigHeader;
import ltd.pepper.lib.config.ConfigIssue;
import ltd.pepper.lib.config.ConfigModel;
import ltd.pepper.lib.config.ConfigPath;
import ltd.pepper.lib.config.ConfigRange;
import ltd.pepper.lib.config.ConfigValues;
import ltd.pepper.lib.config.IssueCollector;
import ltd.pepper.lib.config.IssueLevel;
import ltd.pepper.lib.yaml.YamlMap;
import org.bukkit.Material;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * PepperMinecart {@code config.yml} 配置模型与门面（基于 PepperLib {@code @ConfigModel} + {@code ConfigFileStore}）。
 */
public class PluginConfig {

    @ConfigModel
    @ConfigHeader({
        "PepperMinecart 配置文件",
        "修改后执行 /pm reload（别名 /pepperminecart reload）热重载，无需重启服务器"
    })
    public static class Model {

        @ConfigComment({
            "true  = 除 disabled-blocks 外所有方块都允许放置",
            "false = 仅允许 enabled-blocks 中列出的方块"
        })
        @ConfigPath("allow-all-blocks")
        public boolean allowAllBlocks = true;

        @ConfigComment("禁止放置的方块（allow-all-blocks: true 时生效），填写方块材质名")
        @ConfigPath("disabled-blocks")
        public List<String> disabledBlocks = List.of("BEDROCK", "BARRIER");

        @ConfigComment("仅允许放置的方块（allow-all-blocks: false 时生效）")
        @ConfigPath("enabled-blocks")
        public List<String> enabledBlocks = List.of();

        @ConfigComment({
            "与领地类插件协作：放置/取下时模拟 BlockPlaceEvent/BlockBreakEvent，",
            "被其他插件取消则禁止操作。关闭后为纯实体交互，不受领地限制。"
        })
        @ConfigPath("respect-protection")
        public boolean respectProtection = true;

        @ConfigComment("方块在矿车上的显示高度（单位 1/16 格），根据视觉效果调整")
        @ConfigRange(min = 0, max = 16, clamp = true)
        @ConfigPath("display-block-offset")
        public int displayBlockOffset = 6;

        @ConfigComment("玩家与矿车交互的最小间隔（毫秒），防止快速连点")
        @ConfigRange(min = 0, clamp = true)
        @ConfigPath("interaction-cooldown-ms")
        public int interactionCooldownMs = 250;

        @ConfigComment("放置方块音效")
        @ConfigPath("sounds.place")
        public boolean soundPlace = true;

        @ConfigComment("取下方块音效")
        @ConfigPath("sounds.take-off")
        public boolean soundTakeOff = true;

        @ConfigComment({
            "是否允许潜行取下原版特殊矿车上的物品（箱子矿车→箱子、漏斗矿车→漏斗等，",
            "矿车还原为普通矿车；世界上已存在的原版矿车同样适用）。",
            "false - 原版特殊矿车一律不能取下（内容仍可通过原版界面访问）"
        })
        @ConfigPath("vanilla-carts.allow-pickup")
        public boolean vanillaCartPickupAllowed = true;

        @ConfigPath("anvil-damage.enabled")
        public boolean anvilDamageEnabled = true;

        @ConfigComment("每次取走修复结果时铁砧损坏的概率（0.0 - 1.0）")
        @ConfigRange(min = 0.0, max = 1.0, clamp = true)
        @ConfigPath("anvil-damage.chance-per-use")
        public double anvilDamageChance = 0.12;

        @ConfigComment("两次弹出物品的最小间隔（tick，20 tick = 1 秒）")
        @ConfigRange(min = 1, max = 1200, clamp = true)
        @ConfigPath("dispenser-cart.cooldown-ticks")
        public int dispenserCooldownTicks = 40;

        @ConfigComment("弹出位置的随机偏移（格）")
        @ConfigRange(min = 0.0, max = 8.0, clamp = true)
        @ConfigPath("dispenser-cart.eject-offset")
        public double dispenserEjectOffset = 0.6;

        @ConfigComment("弹出初速度")
        @ConfigRange(min = 0.0, max = 4.0, clamp = true)
        @ConfigPath("dispenser-cart.eject-speed")
        public double dispenserEjectSpeed = 0.5;

        transient Set<Material> disabledBlocksResolved = Set.of();
        transient Set<Material> enabledBlocksResolved = Set.of();

        public static void resolve(Model m, IssueCollector issues) {
            m.disabledBlocksResolved = parseMaterials(m.disabledBlocks, "disabled-blocks", issues);
            m.enabledBlocksResolved = parseMaterials(m.enabledBlocks, "enabled-blocks", issues);
        }

        private static Set<Material> parseMaterials(List<String> names, String path, IssueCollector issues) {
            Set<Material> out = new HashSet<>();
            for (String name : names) {
                Material mat = Material.matchMaterial(name.trim());
                if (mat == null) {
                    issues.add(new ConfigIssue(
                            IssueLevel.WARN, path, "config.yml 中的材质不存在: " + name, "修正材质名"));
                    continue;
                }
                try {
                    if (!mat.isBlock()) {
                        issues.add(new ConfigIssue(
                                IssueLevel.WARN, path, "config.yml 中的材质不是方块，已忽略: " + name, "修正材质名"));
                        continue;
                    }
                } catch (RuntimeException ignored) {
                    // 无服务端注册表的测试环境无法判定，接受该材质
                }
                out.add(mat);
            }
            return Collections.unmodifiableSet(out);
        }
    }

    private final ConfigFileStore<Model> store;
    private final Logger logger;
    private volatile Model current;

    public PluginConfig(JavaPlugin plugin) {
        this.logger = plugin == null ? null : plugin.getLogger();
        this.store = plugin == null
                ? null
                : ConfigFileStore.load(
                        Model.class,
                        plugin.getDataFolder().toPath(),
                        "config.yml",
                        plugin.getClass().getClassLoader(),
                        Model::resolve);
        this.current = this.store != null ? this.store.get() : null;
        warnIssues("配置装载");
    }

    static PluginConfig fromYaml(String yaml) {
        IssueCollector issues = new IssueCollector();
        Model model = Bindings.load(Model.class, YamlMap.parse(yaml), issues, Model::resolve);
        return new PluginConfig(model, issues);
    }

    static PluginConfig fromMap(Map<String, Object> values) {
        IssueCollector issues = new IssueCollector();
        Model model = Bindings.load(Model.class, nest(values), issues, Model::resolve);
        return new PluginConfig(model, issues);
    }

    private PluginConfig(Model fixed, IssueCollector issues) {
        this.logger = null;
        this.store = null;
        this.current = fixed;
        warnIssues(issues);
    }

    public void apply(Map<String, Object> values) {
        IssueCollector issues = new IssueCollector();
        this.current = Bindings.load(Model.class, nest(values), issues, Model::resolve);
        warnIssues(issues);
    }

    private static Map<String, Object> nest(Map<String, Object> flat) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : flat.entrySet()) {
            String[] segs = e.getKey().split("\\.");
            Map<String, Object> cur = out;
            for (int i = 0; i < segs.length - 1; i++) {
                Object next = cur.get(segs[i]);
                if (!(next instanceof Map<?, ?>)) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    cur.put(segs[i], m);
                    cur = m;
                } else {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> m = (Map<String, Object>) next;
                    cur = m;
                }
            }
            cur.put(segs[segs.length - 1], e.getValue());
        }
        return out;
    }

    private void warnIssues(String phase) {
        if (store != null && logger != null) {
            for (ConfigIssue i : store.lastIssues()) {
                if (i.level() == IssueLevel.WARN) {
                    logger.warning(phase + "：" + i.path() + " " + i.message());
                }
            }
        }
    }

    private void warnIssues(IssueCollector issues) {
        if (logger == null) {
            return;
        }
        for (ConfigIssue i : issues.issues()) {
            if (i.level() == IssueLevel.WARN) {
                logger.warning("配置解析： " + i.path() + " " + i.message());
            }
        }
    }

    public void reload() {
        if (store == null) {
            return;
        }
        store.reload();
        this.current = store.get();
        warnIssues("配置重载");
    }

    public ConfigFileStore<Model> store() {
        return this.store;
    }

    public ConfigValues values() {
        return this.store == null ? null : this.store.values();
    }

    public boolean migrated() {
        return this.store != null && this.store.migrated();
    }

    public boolean allowAllBlocks() {
        return current.allowAllBlocks;
    }

    public Set<Material> disabledBlocks() {
        return Collections.unmodifiableSet(current.disabledBlocksResolved);
    }

    public Set<Material> enabledBlocks() {
        return Collections.unmodifiableSet(current.enabledBlocksResolved);
    }

    public boolean isBlockAllowed(Material material) {
        if (material == null) {
            return false;
        }
        Model m = current;
        return m.allowAllBlocks
                ? !m.disabledBlocksResolved.contains(material)
                : m.enabledBlocksResolved.contains(material);
    }

    public boolean respectProtection() {
        return current.respectProtection;
    }

    public int displayBlockOffset() {
        return current.displayBlockOffset;
    }

    public int interactionCooldownMs() {
        return current.interactionCooldownMs;
    }

    public boolean soundPlace() {
        return current.soundPlace;
    }

    public boolean soundTakeOff() {
        return current.soundTakeOff;
    }

    public boolean vanillaCartPickupAllowed() {
        return current.vanillaCartPickupAllowed;
    }

    public boolean anvilDamageEnabled() {
        return current.anvilDamageEnabled;
    }

    public double anvilDamageChance() {
        return current.anvilDamageChance;
    }

    public int dispenserCooldownTicks() {
        return current.dispenserCooldownTicks;
    }

    public double dispenserEjectOffset() {
        return current.dispenserEjectOffset;
    }

    public double dispenserEjectSpeed() {
        return current.dispenserEjectSpeed;
    }
}
