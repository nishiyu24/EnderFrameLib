package com.nishiyu.enderframelib;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.config.ConfigEntry;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** プレイヤーが見る文は言語ファイルにあり、英語と日本語が揃っている（EF5-6）。 */
class LanguageFilesTest {
    private static final Path CODE = Path.of("src/main/java/com/nishiyu/enderframelib");
    private static final Path DEVTOOLS = Path.of("src/devtools/java/com/nishiyu/enderframelib/devtools");
    private static final Pattern SLOT = Pattern.compile("%(?:(\\d+)\\$)?([a-zA-Z%])");
    /** 戻らない形（{@code *+}）にする: 戻れる形は 1 文字ごとに再帰し、引用符のずれた長いソースで、スタックが溢れることがある。 */
    private static final Pattern STRING = Pattern.compile("\"((?:[^\"\\\\]|\\\\.)*+)\"");
    /**
     * 訳さない文。{@code /ef debug} の表と {@code /ef dev profile} の計測は、不具合の報告に貼ってもらうもの。
     * GameTest は、プレイヤーの所では動かない。
     */
    private static final Set<String> NOT_FOR_PLAYERS = Set.of("FrameProfile.java");

    private final Map<String, String> en = LanguageFiles.read("en_us"), ja = LanguageFiles.read("ja_jp");
    private final Map<String, String> toolsEn = LanguageFiles.readDevTools("en_us"), toolsJa = LanguageFiles.readDevTools("ja_jp");

    @Test
    @DisplayName("英語と日本語は、同じ鍵が同じ順に並び、どの文にも同じ値が入る")
    void bothLanguagesSayTheSame() {
        sayTheSame(en, ja);
        sayTheSame(toolsEn, toolsJa);
    }

    @Test
    @DisplayName("画面に出る日本語は、ふつうの開発ツールと同じ言葉で書く（「頁」などの独自の言い換えを使わない）")
    void japaneseUsesTheUsualWords() {
        Pattern ours = Pattern.compile("頁|間違い|選択子|写す|見本|札|実体|粒子|品物|道具|世界|台本|遊ぶ人");
        List<String> odd = new ArrayList<>();
        for (Map<String, String> texts : List.of(ja, toolsJa)) texts.forEach((key, text) -> { if (ours.matcher(text).find()) odd.add(key + ": " + text); });
        assertEquals(List.of(), odd);
    }

    private static void sayTheSame(Map<String, String> en, Map<String, String> ja) {
        assertEquals(List.copyOf(en.keySet()), List.copyOf(ja.keySet()));
        List<String> bad = new ArrayList<>();
        en.forEach((key, text) -> {
            if (text.isBlank() || ja.get(key).isBlank()) bad.add("空: " + key);
            if (!slots(text).equals(slots(ja.get(key)))) bad.add(key + ": " + slots(text) + " と " + slots(ja.get(key)));
        });
        assertEquals(List.of(), bad);
    }

    /** 文に入る値の番号。値の無い {@code %} は、文を作るときに壊れるので、値を取らない文（設定の画面）だけに書ける。 */
    private static Set<Integer> slots(String text) {
        Set<Integer> out = new TreeSet<>();
        int next = 1;
        for (Matcher m = SLOT.matcher(text); m.find(); ) {
            if (m.group(2).equals("s")) out.add(m.group(1) != null ? Integer.parseInt(m.group(1)) : next++);
        }
        return out;
    }

    @Test
    @DisplayName("この MOD の設定は、名前・説明・区分・選ぶ値の文が全て言語ファイルにある")
    void everySettingIsTranslated() {
        Set<String> wanted = new TreeSet<>(Set.of("title"));
        for (Field f : EnderFrameBuiltInConfig.class.getFields()) {
            ConfigEntry entry = f.getAnnotation(ConfigEntry.class);
            if (entry == null) continue;
            assertEquals("", entry.label() + entry.description(), f.getName() + ": 文は言語ファイルに書く");
            wanted.addAll(List.of(f.getName(), f.getName() + ".tooltip", "category." + entry.category().toLowerCase(Locale.ROOT).replace(' ', '_')));
            if (f.getType().isEnum()) {
                // 数や倍率のように、どの言語でも同じ値は、設定ファイルの名前のまま出す
                for (Object value : f.getType().getEnumConstants()) if (!value.toString().matches("\\d.*")) wanted.add(f.getName() + "." + value);
            }
        }
        String prefix = "enderframelib.configuration.";
        Set<String> written = new TreeSet<>();
        for (String key : en.keySet()) if (key.startsWith(prefix)) written.add(key.substring(prefix.length()));
        assertEquals(wanted, written);
    }

