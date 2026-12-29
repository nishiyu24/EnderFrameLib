package com.nishiyu.enderframelib;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** ほかの版の Minecraft で組む設定・改名の表・差し替えのソース（{@code src/mc}。EF7-3）が、build.gradle の読む形で、MOD の規則を守るか。 */
class OtherMinecraftVersionsTest {
    private static final Path MC = Path.of("src/mc");
    private static final Pattern ENGINE_INTERNAL = Pattern.compile("io\\.github\\.bulixengine\\.(core|common)\\b");
    private static final Pattern MEMBER_RULE = Pattern.compile("^~(?:\\[(.+?)\\])? (.+?) => ?(.*)$");

    private static List<Path> in(String end) throws IOException {
        try (Stream<Path> files = Files.list(MC)) {
            return files.filter(f -> f.getFileName().toString().endsWith(end)).sorted().toList();
        }
    }

    @Test
    @DisplayName("版の設定は、要る値と、在る層だけを書く")
    void eachVersionNamesItsValuesAndLayers() throws IOException {
        List<String> bad = new ArrayList<>();
        assertFalse(in(".properties").isEmpty());
        for (Path file : in(".properties")) {
            Properties values = new Properties();
            try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                values.load(in);
            }
            for (String key : List.of("minecraft_version_range", "neo_version", "java", "jei_api_version", "layers")) {
                if (values.getProperty(key, "").isBlank()) bad.add(file + ": " + key + " が無い");
            }
            for (String layer : values.getProperty("layers", "").split(",")) {
                if (!Files.isRegularFile(MC.resolve(layer.trim() + ".renames"))) bad.add(file + ": 層 " + layer + " の改名の表が無い");
            }
        }
        assertEquals(List.of(), bad);
    }

    @Test
    @DisplayName("改名の表は、読める行だけで、同じ名前を 2 度替えない")
    void theRenameTablesAreReadable() throws IOException {
        List<String> bad = new ArrayList<>();
        for (Path file : in(".renames")) {
            Set<String> from = new HashSet<>();
            for (String row : Files.readAllLines(file)) {
                if (row.isBlank() || row.startsWith("#")) continue;
                var member = MEMBER_RULE.matcher(row);
                if (member.matches()) Pattern.compile(member.group(2)); // 読めない正規表現なら例外
                else if (row.startsWith("~") || row.trim().split("\\s+").length != 2) bad.add(file + ": 読めない行: " + row);
                else if (!from.add(row.trim().split("\\s+")[0])) bad.add(file + ": 2 度替える: " + row);
            }
        }
        assertEquals(List.of(), bad);
    }

    @Test
    @DisplayName("差し替えのソースも、エンジンの内部の型を使わず、行数の上限を守る")
    void theReplacedSourcesFollowTheRulesOfTheMod() throws IOException {
        List<String> bad = new ArrayList<>();
        for (Path file : ModRatchetSupport.javaFiles(MC)) {
            String code = ModRatchetSupport.stripCommentsAndStrings(Files.readString(file), false);
            if (ENGINE_INTERNAL.matcher(code).find()) bad.add(file + ": エンジンの内部の型");
            if (ModRatchetSupport.codeLines(file) > ModHealthRatchetTest.NEW_CLASS_MAX_LINES) bad.add(file + ": 行数が多すぎる");
        }
        assertEquals(List.of(), bad);
    }
}
