package com.nishiyu.enderframelib.devtools.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.ServerLink;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.SourcedText;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.imageio.ImageIO;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** AI の道具の中身（EF13-8）。 */
class AiToolsTest {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final String PAGE = """
            <link rel=stylesheet href=shop.css>
            <p id=gold class=big>Gold {{gold}}</p>
            <input id=name data-model=name><input id=secret type=password data-model=secret>
            <button id=buy onclick="server:buy:sword">Buy</button>
            <div id=gone style="display: none">x</div>
            """, CSS = "body { margin: 0; font: 16px sans-serif } #gold { color: red; margin: 0 }";

    private final Map<String, SourcedText> files = new HashMap<>();
    private final List<String> toServer = new ArrayList<>();
    private AiPlace place = AiPlace.OWN;
    private final AiTools tools = new AiTools(() -> place);

    @BeforeEach
    void start() {
        file("mymod:enderframe_ui/shop.html", PAGE);
        file("mymod:enderframe_ui/shop.css", CSS);
        ServerLink.use(packet -> toServer.add(packet.type().id().getPath()));
        McResourceText.client(files::get);
        ClientTemplateManager.clearCache();
    }

    @AfterEach
    void stop() {
        tools.forget();
        ServerLink.use(null);
        McResourceText.client(null);
        ClientTemplateManager.clearCache();
        assertEquals(List.of(), ClientWebManager.sessions().stream().map(s -> s.sessionId()).filter(id -> id.startsWith("ai/")).toList(), "離れたら、開いた頁は閉じる");
        assertEquals(List.of(), toServer, "サーバーには何も送らない");
    }

    private void file(String name, String text) { files.put(name, SourcedText.own(text, name)); }

    private JsonObject call(String tool, String arguments) { return tools.call(tool, JsonParser.parseString("{" + arguments + "}").getAsJsonObject()); }

    private static String text(JsonObject answer) { return answer.getAsJsonArray("content").get(0).getAsJsonObject().get("text").getAsString(); }

    private String good(String tool, String arguments) {
        JsonObject answer = call(tool, arguments);
        assertFalse(answer.has("isError"), tool + ": " + text(answer));
        return text(answer);
    }

    private String wrong(String tool, String arguments) {
        JsonObject answer = call(tool, arguments);
        assertTrue(answer.has("isError"), tool + ": " + text(answer));
        return text(answer);
    }

    private void open() { assertEquals("Opened ai/mymod:shop, 200 x 150.", good("open", "\"name\": \"mymod:shop\", \"width\": 200, \"height\": 150, \"values\": {\"gold\": 5}")); }

