package com.nishiyu.enderframelib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.UnaryOperator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 配布 JAR がエンジンを jarJar で内包していること（M6f-7H-5。旧 verifyModJarServices の後継）。
 *
 * <p>build.gradle が完成した JAR（{@code modjar.path}）、jarJar の構成が解決した入力（{@code modjar.inputs}）と求める版
 * （{@code modjar.version}）を渡す。実物を {@link ModJarInspector} に掛けて欠陥 0 を確かめ、実物に欠陥を 1 つずつ入れたコピーが
 * それぞれ落ちることで検査そのものを確かめる。</p>
 */
class ModJarPackagingTest {
    private static final Set<String> ARTIFACTS = Set.of("bulix-core", "bulix-gl", "bulix-lwjgl");

    private static Path modJar;
    private static Map<String, Path> inputs;
    private static String version;

    @TempDir
    Path tmp;

    @BeforeAll
    static void readTheBuild() {
        String jar = System.getProperty("modjar.path");
        String in = System.getProperty("modjar.inputs");
        version = System.getProperty("modjar.version");
        assertNotNull(jar, "modjar.path が無い（build.gradle の test が渡す）");
        assertNotNull(in, "modjar.inputs が無い");
        assertNotNull(version, "modjar.version が無い");
        modJar = Path.of(jar);
        inputs = new TreeMap<>();
        for (String item : in.split("\\|")) {
            int eq = item.indexOf('=');
            inputs.put(item.substring(0, eq), Path.of(item.substring(eq + 1)));
        }
    }

    @Test
    void theBuiltJarEmbedsTheThreeEngineJarsUnchanged() throws IOException {
        assertEquals(List.of(), ModJarInspector.inspect(modJar, inputs, version, ARTIFACTS));
    }

