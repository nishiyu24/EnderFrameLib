package com.nishiyu.enderframelib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;
import net.neoforged.jarjar.selection.JarSelector;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * 別の MOD もエンジンを内包したとき、NeoForge の jarJar が実際に選ぶ版（M6f-7H-7B）。NeoForge 1.21.1 の読み込みと同じ選び手
 * （{@link JarSelector}）に、完成した配布 JAR の内包の一覧と、別の MOD の内包の一覧を渡して比べる。
 *
 * <p>選び手は成果物ごとに、範囲の重なりに入る版を 1 つ選ぶ（最も高い版ではない）。公式の装置は core と同じ版とだけ組む約束なので、
 * 3 成果物の版が揃わない選び方を通してはいけない: プレリリースの版は範囲をその版だけに固めて選び手に止めさせ、正式の版は
 * {@link EngineVersions#check} が MOD を作る最初に止める。</p>
 */
class BundledEngineSelectionTest {
    private static final String METADATA = "META-INF/jarjar/metadata.json";
    private static final String GROUP = "io.github.bulixengine";

    /** 選び手に渡す JAR（名前・内包の一覧の中身・内包した JAR の成果物と版）。 */
    private record Jar(String name, byte[] metadata, String artifact, String version) {
        @Override
        public String toString() {
            return name;
        }
    }

    private static Jar ours;
    private static String version;

    @BeforeAll
    static void readTheBuiltJar() throws IOException {
        String jar = System.getProperty("modjar.path");
        version = System.getProperty("modjar.version");
        assertNotNull(jar, "modjar.path が無い（build.gradle の test が渡す）");
        try (ZipFile zip = new ZipFile(jar)) {
            ours = new Jar("enderframelib", zip.getInputStream(zip.getEntry(METADATA)).readAllBytes(), null, null);
        }
    }

    private static boolean prerelease() {
        return version.contains("-");
    }

    /** 版の最後の数を 1 つ上げた版（2.0.0 → 2.0.1、2.0.0-rc.3 → 2.0.0-rc.4）。 */
    private static String newer() {
        Matcher m = Pattern.compile("(\\d+)$").matcher(version);
        assertTrue(m.find(), version);
        return version.substring(0, m.start()) + (Integer.parseInt(m.group(1)) + 1);
    }

    /** 別の MOD（{@code artifacts} を版 {@code v}、範囲 {@code [v, 次の長版)} で内包する。エンジンの利用者の既定の書き方）。 */
    private static Jar otherMod(String v, String... artifacts) {
        int major = Integer.parseInt(v.split("[.-]")[0]);
        JsonArray jars = new JsonArray();
        for (String a : artifacts) {
            JsonObject id = new JsonObject();
            id.addProperty("group", GROUP);
            id.addProperty("artifact", a);
            JsonObject ver = new JsonObject();
            ver.addProperty("range", "[" + v + "," + (major + 1) + ".0.0)");
            ver.addProperty("artifactVersion", v);
            JsonObject jar = new JsonObject();
            jar.add("identifier", id);
            jar.add("version", ver);
            jar.addProperty("path", "META-INF/jarjar/" + a + "-" + v + ".jar");
            jar.addProperty("isObfuscated", false);
            jars.add(jar);
        }
        JsonObject root = new JsonObject();
        root.add("jars", jars);
        return new Jar("other-mod", root.toString().getBytes(StandardCharsets.UTF_8), null, null);
    }

    /** 選び手が選んだ JAR（成果物 → 版）。選べなければ投げる。 */
    private static Map<String, String> select(Jar... mods) {
        List<Jar> chosen = JarSelector.detectAndSelect(List.of(mods), BundledEngineSelectionTest::read, BundledEngineSelectionTest::nested,
                Jar::name, BundledEngineSelectionTest::failure);
        Map<String, String> byArtifact = new TreeMap<>();
        for (Jar j : chosen) byArtifact.put(j.artifact(), j.version());
        return byArtifact;
    }

    private static Optional<InputStream> read(Jar jar, Path path) {
        if (jar.metadata() == null || !METADATA.equals(path.toString().replace('\\', '/'))) return Optional.empty();
        return Optional.of(new ByteArrayInputStream(jar.metadata()));
    }

    private static Optional<Jar> nested(Jar root, Path path) {
        String p = path.toString().replace('\\', '/');
        for (JsonElement e : JsonParser.parseString(new String(root.metadata(), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("jars")) {
            JsonObject j = e.getAsJsonObject();
            if (!p.equals(j.get("path").getAsString())) continue;
            return Optional.of(new Jar(root.name() + "!" + p, null, j.getAsJsonObject("identifier").get("artifact").getAsString(),
                    j.getAsJsonObject("version").get("artifactVersion").getAsString()));
        }
        return Optional.empty();
    }

    private static IllegalStateException failure(Collection<JarSelector.ResolutionFailureInformation<Jar>> failures) {
        List<String> names = new ArrayList<>();
        for (var f : failures) names.add(f.identifier().artifact() + ":" + f.failureReason());
        return new IllegalStateException("jarJar could not select " + names);
    }

    private static Map<String, Optional<String>> loaded(Map<String, String> selected) {
        Map<String, Optional<String>> m = new TreeMap<>();
        selected.forEach((a, v) -> m.put(a, Optional.of(v)));
        return m;
    }

    @Test
    void aloneTheThreeArtifactsLoadAtTheBuiltVersion() {
        Map<String, String> selected = select(ours);
        assertEquals(Map.of("bulix-core", version, "bulix-gl", version, "bulix-lwjgl", version), selected);
        assertEquals(List.of(), EngineVersions.problems(loaded(selected)));
    }

    @Test
    void anotherModWithTheSameThreeArtifactsAgrees() {
        Map<String, String> selected = select(ours, otherMod(version, "bulix-core", "bulix-gl", "bulix-lwjgl"));
        assertEquals(Map.of("bulix-core", version, "bulix-gl", version, "bulix-lwjgl", version), selected);
    }

    @Test
    void anotherModWithOnlyANewerCoreNeverRunsAMixedEngine() {
        Jar other = otherMod(newer(), "bulix-core");
        if (prerelease()) {
            // プレリリースの版は範囲をその版だけに固める: 別の版を持つ MOD とは選び手が止め、どの MOD が何を求めたかを画面に出す
            IllegalStateException e = assertThrows(IllegalStateException.class, () -> select(ours, other));
            assertTrue(e.getMessage().contains("bulix-core"), e.getMessage());
        } else {
            // 正式の版の範囲は次の長版まで: 選び手は core だけ新しい版を選ぶ。そのまま動かさず、MOD を作る最初に止める
            Map<String, String> selected = select(ours, other);
            assertEquals(newer(), selected.get("bulix-core"));
            assertEquals(version, selected.get("bulix-gl"), "選び手は成果物ごとに別々に選ぶ");
            assertFalse(EngineVersions.problems(loaded(selected)).isEmpty(), "版の混ざった組を起動時の照合が止める");
        }
    }

    @Test
    void anotherModWithTheThreeArtifactsAtANewerVersion() {
        Jar other = otherMod(newer(), "bulix-core", "bulix-gl", "bulix-lwjgl");
        if (prerelease()) {
            assertThrows(IllegalStateException.class, () -> select(ours, other), "プレリリースは同じ版とだけ組む");
        } else {
            // 3 成果物とも同じ長版の新しい版に揃う（小版の互換の約束の範囲）
            Map<String, String> selected = select(ours, other);
            assertEquals(Map.of("bulix-core", newer(), "bulix-gl", newer(), "bulix-lwjgl", newer()), selected);
            assertEquals(List.of(), EngineVersions.problems(loaded(selected)));
        }
    }
}