    @Test
    @DisplayName("コードが使う鍵は全て言語ファイルにあり、使わない鍵は残っていない")
    void keysAndCodeAgree() throws IOException {
        Set<String> used = new TreeSet<>();
        for (Path file : ModRatchetSupport.javaFiles(CODE)) {
            String code = Files.readString(file, StandardCharsets.UTF_8), name = file.getFileName().toString();
            for (String key : strings(code, "(?:key\\.categories\\.enderframelib|(?:(?:commands|key|item|block|itemGroup)\\.)?enderframelib\\.[\\w.]*\\w)")) if (!key.matches("enderframelib\\.\\w+")) used.add(key);
            if (path(file).contains("/server/")) add(used, "commands.enderframelib.", strings(code, "(?:ui|hud|publish|session|state|screen|hologram|item)\\.(?!enderframelib)[a-z_.]+"));
            switch (name) {
                case "Replies.java" -> used.add("commands.enderframelib.ui.none");
                case "PageNarration.java" -> {
                    for (Matcher m = Pattern.compile("own\\((?:e\\.expanded\\(\\) \\? \"(\\w+)\" : )?\"([\\w.]+)\"").matcher(code); m.find(); ) {
                        if (m.group(1) != null) used.add("enderframelib.narrate." + m.group(1));
                        used.add("enderframelib.narrate." + m.group(2));
                    }
                }
                case "EnderConfigManager.java", "EnderConfigScreen.java" -> {
                    for (Matcher m = Pattern.compile("texts\\.common\\(\"(\\w+)\"").matcher(code); m.find(); ) used.add("enderframelib.config." + m.group(1));
                }
                case "BlockedSites.java" -> {
                    for (Matcher m = Pattern.compile("text\\((?:youtube \\? \"([\\w.]+)\" : )?\"([\\w.]+)\"").matcher(code); m.find(); ) {
                        if (m.group(1) != null) used.add("enderframelib.blocked." + m.group(1));
                        used.add("enderframelib.blocked." + m.group(2));
                    }
                }
                default -> { }
            }
        }
        Set<String> missing = new TreeSet<>(used);
        missing.removeAll(en.keySet());
        assertEquals(Set.of(), missing, "言語ファイルに無い鍵");
        Set<String> left = new TreeSet<>(en.keySet());
        left.removeAll(used);
        // 名前がゲームの登録から決まるもの、設定の項目（別の試験で見る）、理由の名前から作るもの
        left.removeIf(k -> k.matches("(item|block|itemGroup)\\..*") || k.startsWith("enderframelib.configuration.") || k.startsWith("enderframelib.notice."));
        assertEquals(Set.of(), left, "使っていない鍵");
    }

    @Test
    @DisplayName("DevTools のコードが使う鍵は全て DevTools か本体の言語ファイルにあり、使わない鍵は残っていない")
    void keysAndCodeOfDevToolsAgree() throws IOException {
        Set<String> used = new TreeSet<>();
        for (Path file : ModRatchetSupport.javaFiles(DEVTOOLS)) {
            String code = Files.readString(file, StandardCharsets.UTF_8).replaceAll("getProperty\\(\"[\\w.]+\"", ""); // 起動の引数の名前は、文言の鍵ではない
            used.addAll(strings(code, "(?:(?:commands|item|key)\\.)?enderframelib(?:_devtools)?\\.[\\w.]*\\w"));
            if (file.endsWith("ProblemLines.java")) {
                for (Matcher m = Pattern.compile("\\btext\\(\"([a-z_.]+)\"").matcher(code); m.find(); ) used.add("enderframelib_devtools.problem." + m.group(1));
            }
            if (file.endsWith("GameTree.java")) {
                for (Matcher m = Pattern.compile("facts\\.put\\(\"([a-z_]+)\"").matcher(code); m.find(); ) used.add("enderframelib_devtools.panel.game." + m.group(1));
            }
            if (!Set.of("DisplayRodMenu.java", "SelfDisplay.java").contains(file.getFileName().toString())) continue;
            for (Matcher m = Pattern.compile("\\btext\\((?:hud \\? \"([a-z_.]+)\" : )?\"([a-z_.]+)\"").matcher(code); m.find(); ) {
                if (m.group(1) != null) used.add("enderframelib_devtools.rod." + m.group(1));
                used.add("enderframelib_devtools.rod." + m.group(2));
            }
            add(used, "enderframelib_devtools.rod.", strings(code, "notice\\.[a-z_]+"));
            add(used, "enderframelib_devtools.rod.done.", List.of("block", "item", "self", "float")); // 対象の名前から作る
        }
        try (Stream<Path> pages = Files.walk(Path.of("src/devtools/resources"))) {
            for (Path page : pages.filter(p -> p.toString().endsWith(".html")).toList()) {
                for (Matcher m = Pattern.compile("\\{\\{i18n:(enderframelib[\\w.]*\\w)\\}\\}").matcher(Files.readString(page, StandardCharsets.UTF_8)); m.find(); ) used.add(m.group(1));
            }
        }
        Set<String> missing = new TreeSet<>(used);
        missing.removeAll(toolsEn.keySet());
        missing.removeAll(en.keySet());
        assertEquals(Set.of(), missing, "言語ファイルに無い鍵");
        Set<String> left = new TreeSet<>(toolsEn.keySet());
        left.removeAll(used);
        // 名前がゲームの登録と、Minecraft が付けた処理の名前から決まるもの、設定の項目（PanelThemeTest が見る）
        left.removeIf(k -> k.matches("(item|block|itemGroup)\\..*") || k.startsWith("enderframelib_devtools.time.") || k.startsWith("enderframelib_devtools.configuration."));
        assertEquals(Set.of(), left, "使っていない鍵");
    }

