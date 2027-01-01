package com.nishiyu.enderframelib.devtools.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.nishiyu.enderframelib.client.ServerLink;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.guide.Guides;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.SourcedText;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 手引きの HTML の例を、AI のツールで開いて確かめる（EF13-6）。絵は {@code build/guide/} に置く。 */
class GuidePagesTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** ページになる例の 1 行目。 */
    private static final Pattern NAMED = Pattern.compile("<!-- (?:assets|data)/mymod/enderframe_ui/(\\w+)\\.html -->");
    /** 例のページに渡す値。 */
    private static final Map<String, String> VALUES = Map.ofEntries(
            Map.entry("shop", "\"money\": 12, \"offers\": [{\"id\": \"bread\", \"icon\": \"minecraft:bread*4\", \"name\": \"item.minecraft.bread\", \"price\": 1}, {\"id\": \"sword\", \"icon\": \"minecraft:iron_sword\", \"name\": \"item.minecraft.iron_sword\", \"price\": 5}]"),
            Map.entry("crusher", "\"progress\": 40"),
            Map.entry("money", "\"money\": 12"),
            Map.entry("board", "\"votes\": 3"),
            Map.entry("warp", "\"name\": \"\", \"color\": \"red\", \"shared\": false, \"error\": \"\""),
            Map.entry("notes", "\"notes\": [{\"row\": \"0\", \"text\": \"Buy coal\"}, {\"row\": \"1\", \"text\": \"Feed the cow\"}]"),
            Map.entry("bar", "\"health\": 20, \"width\": \"20%\""),
            Map.entry("lang", "\"money\": 12"),
            Map.entry("recipe", "\"width\": 3, \"station\": \"minecraft:furnace\", \"seconds\": 10, \"result\": \"minecraft:torch*4\", \"grid\": [{\"item\": \"minecraft:coal|minecraft:charcoal\"}, {\"item\": \"\"}, {\"item\": \"\"}, {\"item\": \"minecraft:stick\"}" + ", {\"item\": \"\"}".repeat(5) + "]"));

    /** 例の Java が決めている大きさ（無ければ 400 x 300）。 */
    private static final Map<String, String> SIZES = Map.of("shop", "320, 200", "crusher", "176, 136", "warp", "300, 200", "notes", "320, 240", "money", "1280, 720", "board", "192, 128", "recipe", "240, 140");

    private final AiTools tools = new AiTools(() -> AiPlace.OWN, () -> false);
    private final Map<String, String> pages = new TreeMap<>();

    @BeforeEach
    void start() throws IOException {
        for (String guide : List.of("recipes.html", "ai-guide.md")) {
            for (Guides.Example example : Guides.examples(guide)) {
                Matcher name = NAMED.matcher(example.text());
                if (!name.lookingAt()) continue;
                String before = pages.put(name.group(1), example.text());
                assertTrue(before == null || before.equals(example.text()), name.group(1) + " が 2 つあり、中身が違う");
            }
        }
        ServerLink.use(packet -> { throw new AssertionError("サーバーへ送った: " + packet); });
        McResourceText.client(name -> {
            Matcher page = Pattern.compile("mymod:enderframe_ui/(\\w+)\\.html").matcher(name), theme = Pattern.compile("enderframelib:(\\w+\\.css)").matcher(name);
            if (page.matches() && pages.containsKey(page.group(1))) return SourcedText.own(pages.get(page.group(1)), name);
            return theme.matches() ? SourcedText.own(read(Path.of("src/main/resources/assets/enderframelib/css/theme", theme.group(1))), name) : null;
        });
        ClientTemplateManager.clearCache();
    }

    @AfterEach
    void stop() {
        tools.forget();
        ServerLink.use(null);
        McResourceText.client(null);
        ClientTemplateManager.clearCache();
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private String say(String tool, String arguments) throws IOException {
        JsonObject answer = tools.call(tool, JsonParser.parseString("{" + arguments + "}").getAsJsonObject());
        String text = "";
        for (JsonElement part : answer.getAsJsonArray("content")) {
            JsonObject each = part.getAsJsonObject();
            if (each.has("text")) text += each.get("text").getAsString();
            else Files.write(Files.createDirectories(Path.of("build/guide")).resolve(arguments.replaceAll(".*?\"mymod:(\\w+)\".*", "$1") + ".png"), Base64.getDecoder().decode(each.get("data").getAsString()));
        }
        assertFalse(answer.has("isError"), tool + " " + arguments + ": " + text);
        return text;
    }

    private String open(String page) throws IOException {
        String[] size = SIZES.getOrDefault(page, "400, 300").split(", ");
        return say("open", "\"name\": \"mymod:" + page + "\", \"width\": " + size[0] + ", \"height\": " + size[1] + ", \"values\": {" + VALUES.getOrDefault(page, "") + "}");
    }

    private void close(String page) throws IOException { say("close", "\"page\": \"mymod:" + page + "\""); }

    @Test
    @DisplayName("ページの例は、エラーが無く、読む値は全て説明にある物")
    void everyPageOpensWithoutMistakes() throws IOException {
        assertTrue(pages.size() >= 10, "例が少なすぎる: " + pages.keySet());
        for (String page : pages.keySet()) {
            String answer = open(page);
            System.out.println("== " + page + "\n" + answer);
            assertEquals("No problems in 1 page.", say("problems", "\"page\": \"mymod:" + page + "\""), page);
            assertFalse(answer.contains("nobody has set"), page + ": " + answer);
            assertFalse(answer.contains("larger than the page"), page + ": " + answer);
            close(page);
        }
    }

    @Test
    @DisplayName("ページの例のボタン・欄・タブ・確認は、書いてあるとおりに動く")
    void thePagesDoWhatTheGuideSays() throws IOException {
        open("shop");
        assertTrue(say("click", "\"selector\": \".offer:last-child button, [data-for] > :last-child button\"").contains("sent the action buy with \"sword\""));
        assertTrue(say("find", "\"text\": \"12 emeralds\"").contains("You have 12 emeralds."));
        close("shop");
        open("warp");
        say("type", "\"text\": \"home\", \"into\": \"#name\"");
        String left = say("click", "\"selector\": \"[type=checkbox]\"");
        assertTrue(left.contains("sent the action name with \"home\"") && left.contains("sent the action shared with \"true\""), "欄を離れると、値が届く: " + left);
        String kept = say("values", ""); assertTrue(kept.contains("shared = true"), kept);
        assertTrue(say("click", "\"selector\": \".mc-btn\"").contains("sent the action save"));
        close("warp");
        open("recipe");
        assertTrue(say("click", "\"selector\": \".cell\"").contains("sent the action show with \"minecraft:coal|minecraft:charcoal\""), "候補のある材料も、そのまま届く");
        close("recipe");
        open("tabs");
        String hidden = say("inspect", "\"selector\": \"#stats\"");
        assertTrue(hidden.contains("no box"), hidden);
        say("click", "\"selector\": \"label[for=tab-stats]\"");
        assertFalse(say("inspect", "\"selector\": \"#stats\"").contains("no box"), "2 つ目を押すと出る");
        close("tabs");
        open("confirm");
        assertFalse(say("click", "\"selector\": \"button\"").contains("sent the action"), "初めのボタンは、聞くだけ");
        assertTrue(say("click", "\"selector\": \"#yes\"").contains("sent the action sell_all"));
        close("confirm");
        open("notes");
        assertTrue(say("click", "\"selector\": \".list > :last-child button\"").contains("remove"));
    }
}
