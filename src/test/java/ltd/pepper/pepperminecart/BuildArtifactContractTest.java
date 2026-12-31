package ltd.pepper.pepperminecart;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** 构建产物契约：交付 jar 必须携带重定位后的 bstats 与 PepperLib，且无需外部前置插件。 */
class BuildArtifactContractTest {

    @Test
    void shadowJarContainsRelocatedBstatsAndDoesNotCollideWithThinJar() throws IOException {
        // 版本号只有一个来源：processResources 展开后的 plugin.yml。
        // 这里再硬编码一份，改版本号时就会漏改，并让 build/libs 里的旧产物把测试伪装成通过。
        String version = pluginVersion();
        Path fat = Path.of("build/libs/PepperMinecart-" + version + "-all.jar").toAbsolutePath();
        Path thin = Path.of("build/libs/PepperMinecart-" + version + ".jar").toAbsolutePath();

        assertTrue(Files.exists(thin), "应保留普通 jar（瘦包）产物: " + thin);
        assertTrue(Files.exists(fat), "shadowJar 应使用 -all 分类器，避免与瘦包同名互相覆盖: " + fat);
        assertTrue(containsPrefix(fat, "ltd/pepper/pepperminecart/libs/bstats/"), "shadowJar 应包含重定位后的 bstats 类");
        assertTrue(containsPrefix(fat, "ltd/pepper/pepperminecart/libs/pepperlib/"), "shadowJar 应包含重定位后的 PepperLib 类");
        assertFalse(containsPrefix(fat, "ltd/pepper/lib/"), "shadowJar 不应残留未重定位的 ltd/pepper/lib 类");
        assertFalse(containsPrefix(thin, "ltd/pepper/pepperminecart/libs/bstats/"), "普通 jar 不应包含 shadowJar 重定位类（否则两者输出路径发生冲突）");
        assertFalse(containsPrefix(thin, "ltd/pepper/pepperminecart/libs/pepperlib/"), "普通 jar 不应包含 shadowJar 重定位的 PepperLib 类");
    }

    @Test
    void packagedPluginMetadataPreservesChineseText() throws IOException {
        Path path = Path.of("build/libs/PepperMinecart-" + pluginVersion() + "-all.jar");
        try (JarFile jar = new JarFile(path.toFile());
             InputStream input = jar.getInputStream(jar.getJarEntry("plugin.yml"))) {
            String yaml = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(input.readAllBytes())).toString();
            assertTrue(yaml.contains("移动工作站与移动仓库"));
            assertFalse(yaml.contains("\uFFFD"));
            assertFalse(yaml.contains("PepperLib"), "shade 后 plugin.yml 不应再声明 PepperLib 前置依赖");
        }
    }

    private static String pluginVersion() throws IOException {
        try (InputStream in = BuildArtifactContractTest.class.getResourceAsStream("/plugin.yml")) {
            assertNotNull(in, "classpath 上应有 processResources 展开后的 plugin.yml");
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            Matcher matcher = Pattern.compile("(?m)^version:\\s*'?([^'\\s]+)'?\\s*$").matcher(text);
            assertTrue(matcher.find(), "plugin.yml 里应有 version 字段");
            return matcher.group(1);
        }
    }

    private static boolean containsPrefix(Path jarPath, String prefix) throws IOException {
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                if (entries.nextElement().getName().startsWith(prefix)) {
                    return true;
                }
            }
        }
        return false;
    }
}
