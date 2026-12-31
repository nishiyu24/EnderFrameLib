package com.nishiyu.enderframelib;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * コピーして使うサンプル（{@code examples/}。EF11-4）が、いまの MOD と合っていること。サンプルの MOD を組んで動かすのは {@code scripts/check.sh}、KubeJS の一式を動かすのは
 * {@code KubeScriptGameTest}。配布 JAR に入らないことは {@link ModJarPackagingTest} が見る。
 */
class ExamplesTest {
    private static final Path MOD = Path.of("examples/tiny-quarry"), SCRIPTS = Path.of("examples/kubejs");
    private static final Pattern IMPORT = Pattern.compile("(?m)^import (?:static )?(com\\.nishiyu\\.enderframelib\\.[\\w.]+|io\\.github\\.bulixengine\\.[\\w.]+)");

    @Test
    @DisplayName("サンプルの MOD は、公開 API だけを使う")
    void theModUsesThePublicApiOnly() throws IOException {
        List<String> used = new ArrayList<>();
        for (Path file : files(MOD.resolve("src/main/java"), ".java")) {
            String source = read(file);
            for (Matcher m = IMPORT.matcher(source); m.find(); ) used.add(m.group(1));
            assertEquals(1, source.split("com\\.nishiyu\\.enderframelib|io\\.github\\.bulixengine", -1).length - IMPORT.matcher(source).results().count(), file + " に、import でない名指しがある");
        }
        assertTrue(used.contains("com.nishiyu.enderframelib.api.EnderFrameAPI"), "サンプルが API を使っている");
        assertEquals(List.of(), used.stream().filter(name -> !name.startsWith("com.nishiyu.enderframelib.api.")).toList(), "公開 API でないもの");
    }

    @Test
    @DisplayName("サンプルの MOD は、この MOD と同じ版とツールで組み、発行した JAR だけを引く")
    void theModIsBuiltWithTheSameVersions() throws IOException {
        Properties ours = properties(Path.of("gradle.properties")), theirs = properties(MOD.resolve("gradle.properties"));
        assertEquals(ours.getProperty("mod_version"), theirs.getProperty("enderframelib_version"));
        for (String key : List.of("minecraft_version", "neo_version")) assertEquals(ours.getProperty(key), theirs.getProperty(key), key);
        Pattern plugin = Pattern.compile("id '(net\\.neoforged\\.moddev|org\\.gradle\\.toolchains\\.foojay-resolver-convention)' version '([^']+)'");
        for (String file : List.of("build.gradle", "settings.gradle")) {
            String own = read(Path.of(file)), sample = read(MOD.resolve(file));
            Matcher a = plugin.matcher(own), b = plugin.matcher(sample);
            assertTrue(a.find() && b.find(), file);
            assertEquals(a.group(), b.group(), file + " のプラグイン");
            assertTrue(!sample.contains("includeBuild") && !sample.contains("mavenLocal"), file + " は、公開した成果物だけから組む");
        }
        for (String file : List.of("gradlew", "gradlew.bat", "gradle/wrapper/gradle-wrapper.jar", "gradle/wrapper/gradle-wrapper.properties")) {
            assertArrayEquals(Files.readAllBytes(Path.of(file)), Files.readAllBytes(MOD.resolve(file)), file);
        }
    }

    @Test
    @DisplayName("サンプルの MOD の文言は、英語と日本語で揃い、ページとコードの使うものが全てある")
    void everyTextIsTranslated() throws IOException {
        Path assets = MOD.resolve("src/main/resources/assets/tinyquarry");
        Set<String> english = keys(assets.resolve("lang/en_us.json"));
        assertEquals(english, keys(assets.resolve("lang/ja_jp.json")));
        Set<String> used = new TreeSet<>();
        for (Matcher m = Pattern.compile("\\{\\{i18n:([\\w.]+)}}").matcher(read(assets.resolve("enderframe_ui/quarry.html"))); m.find(); ) used.add(m.group(1));
        for (Matcher m = Pattern.compile("(?m)^        ([A-Z]+)\\(\"minecraft:").matcher(read(MOD.resolve("src/main/java/com/example/tinyquarry/Quarry.java"))); m.find(); ) {
            String key = "tinyquarry.upgrade." + m.group(1).toLowerCase(java.util.Locale.ROOT);
            used.addAll(List.of(key, key + ".about"));
        }
        for (Matcher m = Pattern.compile("translatable\\(\"([\\w.]+)\"").matcher(read(MOD.resolve("src/main/java/com/example/tinyquarry/QuarryCommand.java"))); m.find(); ) used.add(m.group(1));
        assertEquals(english, used, "ある文言と、使う文言");
    }

    @Test
    @DisplayName("KubeJS の一式には、画面・HUD・容れ物・ワールドの画面が 1 つずつあり、スクリプトの指すページがある")
    void theScriptsHaveTheirPages() throws IOException {
        Set<String> named = new TreeSet<>(), pages = new TreeSet<>();
        StringBuilder scripts = new StringBuilder();
        for (Path file : files(SCRIPTS.resolve("server_scripts"), ".js")) scripts.append(read(file));
        for (Matcher m = Pattern.compile("'quarry:(\\w+)'").matcher(scripts); m.find(); ) named.add(m.group(1));
        for (Matcher m = Pattern.compile("quarryPage\\(\\S+, '(\\w+)'\\)").matcher(scripts); m.find(); ) named.add(m.group(1));
        for (Path page : files(SCRIPTS.resolve("data/quarry/enderframe_ui"), ".html")) pages.add(page.getFileName().toString().replace(".html", ""));
        assertEquals(Set.of("screen", "hud", "cart", "board"), named);
        assertEquals(named, pages);
        // KubeJS の JavaScript（Rhino）は、繰り返しの中の const を 1 回目の値のままにする
        String[] loop = {""};
        scripts.toString().lines().forEach(line -> {
            if (line.matches("\\s*for \\(.*\\{")) loop[0] = line.replaceAll("\\S.*", "") + "}";
            else if (line.equals(loop[0])) loop[0] = "";
            else assertTrue(loop[0].isEmpty() || !line.strip().startsWith("const "), "for の中の const: " + line);
        });
    }

    private static Set<String> keys(Path json) throws IOException { return new TreeSet<>(JsonParser.parseString(read(json)).getAsJsonObject().keySet()); }

    private static Properties properties(Path file) throws IOException {
        Properties out = new Properties();
        try (var in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { out.load(in); }
        return out;
    }

    private static List<Path> files(Path root, String end) throws IOException {
        try (Stream<Path> all = Files.walk(root)) { return all.filter(file -> file.toString().endsWith(end)).sorted().toList(); }
    }

    private static String read(Path file) throws IOException { return Files.readString(file, StandardCharsets.UTF_8).replace("\r\n", "\n"); }
}
