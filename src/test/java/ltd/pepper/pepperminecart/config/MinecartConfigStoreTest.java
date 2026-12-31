package ltd.pepper.pepperminecart.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import ltd.pepper.lib.config.Bindings;
import ltd.pepper.lib.config.ConfigFileStore;
import ltd.pepper.lib.config.ConfigValues;
import ltd.pepper.lib.config.IssueLevel;
import ltd.pepper.lib.yaml.YamlMap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MinecartConfigStoreTest {

    @TempDir
    Path dataFolder;

    private ConfigFileStore<PluginConfig.Model> loadStore() {
        return ConfigFileStore.load(
            PluginConfig.Model.class,
            dataFolder,
            "config.yml",
            MinecartConfigStoreTest.class.getClassLoader(),
            PluginConfig.Model::resolve);
    }

    @Test
    void emittedDefaultsMatchShippedConfigValues() throws IOException {
        try (InputStream in = MinecartConfigStoreTest.class.getResourceAsStream("/config.yml")) {
            String shippedText = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            String emitted = Bindings.defaultsText(PluginConfig.Model.class);
            assertEquals(YamlMap.parse(shippedText), YamlMap.parse(emitted), "模型出货默认文件与发布 config.yml 逐键相等");
        }
    }

    @Test
    void firstRunMaterializesAndSecondLoadKeepsAdminEdits() throws IOException {
        assertFalse(Files.exists(dataFolder.resolve("config.yml")));
        ConfigFileStore<PluginConfig.Model> store = loadStore();

        Path file = dataFolder.resolve("config.yml");
        assertTrue(Files.exists(file));
        assertTrue(store.text().contains("PepperMinecart 配置文件"));
        assertEquals(6, store.get().displayBlockOffset);
        assertTrue(store.lastIssues().isEmpty(), "发布配置装载无告警: " + store.lastIssues());

        Files.writeString(
            file,
            Files.readString(file, StandardCharsets.UTF_8).replace("display-block-offset: 6", "display-block-offset: 10"),
            StandardCharsets.UTF_8);
        ConfigFileStore<PluginConfig.Model> again = loadStore();

        assertEquals(10, again.get().displayBlockOffset);
    }

    @Test
    void commentsQueryableAndEditable() {
        ConfigFileStore<PluginConfig.Model> store = loadStore();

        assertFalse(store.blockComments("allow-all-blocks").isEmpty());
        store.setComments("allow-all-blocks", List.of("接线测试：黑白名单模式"), null);

        assertTrue(store.text().contains("# 接线测试：黑白名单模式"));
        assertTrue(store.text().contains("respect-protection: true"));
        assertEquals(List.of("接线测试：黑白名单模式"), store.blockComments("allow-all-blocks"));
    }

    @Test
    void valuesExposeMissingAndInvalidStatus() throws IOException {
        Path file = dataFolder.resolve("config.yml");
        Files.writeString(
            file,
            "# 精简\n"
                + "allow-all-blocks: true\n"
                + "display-block-offset: not-a-number\n",
            StandardCharsets.UTF_8);

        ConfigFileStore<PluginConfig.Model> store = loadStore();

        assertEquals(ConfigValues.Status.PRESENT, store.values().status("allow-all-blocks"));
        assertEquals(ConfigValues.Status.INVALID, store.values().status("display-block-offset"));
        assertEquals(ConfigValues.Status.MISSING, store.values().status("interaction-cooldown-ms"));
        assertTrue(store.values().missingKeys().contains("interaction-cooldown-ms"));
        assertFalse(store.values().allValidInResource());
        assertTrue(store.lastIssues().isEmpty(), "类型不符不记 issue: " + store.lastIssues());
        assertEquals(6, store.get().displayBlockOffset);
    }

    @Test
    void setRebindsModelImmediately() {
        ConfigFileStore<PluginConfig.Model> store = loadStore();

        store.set("display-block-offset", 12);

        assertEquals(12, store.get().displayBlockOffset);
        assertTrue(store.text().contains("display-block-offset: 12"));
    }

    @Test
    void upgradeAddsMissingKeysOnlyOnExplicitCall() throws IOException {
        loadStore();
        Path file = dataFolder.resolve("config.yml");
        String full = Files.readString(file, StandardCharsets.UTF_8);
        String pruned = full.lines()
            .filter(line -> !line.startsWith("respect-protection:"))
            .reduce("", (a, b) -> a + b + "\n", (a, b) -> a + b);
        Files.writeString(file, pruned, StandardCharsets.UTF_8);

        ConfigFileStore<PluginConfig.Model> prunedStore = loadStore();
        assertEquals(ConfigValues.Status.MISSING, prunedStore.values().status("respect-protection"));

        prunedStore.upgrade(2);

        String after = Files.readString(file, StandardCharsets.UTF_8);
        assertTrue(after.contains("respect-protection: true"));
        assertTrue(after.contains("allow-all-blocks"));
        assertTrue(Files.exists(dataFolder.resolve("config.yml.bak-v1")));
    }

    @Test
    void reloadKeepsServingAfterBrokenEdit() throws IOException {
        loadStore();
        Path file = dataFolder.resolve("config.yml");

        Files.writeString(file, "allow-all-blocks: [broken\n", StandardCharsets.UTF_8);
        ConfigFileStore<PluginConfig.Model> store = loadStore();

        assertTrue(store.get() != null);
        assertTrue(store.lastIssues().stream().anyMatch(i -> i.level() == IssueLevel.ERROR));
        assertFalse(Files.readString(file, StandardCharsets.UTF_8).isEmpty());
    }
}