    @Test
    @DisplayName("開いて、撮り、CSS のファイルを直して、撮り直すと、違う所が分かる")
    void editsAndLooksAgain() throws IOException {
        open();
        JsonArray first = call("picture", "\"compare\": true").getAsJsonArray("content");
        assertTrue(first.get(0).getAsJsonObject().get("text").getAsString().endsWith("There is no earlier picture to compare with."));
        JsonObject image = first.get(1).getAsJsonObject();
        assertEquals("image image/png", image.get("type").getAsString() + " " + image.get("mimeType").getAsString());
        assertEquals(200, ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(image.get("data").getAsString()))).getWidth());
        assertTrue(good("picture", "\"compare\": true").endsWith("Nothing changed since the last picture."));

        file("mymod:enderframe_ui/shop.css", CSS + " #gold { background: blue }");
        JsonArray changed = call("picture", "\"compare\": true").getAsJsonArray("content");
        assertTrue(changed.get(0).getAsJsonObject().get("text").getAsString().contains(" pixels differ from the last picture, in 200 x "), changed.get(0).toString());
        assertEquals(3, changed.size(), "絵と、違いの絵");
    }

    @Test
    @DisplayName("直したファイルは、撮らなくても、次の道具と、開き直した頁に出る")
    void everyToolSeesTheEditedFiles() {
        open();
        file("mymod:enderframe_ui/shop.css", CSS + " #gold { background: blue }");
        assertTrue(good("inspect", "\"selector\": \"#gold\"").contains("background"));
        file("mymod:enderframe_ui/shop.html", PAGE + "<p id=new>New</p>");
        assertTrue(good("find", "\"selector\": \"#new\"").contains("p#new \"New\""));
        assertTrue(good("tree", "\"selector\": \"#gold\"").contains("\"Gold 5\""), "値は残る");
        good("close", "");
        file("mymod:enderframe_ui/shop.html", PAGE + "<p id=newer>Newer</p>");
        open();
        assertTrue(good("find", "\"selector\": \"#newer\"").contains("Newer"));
    }

    @Test
    @DisplayName("値を変え、打ち、押せる。頁が送る動作は AI に返り、サーバーには行かない")
    void usesThePage() {
        open();
        assertTrue(good("find", "\"text\": \"gold 5\"").contains("p#gold.big \"Gold 5\"  0,0 200×"));
        good("change", "\"values\": {\"gold\": 7}, \"width\": 300");
        assertTrue(good("tree", "\"selector\": \"#gold\"").startsWith("p#gold.big \"Gold 7\"  0,0 300×"));
        good("type", "\"text\": \"Alex\", \"into\": \"#name\"");
        assertEquals("Clicked #buy.\nThe page sent the action buy with \"sword\".", good("click", "\"selector\": \"#buy\""));
        assertTrue(good("values", "").contains("name = Alex"));
        good("key", "\"key\": \"Tab\"");
        good("hover", "\"selector\": \"#buy\"");
        good("scroll", "\"selector\": \"body\", \"by\": 10");
        good("wait", "\"ms\": 50, \"selector\": \"#buy\"");
        String facts = good("inspect", "\"selector\": \"#gold\"");
        assertTrue(facts.contains("color: red   from #gold") && facts.contains("#gold { "), facts);
        assertTrue(good("pages", "").contains("ai/mymod:shop  300 x 150  opened by you, not shown to the user"));
        assertTrue(good("tree", "\"page\": \"mymod:shop\"").startsWith("html"), "開いたときの名前でも選べる");
        assertEquals("Closed ai/mymod:shop.", good("close", ""));
        assertTrue(wrong("tree", "").startsWith("No page is open."));
    }

    @Test
    @DisplayName("パスワードの欄の値は、どの道具からも返らない")
    void neverReturnsPasswords() {
        open();
        good("type", "\"text\": \"hunter2\", \"into\": \"#secret\"");
        for (String all : List.of(good("values", ""), good("tree", ""), good("inspect", "\"selector\": \"#secret\""), good("find", "\"selector\": \"input\""))) assertFalse(all.contains("hunter2"), all);
        assertTrue(good("values", "").contains("secret = •••••••"));
    }

    @Test
    @DisplayName("間違いは、ファイルと行つきで分かる")
    void listsProblems() {
        open();
        assertEquals("No problems in 1 page.", good("problems", "\"page\": \"ai/mymod:shop\""));
        file("mymod:enderframe_ui/shop.css", "\n#gold { colour: red }");
        String problems = good("problems", "\"page\": \"ai/mymod:shop\"");
        assertTrue(problems.contains("mymod:enderframe_ui/shop.css:2 css") && problems.contains("colour: red"), problems);
    }

    @Test
    @DisplayName("ほかの人のサーバーと、LAN に公開した世界では、見る道具も操作する道具も、全て断る")
    void refusesOnServersOfOthers() throws IOException {
        open();
        for (AiPlace away : List.of(AiPlace.OTHERS, AiPlace.SHARED)) {
            place = away;
            for (JsonElement tool : list()) assertEquals(away.refusal, wrong(tool.getAsJsonObject().get("name").getAsString(), ""));
        }
        place = AiPlace.OWN;
        assertEquals(AiPlace.OWN, AiPlace.of(true, false, false));
        assertEquals(AiPlace.SHARED, AiPlace.of(true, true, true));
        assertEquals(AiPlace.OTHERS, AiPlace.of(false, false, false));
        assertEquals(AiPlace.OWN, AiPlace.of(false, false, true), "開発の起動で、同じ PC のサーバー");
        assertTrue(AiPlace.OWN.refusal == null);
    }

    @Test
    @DisplayName("道具が動いている間にサーバーへ入ったら、答えを渡さない")
    void checksAgainBeforeAnswering() {
        open();
        AiPlace[] now = {AiPlace.OWN, AiPlace.OTHERS};
        int[] asked = {0};
        AiTools moving = new AiTools(() -> now[Math.min(asked[0]++, 1)]);
        JsonObject answer = moving.call("pages", new JsonObject());
        assertEquals(AiPlace.OTHERS.refusal, text(answer));
    }

    @Test
    @DisplayName("間違った頼み方は、直し方の分かる文で断る")
    void saysWhatIsWrong() {
        assertEquals("No page is open. Use \"open\" with the name of a page.", wrong("picture", ""));
        assertTrue(wrong("open", "\"name\": \"mymod:gone\"").startsWith("There is no page mymod:gone."));
        assertEquals("\"name\" is <mod>:<name>, such as mymod:shop", wrong("open", "\"name\": \"../../secret\""));
        open();
        assertEquals("click: \"selector\" is missing", wrong("click", ""));
        assertEquals("click: \"colour\" is not used here", wrong("click", "\"selector\": \"#buy\", \"colour\": 1"));
        assertEquals("no element matches #none", wrong("click", "\"selector\": \"#none\""));
        assertEquals("#gone is not shown", wrong("picture", "\"selector\": \"#gone\""));
        assertEquals("not a selector: ##", wrong("find", "\"selector\": \"##\""));
        assertTrue(wrong("tree", "\"page\": \"ai/other\"").startsWith("No open page has the id ai/other."));
        assertEquals("The game does not have the tool format_disk. It may run another version of DevTools.", wrong("format_disk", ""));
    }

    @Test
    @DisplayName("開いておける頁と、1 回に返す量には、上限がある")
    void hasLimits() {
        for (int i = 0; i < AiPages.MOST; i++) {
            file("mymod:enderframe_ui/p" + i + ".html", "<p>a</p>");
            good("open", "\"name\": \"mymod:p" + i + "\"");
        }
        assertTrue(wrong("open", "\"name\": \"mymod:shop\"").startsWith("You have 8 pages open."));
        good("open", "\"name\": \"mymod:p0\"");
        file("mymod:enderframe_ui/p1.html", "<p>" + "long ".repeat(50) + "</p>".concat("<i>text text text text text text text</i>".repeat(3000)));
        good("open", "\"name\": \"mymod:p1\"");
        String tree = good("tree", "\"page\": \"ai/mymod:p1\"");
        assertTrue(tree.lines().count() <= 202 && tree.contains(" more elements"), "要素の数: " + tree.lines().count());
        assertTrue(good("tree", "\"page\": \"ai/mymod:p1\", \"elements\": 1000").length() <= AiAnswer.MOST_TEXT + 100);
        assertTrue(wrong("tree", "\"page\": \"ai/mymod:p1\", \"elements\": 100000").contains("from 1 to 1000"));
    }

    private static JsonArray list() throws IOException { return JsonParser.parseString(Files.readString(Path.of("src/devtools/resources/assets/enderframelib_devtools/mcp/tools.json"))).getAsJsonObject().getAsJsonArray("tools"); }

    @Test
    @DisplayName("一覧にある道具と引数は、全てゲームの側にある")
    void theListMatchesTheTools() throws IOException {
        String code = Files.readString(Path.of("src/devtools/java/com/nishiyu/enderframelib/devtools/ai/AiTools.java"));
        List<String> names = new ArrayList<>();
        for (JsonElement each : list()) {
            JsonObject tool = each.getAsJsonObject(), schema = tool.getAsJsonObject("inputSchema");
            names.add(tool.get("name").getAsString());
            assertEquals("object false", schema.get("type").getAsString() + " " + schema.get("additionalProperties").getAsString());
            for (String argument : schema.getAsJsonObject("properties").keySet()) assertTrue(code.contains("(\"" + argument + "\"") || argument.equals("page"), names.getLast() + ": " + argument);
        }
        assertEquals(java.util.regex.Pattern.compile("case \"(\\w+)\" ->").matcher(code).results().map(m -> m.group(1)).sorted().toList(), names.stream().sorted().toList());
    }
}
