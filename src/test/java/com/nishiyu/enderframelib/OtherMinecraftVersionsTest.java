package com.nishiyu.enderframelib;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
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
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ほかの版の Minecraft で組む設定・改名の表・差し替えのソース（{@code src/mc}。EF7-3）が、build.gradle の読む形で、MOD の規則を守るか。 */
class OtherMinecraftVersionsTest {
    private static final Path MC = Path.of("src/mc");
    private static final Pattern ENGINE_INTERNAL = Pattern.compile("io\\.github\\.bulixengine\\.(core|common)\\b");
    private static final Pattern KEPT_EVENT = Pattern.compile("private (?:final )?(?:@Nullable )?\\w*Event \\w+\\s*[;=]");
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

    /** 一覧に無い Mixin は、組んでも起動しても気付かず、初めて使う所で落ちる。26 は、一覧のファイルごと差し替える。 */
    @Test
    @DisplayName("どの版でも、Mixin の一覧に、その版で組む Mixin が全て載っている")
    void everyMixinIsListedInEveryVersion() throws IOException {
        List<String> bad = new ArrayList<>();
        checkMixins(bad, "1.21.1", List.of(), "");
        for (Path file : in(".properties")) {
            Properties values = new Properties();
            try (Reader in = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                values.load(in);
            }
            checkMixins(bad, file.getFileName().toString(), List.of(values.getProperty("layers").split(",")), values.getProperty("later", ""));
        }
        assertEquals(List.of(), bad);
    }

    private static void checkMixins(List<String> bad, String version, List<String> layers, String later) throws IOException {
        Set<String> built = new TreeSet<>(mixins(Path.of("src/main")));
        Path list = Path.of("src/main/resources/enderframelib.mixins.json");
        for (String layer : layers) {
            Path at = MC.resolve(layer.trim());
            built.addAll(mixins(at));
            if (Files.isRegularFile(at.resolve("resources/enderframelib.mixins.json"))) list = at.resolve("resources/enderframelib.mixins.json");
        }
        for (String left : later.split(",")) if (left.contains("/mixin/")) built.remove(left.substring(left.lastIndexOf('/') + 1).replace(".java", ""));
        JsonObject config = JsonParser.parseString(Files.readString(list)).getAsJsonObject();
        Set<String> listed = new TreeSet<>();
        for (String side : List.of("mixins", "client")) config.getAsJsonArray(side).forEach(name -> listed.add(name.getAsString()));
        if (!built.equals(listed)) bad.add(version + ": 組む Mixin " + built + "、" + list + " の一覧 " + listed);
    }

    private static List<String> mixins(Path root) throws IOException {
        Path at = root.resolve("java/com/nishiyu/enderframelib/mixin");
        if (!Files.isDirectory(at)) return List.of();
        try (Stream<Path> files = Files.list(at)) {
            return files.map(f -> f.getFileName().toString().replace(".java", "")).filter(name -> !name.equals("package-info")).toList();
        }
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

    /** 26 は、アイテムの枠のある画面だけ、ほかの MOD が画面の上に描く段を画面自身に知らせさせる。実機では ContainerCheck と JeiCheck が見る。 */
    @Test
    @DisplayName("26 のアイテムの枠のある画面は、中身の後・手のアイテムの前に、ほかの MOD が描く段を知らせる")
    void otherModsDrawOnTheContainerScreen() throws IOException {
        String code = screen("McContainerScreen").replaceAll("\\s+", " ");
        int render = code.indexOf("void render("), contents = code.indexOf("super.extractContents(", render), others = code.indexOf("ScreenLayers.foreground(this, graphics,", render),
                carried = code.indexOf("super.extractCarriedItem(", render);
        assertTrue(render >= 0 && render < contents && contents < others && others < carried, "描く順が違う");
    }

    /** 26 の Minecraft の欄は、作った後に変えられない（既定の 176×166 のまま）。NeoForge は、26.1.2 から名前を替え、26.3 で古い名前を消した。実機では MenuCheck が見る。 */
    @Test
    @DisplayName("26 のアイテムの枠のある画面は、大きさを聞くどの名前にも、ページの大きさを答える")
    void theSizeOfTheScreenIsThatOfThePage() throws IOException {
        String code = screen("McContainerScreen").replaceAll("\\s+", " ");
        for (String name : List.of("getXSize", "getImageWidth")) assertTrue(code.contains("public int " + name + "() { return imageWidth; }"), name);
        for (String name : List.of("getYSize", "getImageHeight")) assertTrue(code.contains("public int " + name + "() { return imageHeight; }"), name);
    }

    /** 1.21.1 の形のメソッドは、ほかの MOD が直に呼ぶこともある。前に来た知らせを覚えて使うと、そのとき落ちる。 */
    @Test
    @DisplayName("26 の画面の 1.21.1 の形のメソッドは、渡された値だけで動く")
    void theOldShapeOfTheInputWorksByItself() throws IOException {
        for (String name : List.of("McScreen", "McContainerScreen")) assertFalse(KEPT_EVENT.matcher(screen(name)).find(), name + " が、前の知らせを覚えている");
    }

    private static String screen(String name) throws IOException {
        return ModRatchetSupport.stripCommentsAndStrings(Files.readString(MC.resolve("26/java/com/nishiyu/enderframelib/mc/client/" + name + ".java")), false);
    }

    /** マウスのボタンの番号は版で違う（左は 26.2 まで 0、26.3 は 1）。実機では AiGameCheck が見る。 */
    @Test
    @DisplayName("DevTools は、マウスのボタンを番号でなく InputConstants の名前で Minecraft へ渡す")
    void mouseButtonsAreNamed() throws IOException {
        List<String> bad = new ArrayList<>();
        int calls = 0;
        for (Path file : ModRatchetSupport.javaFiles(Path.of("src/devtools/java"))) {
            String code = ModRatchetSupport.stripCommentsAndStrings(Files.readString(file), false);
            for (var call = Pattern.compile("\\bOsInput\\.mouse\\(([^,]+),").matcher(code); call.find(); calls++) {
                String button = call.group(1).trim();
                boolean named = button.startsWith("InputConstants.MOUSE_BUTTON_") || button.equals("key.getValue()") // キーの設定が持つ番号
                        || Pattern.compile("\\b" + Pattern.quote(button) + " = [^;]*\\bInputConstants\\.MOUSE_BUTTON_").matcher(code).find();
                if (!named) bad.add(file + ": OsInput.mouse(" + button + ", …)");
            }
        }
        assertTrue(calls > 0);
        assertEquals(List.of(), bad);
    }

    @Test
    @DisplayName("実機のスクリプトはどの版も同じものを流し、版ごとに置くのは compat/mc の部品だけ")
    void theScriptsAreSharedByEveryVersion() throws IOException {
        List<String> bad = new ArrayList<>();
        try (Stream<Path> files = Files.walk(MC)) {
            for (Path file : files.filter(Files::isRegularFile).filter(f -> f.toString().replace('\\', '/').contains("/devTest/")).toList()) {
                String at = file.toString().replace('\\', '/'), own = at.substring(at.indexOf("/devTest/") + 1);
                if (!own.contains("/devtest/compat/mc/")) bad.add(at + ": compat/mc の部品ではない（src/devTest のスクリプトを使う）");
                else if (!Files.isRegularFile(Path.of("src", own))) bad.add(at + ": 1.21.1 の側に、同じ名前の部品が無い");
            }
        }
        assertEquals(List.of(), bad);
    }
}