    @Test
    @DisplayName("コマンドの返事と制御棒のメニューは、文が求めるだけの値を渡す")
    void repliesPassEveryValue() throws IOException {
        List<String> bad = new ArrayList<>();
        int checked = 0;
        for (Path file : replies()) {
            boolean rod = path(file).contains("/display/");
            String code = ModRatchetSupport.stripCommentsAndStrings(Files.readString(file, StandardCharsets.UTF_8), true);
            for (Matcher m = Pattern.compile(rod ? "\\btext(?=\\()" : "\\bReplies\\.(?:text|tell|done|fail)(?=\\()").matcher(code); m.find(); ) {
                List<String> args = new ArrayList<>(arguments(code, m.end()));
                if (!rod && !m.group().endsWith("text")) args.remove(0); // 返す相手
                for (Matcher key = STRING.matcher(args.remove(0)); key.find(); ) {
                    String text = rod ? toolsEn.get("enderframelib_devtools.rod." + key.group(1)) : en.get("commands.enderframelib." + key.group(1));
                    if (text == null) continue; // 無い鍵は、上の試験が見る
                    checked++;
                    if (slots(text).size() != args.size()) bad.add(key.group(1) + ": 文は " + slots(text).size() + " 個、コードは " + args);
                }
            }
        }
        assertTrue(checked > 90, "見た返事が少なすぎる: " + checked);
        assertEquals(List.of(), bad);
    }

    /** 返事を書くコード: 本体のコマンドと、DevTools の制御棒のメニュー。 */
    private static List<Path> replies() throws IOException {
        List<Path> out = new ArrayList<>(ModRatchetSupport.javaFiles(CODE.resolve("server")));
        out.addAll(ModRatchetSupport.javaFiles(DEVTOOLS.resolve("display")));
        return out;
    }

    /** {@code open} の括弧の中の、カンマで分けた引数。 */
    private static List<String> arguments(String code, int open) {
        List<String> out = new ArrayList<>();
        int depth = 0, from = open + 1;
        boolean quoted = false;
        for (int i = open; ; i++) {
            char c = code.charAt(i);
            if (quoted) {
                if (c == '\\') i++;
                else if (c == '"') quoted = false;
            } else if (c == '"') quoted = true;
            else if ("([{".indexOf(c) >= 0) depth++;
            else if (")]}".indexOf(c) >= 0) depth--;
            if (depth == 0 || depth == 1 && c == ',' && !quoted) {
                out.add(code.substring(from, i).strip());
                from = i + 1;
            }
            if (depth == 0) return out;
        }
    }

    private static List<String> strings(String code, String wanted) {
        List<String> out = new ArrayList<>();
        for (Matcher m = STRING.matcher(code); m.find(); ) if (m.group(1).matches(wanted)) out.add(m.group(1));
        return out;
    }

    private static String path(Path file) { return file.toString().replace('\\', '/'); }

    private static void add(Set<String> used, String prefix, List<String> keys) {
        for (String k : keys) used.add(prefix + k);
    }

    @Test
    @DisplayName("画面とチャットに出す文を、コードに書かない")
    void noTextIsWrittenInTheCode() throws IOException {
        Pattern literal = Pattern.compile("Component\\.(?:literal|nullToEmpty)\\(\\s*\"[^\"]*\\p{L}{2,}[^\"]*\"");
        Pattern japanese = Pattern.compile("\"[^\"\\n]*[\\u3040-\\u30ff\\u4e00-\\u9fff][^\"\\n]*\"");
        List<String> bad = new ArrayList<>();
        int read = 0;
        List<Path> files = new ArrayList<>(ModRatchetSupport.javaFiles(CODE));
        files.addAll(ModRatchetSupport.javaFiles(DEVTOOLS));
        for (Path file : files) {
            String path = path(file);
            if (NOT_FOR_PLAYERS.contains(file.getFileName().toString())) continue;
            read++;
            String code = ModRatchetSupport.stripCommentsAndStrings(Files.readString(file, StandardCharsets.UTF_8), true).replaceAll("(?s)LOGGER\\s*\\.\\w+\\(.*?\\);", "");
            for (Matcher m = literal.matcher(code); m.find(); ) bad.add(file.getFileName() + ": " + m.group());
            if (path.contains("/server/") || path.contains("/client/gui/") || path.contains("/devtools/")) {
                for (Matcher m = japanese.matcher(code); m.find(); ) bad.add(file.getFileName() + ": " + m.group());
            }
        }
        assertTrue(read > 100, "読んだファイルが少なすぎる: " + read);
        assertEquals(List.of(), bad);
    }
}
