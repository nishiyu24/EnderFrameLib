package com.nishiyu.enderframelib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * ページを作る人のツールの MOD（{@code src/devtools}。EF13-7）が本体と分かれていること。本体はツールを名指さず（プレイヤーは本体だけを入れる）、ツールは本体の規則を
 * 守る。ツールを入れた画面の動きは {@code src/devtoolsTest} が見る。
 */
class DevToolsModTest {
    private static final Path SOURCES = Path.of("src/devtools/java");
    private static final String PACKAGE = "com/nishiyu/enderframelib/devtools/";
    private static final Pattern ENGINE_INTERNAL = Pattern.compile("io\\.github\\.bulixengine\\.(core|common|gl|lwjgl)\\b");

    private static Map<String, byte[]> jar() throws IOException { return ModJarInspector.read(Files.readAllBytes(Path.of(System.getProperty("devtoolsjar.path")))); }

    private static String text(Map<String, byte[]> jar, String name) {
        assertTrue(jar.containsKey(name), name + " が無い: " + jar.keySet());
        return new String(jar.get(name), StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("ツールの JAR には、ツールの型と説明だけが入る。本体もエンジンも入れない")
    void theJarHoldsOnlyTheTools() throws IOException {
        Map<String, byte[]> jar = jar();
        List<String> bad = new ArrayList<>();
        for (String name : jar.keySet()) {
            boolean ours = name.startsWith(PACKAGE) || name.startsWith("assets/enderframelib_devtools/") || name.startsWith("data/enderframelib_devtools/") || name.startsWith("META-INF/")
                    || name.equals("enderframelib_devtools.mixins.json");
            if (!ours || name.startsWith("META-INF/jarjar/")) bad.add(name);
            if (ModJarInspector.hasCarriageReturnInText(name, jar.get(name))) bad.add("改行に CR がある: " + name);
        }
        assertEquals(List.of(), bad);
        text(jar, "META-INF/LICENSE");
        String tool = text(jar, "META-INF/services/com.nishiyu.enderframelib.client.PageTool").strip();
        assertTrue(jar.containsKey(tool.replace('.', '/') + ".class"), "本体が見つける口の型: " + tool);
    }

    @Test
    @DisplayName("ツールは、同じ版の本体だけと組む（mods.toml と、公開する POM）")
    void theToolsNeedTheSameVersionOfTheMod() throws IOException {
        Matcher version = Pattern.compile("(?m)^mod_version=(\\S+)").matcher(Files.readString(Path.of("gradle.properties")));
        assertTrue(version.find());
        String toml = text(jar(), "META-INF/neoforge.mods.toml").replaceAll("\\s+", " ");
        assertTrue(toml.contains("modId=\"enderframelib_devtools\" version=\"" + version.group(1) + "\""), toml);
        assertTrue(toml.contains("modId=\"enderframelib\" type=\"required\" versionRange=\"[" + version.group(1) + "]\""), toml);
        String pom = Files.readString(Path.of(System.getProperty("devtoolspom.path"))).replaceAll("\\s+", "");
        assertTrue(pom.contains("<artifactId>enderframelib_devtools</artifactId><version>" + version.group(1) + "</version>"), pom);
        assertTrue(pom.contains("<artifactId>enderframelib</artifactId><version>" + version.group(1) + "</version><scope>compile</scope>"), pom);
    }

    @Test
    @DisplayName("ツールの JAR は、それだけで AI のツール（MCP）として動く（EF13-8）。版は MOD と同じ")
    void theJarRunsAsAnAiTool() throws Exception {
        Path answer = Files.createTempFile("mcp", ".txt"), asked = Files.createTempFile("mcp", ".json");
        try {
            Files.writeString(asked, "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{\"protocolVersion\":\"2025-06-18\"}}\n"
                    + "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/call\",\"params\":{\"name\":\"pages\"}}\n");
            Process run = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-jar", System.getProperty("devtoolsjar.path"), "--game", "no such game")
                    .redirectInput(asked.toFile()).redirectOutput(answer.toFile()).redirectError(ProcessBuilder.Redirect.INHERIT).start();
            assertTrue(run.waitFor(30, TimeUnit.SECONDS), "入力が終わったら、終わる");
            String all = Files.readString(answer);
            assertEquals(0, run.exitValue());
            Matcher version = Pattern.compile("(?m)^mod_version=(\\S+)").matcher(Files.readString(Path.of("gradle.properties")));
            assertTrue(version.find() && all.contains("\"version\":\"" + version.group(1) + "\""), all);
            assertTrue(all.contains("Minecraft is not running"), all);
        } finally {
            Files.deleteIfExists(answer);
            Files.deleteIfExists(asked);
        }
    }

    @Test
    @DisplayName("本体のソースは、ツールの MOD を名指さない")
    void theModDoesNotNameTheTools() throws IOException {
        List<String> bad = new ArrayList<>();
        for (Path root : List.of(Path.of("src/main/java"), Path.of("src/mc"))) {
            for (Path file : ModRatchetSupport.javaFiles(root)) {
                if (file.toString().replace('\\', '/').matches(".*/(devtools|gametest|devTest)/.*")) continue; // src/mc/<層> の、ツールと試験の側
                if (ModRatchetSupport.stripCommentsAndStrings(Files.readString(file), true).contains("enderframelib_devtools")
                        || ModRatchetSupport.stripCommentsAndStrings(Files.readString(file), true).contains("enderframelib.devtools")) bad.add(file.toString());
            }
        }
        assertEquals(List.of(), bad);
    }

    @Test
    @DisplayName("ツールのソースも、エンジンの公開 API だけを使い、継承・循環・受け手の規則を守る")
    void theToolsFollowTheRulesOfTheMod() throws IOException {
        List<String> bad = new ArrayList<>();
        Map<String, String> tools = new TreeMap<>(), mod = new TreeMap<>();
        for (Path file : ModRatchetSupport.javaFiles(SOURCES)) {
            String code = ModRatchetSupport.stripCommentsAndStrings(Files.readString(file), false), name = ModRatchetSupport.rel(SOURCES, file);
            tools.put(name, code);
            if (ENGINE_INTERNAL.matcher(code).find()) bad.add(name + ": エンジンの内部の型");
            if (ModHealthRatchetTest.listensInTypeInitializer(code)) bad.add(name + ": 型の初期化で受け手を登録している");
        }
        assertTrue(tools.size() >= 8, "走査したファイルが少なすぎる: " + tools.keySet());
        for (Path file : ModRatchetSupport.javaFiles(Path.of("src/main/java"))) mod.put(file.toString(), ModRatchetSupport.stripCommentsAndStrings(Files.readString(file), false));
        bad.addAll(ModRatchetSupport.singleChildSuperclasses(tools, mod));
        for (TreeSet<String> cycle : ModPackageGraph.cycles(ModPackageGraph.graph(SOURCES.resolve(PACKAGE)))) bad.add("パッケージの循環: " + cycle);
        assertEquals(List.of(), bad);
    }
}