    @Test
    void classesExpandedAtTheRootAreCaught() throws IOException {
        assertCaught("根に io/github/bulixengine/", m -> put(m, "io/github/bulixengine/host/BulixEngine.class", new byte[] {1}));
        assertCaught("根に module-info.class", m -> put(m, "module-info.class", new byte[] {1}));
        assertCaught("根にエンジンのサービス登録", m -> put(m, "META-INF/services/io.github.bulixengine.platform.gpu.GpuBackendProvider",
                "x.Y\n".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void librariesTheGameShipsAndDevSamplesAreCaught() throws IOException {
        assertCaught("根に org/lwjgl/", m -> put(m, "org/lwjgl/Version.class", new byte[] {1}));
        assertCaught("根に com/google/gson/", m -> put(m, "com/google/gson/Gson.class", new byte[] {1}));
        assertCaught("根に com/nishiyu/enderframelib/devtest/", m -> put(m, "com/nishiyu/enderframelib/devtest/BlocksApp.class", new byte[] {1}));
        assertCaught("根に com/example/", m -> put(m, "com/example/tinyquarry/TinyQuarry.class", new byte[] {1})); // examples/（EF11-4）
        assertCaught("根に data/quarry/", m -> put(m, "data/quarry/enderframe_ui/hud.html", new byte[] {'x'}));
        for (String test : List.of("com/nishiyu/enderframelib/gametest/PackagingProbe.class", "data/enderframelib/structure/empty_floor.nbt", "assets/enderframelib/media/h264_aac.mp4", // src/gametest（EF13-11）
                "data/enderframelib/enderframe_ui/hud_test.html", "assets/enderframelib/enderframe_ui/state_test.html")) assertCaught("試験の物がある: " + test, m -> put(m, test, new byte[] {1}));
        for (String tool : List.of("com/nishiyu/enderframelib/devtools/DevTools.class", "assets/enderframelib/models/item/display_rod.json", "assets/enderframelib/enderframe_ui/linux_desktop.html", // src/devtools（EF13-11）
                "assets/enderframelib/preview/enderframe-devkit.js", "data/enderframelib/enderframe_ui/showcase.html", "data/enderframelib/loot_table/blocks/display_block.json"))
            assertCaught("開発用の物がある: " + tool, m -> put(m, tool, new byte[] {'x'}));
        assertCaught("内包した JAR", m -> put(m, ModJarInspector.JARJAR_DIR + "lwjgl-3.3.3.jar", new byte[] {1}));
    }

    /** EF12-2: KubeJS の無い起動で落ちないよう、連携のパッケージの外からは KubeJS の型も連携の型も名指さない。 */
    @Test
    void aMissingKubeJsPluginIsCaught() throws IOException {
        byte[] plugin = ModJarInspector.read(Files.readAllBytes(modJar)).get("com/nishiyu/enderframelib/kubejs/EnderFrameKubePlugin.class");
        assertNotNull(plugin, "配布 JAR に KubeJS との連携が無い");
        assertCaught("kubejs.plugins.txt の指す型が無い", m -> m.remove("com/nishiyu/enderframelib/kubejs/EnderFrameKubePlugin.class"));
        assertCaught("kubejs.plugins.txt の指す型が無い", m -> m.remove("kubejs.plugins.txt"));
    }

    /** EF6-5・EF7-5・EF12-2・EF12-3: ほかの MOD の無い起動で落ちないよう、連携のパッケージの外からは、相手の型も連携の型も名指さない。 */
    @Test
    void aReferenceToAnotherModOutsideItsIntegrationIsCaught() throws IOException {
        for (List<String> each : List.of(List.of("JEI", "client/jei/JeiIntegration", "mezz/jei/api/IModPlugin"), List.of("EMI", "client/emi/EmiIntegration", "dev/emi/emi/api/EmiPlugin"),
                List.of("REI", "client/rei/ReiIntegration", "me/shedaniel/rei/api/client/plugins/REIClientPlugin"), List.of("KubeJS", "kubejs/EnderFrameKubePlugin", "dev/latvian/mods/kubejs/KubeJS"),
                List.of("Rhino", "client/script/RhinoPages", "dev/latvian/mods/rhino/Context"))) {
            String mod = each.get(0), ours = "com/nishiyu/enderframelib/" + each.get(1) + ".class", other = "com/nishiyu/enderframelib/client/Other.class";
            byte[] integration = ModJarInspector.read(Files.readAllBytes(modJar)).get(ours);
            assertNotNull(integration, "配布 JAR に " + mod + " との連携が無い");
            assertCaught(mod + " の無い起動で読まれる型が " + mod + " の連携を名指す: " + other, m -> put(m, other, integration));
            assertCaught("根に " + mod + " がある", m -> put(m, each.get(2) + ".class", new byte[] {1}));
            assertCaught(mod + " との連携が無い", m -> m.remove(ours));
        }
    }

    /** EF7-1: 新しい NeoForge を断る範囲と、配布元・報告先の抜け。 */
    @Test
    void aModDescriptionThatRefusesNewerNeoForgeIsCaught() throws IOException {
        String toml = "META-INF/neoforge.mods.toml";
        assertCaught("新しい NeoForge を断る", m -> m.put(toml, new String(m.get(toml), StandardCharsets.UTF_8)
                .replaceFirst("versionRange=\"\\[21\\.1\\.(\\d+),\\)\"", "versionRange=\"[21.1.$1]\"").getBytes(StandardCharsets.UTF_8)));
        assertCaught("issueTrackerURL", m -> m.put(toml, new String(m.get(toml), StandardCharsets.UTF_8)
                .replace("issueTrackerURL", "x").getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void aMissingVideoSampleOrABranchUrlIsCaught() throws IOException {
        String page = "data/enderframelib/enderframe_ui/video.html";
        assertCaught("動画の資源 enderframelib:media/none.webm が無い", m -> put(m, page, "<video src='enderframelib:media/none.webm'></video>".getBytes(StandardCharsets.UTF_8)));
        assertCaught("版を固定していない GitHub の URL", m -> put(m, page, "<img src='https://raw.githubusercontent.com/o/r/dev/a.png'>".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void aWrongVersionOrAMissingArtifactIsCaught() throws IOException {
        assertCaught("の内包した版が", m -> rewriteMetadata(m, s -> s.replaceFirst("\"artifactVersion\": \"" + version.replace(".", "\\.") + "\"",
                "\"artifactVersion\": \"1.9.0\"")));
        assertCaught("の範囲", m -> rewriteMetadata(m, s -> s.replaceFirst("\"range\": \"\\[" + java.util.regex.Pattern.quote(version), "\"range\": \"[1.0.0")));
        assertCaught("内包の一覧が", m -> {
            m.remove(ModJarInspector.JARJAR_DIR + "bulix-gl-" + version + ".jar");
            rewriteMetadata(m, s -> s.replaceFirst("(?s)\\{\\s*\"identifier\": \\{\\s*\"group\": \"io.github.bulixengine\",\\s*\"artifact\": \"bulix-gl\".*?\"isObfuscated\": false\\s*},", ""));
        });
        assertCaught(ModJarInspector.METADATA + " が無い", m -> m.remove(ModJarInspector.METADATA));
        assertCaught("根に META-INF/NOTICE が無い", m -> m.remove("META-INF/NOTICE"));
    }

    /** M6f-7H-8: 作業木の CRLF（Windows の autocrlf）や jarJar が OS の改行で書く一覧が JAR に入れば落ちる。画像などのバイナリは見ない。 */
    @Test
    void aCarriageReturnInATextEntryIsCaught() throws IOException {
        String page = "assets/enderframelib/css/minecraft.css";
        assertCaught("テキストの項目の改行に CR がある: " + page, m -> m.put(page, new String(m.get(page), StandardCharsets.UTF_8)
                .replace("\n", "\r\n").getBytes(StandardCharsets.UTF_8)));
        assertCaught("テキストの項目の改行に CR がある: " + ModJarInspector.METADATA, m -> rewriteMetadata(m, s -> s.replace("\n", "\r\n")));
        Path withBinary = mutate(m -> m.put("assets/enderframelib/textures/x.png", new byte[] {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'}));
        assertEquals(List.of(), ModJarInspector.inspect(withBinary, inputs, version, ARTIFACTS));
    }

    @Test
    void anEmbeddedJarThatDiffersFromTheInputOrLosesARegistrationIsCaught() throws IOException {
        String core = ModJarInspector.JARJAR_DIR + "bulix-core-" + version + ".jar";
        // 登録を 1 つ消す: 入力と違い、記述子の provides とも合わない
        UnaryOperator<Map<String, byte[]>> dropService = nested -> {
            nested.keySet().removeIf(n -> n.startsWith("META-INF/services/") && n.endsWith("ColorSyntax"));
            return nested;
        };
        Path broken = mutate(m -> m.put(core, rezip(m.get(core), dropService)));
        List<String> problems = ModJarInspector.inspect(broken, inputs, version, ARTIFACTS);
        assertTrue(problems.stream().anyMatch(p -> p.contains("SHA-256")), problems.toString());
        assertTrue(problems.stream().anyMatch(p -> p.contains("provides")), problems.toString());
        // 記述子を消す: 明示のモジュールでなくなる
        assertCaught("module-info.class が無い（明示のモジュールでない）", m -> m.put(core, rezip(m.get(core), nested -> {
            nested.remove("module-info.class");
            return nested;
        })));
    }

    // ---- 実物のコピーに欠陥を入れる ----

    private interface Mutation {
        void apply(Map<String, byte[]> entries) throws IOException;
    }

    private void assertCaught(String expected, Mutation mutation) throws IOException {
        List<String> problems = ModJarInspector.inspect(mutate(mutation), inputs, version, ARTIFACTS);
        assertTrue(problems.stream().anyMatch(p -> p.contains(expected)), "「" + expected + "」を拾うはず: " + problems);
    }

    private Path mutate(Mutation mutation) throws IOException {
        Map<String, byte[]> entries = ModJarInspector.read(Files.readAllBytes(modJar));
        mutation.apply(entries);
        Path out = Files.createTempFile(tmp, "mutated", ".jar");
        Files.write(out, zip(entries));
        return out;
    }

    private static void put(Map<String, byte[]> entries, String name, byte[] bytes) {
        entries.put(name, bytes);
    }

    private static void rewriteMetadata(Map<String, byte[]> entries, UnaryOperator<String> edit) {
        String before = new String(entries.get(ModJarInspector.METADATA), StandardCharsets.UTF_8);
        String after = edit.apply(before);
        assertTrue(!after.equals(before), "metadata.json の書き換えが当たらない（形が変わったか）");
        entries.put(ModJarInspector.METADATA, after.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] rezip(byte[] jar, UnaryOperator<Map<String, byte[]>> edit) throws IOException {
        return zip(edit.apply(new LinkedHashMap<>(ModJarInspector.read(jar))));
    }

    private static byte[] zip(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                z.putNextEntry(new ZipEntry(e.getKey()));
                z.write(e.getValue());
                z.closeEntry();
            }
        }
        return out.toByteArray();
    }
}
