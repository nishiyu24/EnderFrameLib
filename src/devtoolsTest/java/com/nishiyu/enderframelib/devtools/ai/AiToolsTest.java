package com.nishiyu.enderframelib.devtools.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.PageSize;
import com.nishiyu.enderframelib.client.ServerLink;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.devtools.panel.DevPanel;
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

/** AI のツールの中身（EF13-8）。 */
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
    private boolean playing;
    private final AiTools tools = new AiTools(() -> place, () -> playing);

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
        assertEquals(List.of(), ClientWebManager.sessions().stream().map(s -> s.sessionId()).filter(id -> id.startsWith("ai/")).toList(), "離れたら、開いたページは閉じる");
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

    private void open() { assertTrue(openWith("").startsWith("Opened ai/mymod:shop, 200 x 150.\nFile mymod:enderframe_ui/shop.html\nFile mymod:enderframe_ui/shop.css")); }

    private String openWith(String more) { return good("open", "\"name\": \"mymod:shop\", \"width\": 200, \"height\": 150, \"values\": {\"gold\": 5}" + more); }

    @Test
    @DisplayName("開いて、撮り、CSS のファイルを直して、撮り直すと、違う所が分かる")
    void editsAndLooksAgain() throws IOException {
        open();
        JsonArray first = call("picture", "\"compare\": true").getAsJsonArray("content");
        assertTrue(first.get(0).getAsJsonObject().get("text").getAsString().endsWith("Nothing changed since the last picture."), "開いたときに、もう撮っている");
        JsonObject image = first.get(1).getAsJsonObject();
        assertEquals("image image/png", image.get("type").getAsString() + " " + image.get("mimeType").getAsString());
        assertEquals(200, ImageIO.read(new ByteArrayInputStream(Base64.getDecoder().decode(image.get("data").getAsString()))).getWidth());
        assertTrue(good("picture", "\"compare\": true").endsWith("Nothing changed since the last picture."));

        file("mymod:enderframe_ui/shop.css", CSS + " #gold { background: blue }");
        JsonArray changed = call("picture", "\"compare\": true").getAsJsonArray("content");
        assertTrue(changed.get(0).getAsJsonObject().get("text").getAsString().contains("Changed since its files were edited: 0,0 200×"), changed.get(0).toString());
        assertEquals(3, changed.size(), "絵と、違いの絵");
    }

    @Test
    @DisplayName("直したファイルは、撮らなくても、次のツールと、開き直したページに出る")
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
    @DisplayName("撮っておくのを忘れても、直した所が分かる。続けて直したら、初めの直しからの違い")
    void knowsHowThePageLookedBeforeTheEdit() {
        openWith(", \"picture\": false");
        good("change", "\"values\": {\"gold\": 5000000}");
        file("mymod:enderframe_ui/shop.css", CSS + " #gold { background: blue }");
        good("tree", "");
        file("mymod:enderframe_ui/shop.css", CSS + " #gold { background: blue } #buy { background: green }");
        String all = good("picture", "");
        assertTrue(all.contains("Changed since its files were edited: 0,0 200×"), all);
        String none = good("picture", "\"selector\": \"#gold\"");
        assertTrue(none.endsWith("Nothing changed since the last picture."), none);
        file("mymod:enderframe_ui/shop.css", CSS + " #gold { background: blue }");
        String elsewhere = good("picture", "\"selector\": \"#gold\", \"scale\": 2");
        assertTrue(elsewhere.contains(" pixels, 2 per CSS pixel.") && elsewhere.endsWith("Nothing changed here, but something outside did, since its files were edited."), elsewhere);
    }

    @Test
    @DisplayName("CSS を書き間違えたことは、聞かなくても、次に撮ったときに分かる。同じエラーは並べ直さず、直せば無くなったと言う")
    void tellsMistakesWithoutBeingAsked() {
        openWith("");
        file("mymod:enderframe_ui/shop.css", CSS + "\n#gold { colour: red }");
        String first = good("picture", "");
        assertTrue(first.contains("1 problem in ai/mymod:shop:\n  mymod:enderframe_ui/shop.css:2 css colour: red"), first);
        String again = good("click", "\"selector\": \"#buy\"");
        assertTrue(again.endsWith("1 problem in ai/mymod:shop, the same as before."), again);
        file("mymod:enderframe_ui/shop.css", CSS);
        assertTrue(good("tree", "").endsWith("No problems are left in ai/mymod:shop."));
        assertFalse(good("tree", "").contains("problem"));
    }

    @Test
    @DisplayName("開くと、渡していない値・中身のはみ出し・描けない物が分かる")
    void tellsWhatThePageLacks() {
        file("mymod:enderframe_ui/shop.html", PAGE + "<div data-for='u in upgrades'>{{u.name}}</div><b>{{title}}</b><mc-entity id=cow entity='minecraft:cow' style='display:block;width:20px;height:20px'></mc-entity>"
                + "<img src='item:{{icon}}'><div style='height:400px'></div>");
        String opened = openWith("");
        assertTrue(opened.contains("Values that the page reads and nobody has set: upgrades (a list of objects with name), title, icon."), opened);
        assertTrue(opened.contains("The content is larger than the page: it needs 200 x "), opened);
        assertTrue(opened.contains("Not drawn, only an empty box: mc-entity#cow (entities are drawn only in a world)."), opened);
        assertFalse(good("tree", "").contains("Not drawn"), "1 度だけ");
        String resized = good("change", "\"height\": 900, \"values\": {\"title\": \"x\"}");
        assertTrue(resized.startsWith("Changed ai/mymod:shop, now 200 x 900.") && !resized.contains("title") && !resized.contains("larger"), resized);
    }

    @Test
    @DisplayName("調べると、今の姿と、規則の書いてある行、受け継いだ色の元が分かる。点でも選べる")
    void explainsAnElement() {
        file("mymod:enderframe_ui/shop.html", "<link rel=stylesheet href=shop.css><style>\n.card { color: #ff0000; font: 20px sans-serif }\n</style><div class=card><p id=gold class=big style='opacity: 0.5'>Gold</p></div>");
        file("mymod:enderframe_ui/shop.css", "body { margin: 0 }\n#gold { margin: 0; background-color: blue }\n\n.big, .huge { background-color: green;\n  padding: 3px }");
        openWith("");
        String facts = good("inspect", "\"selector\": \"#gold\"");
        for (String line : List.of("color: rgb(255, 0, 0)", "font-size: 20px", "opacity: 0.5", "  #gold  mymod:enderframe_ui/shop.css:2 { background-color: blue; margin: 0", "mymod:enderframe_ui/shop.css:4 { background-color: green (overridden); padding: 3px",
                "  style attribute { opacity: 0.5 }", "Inherited color: #ff0000 from div.card, .card  mymod:enderframe_ui/shop.html:2")) assertTrue(facts.contains(line), line + "\n" + facts);
        assertTrue(facts.indexOf("style attribute") < facts.indexOf("#gold  mymod") && facts.indexOf("#gold  mymod") < facts.indexOf("shop.css:4"), "強い順");
        assertEquals(facts, good("inspect", "\"x\": 5, \"y\": 5"));
        assertTrue(wrong("inspect", "\"x\": 5").contains("\"selector\""));
    }

    @Test
    @DisplayName("使うツールは、頼めば、使った後の絵も返す")
    void usingCanReturnAPicture() {
        openWith("");
        JsonArray typed = call("type", "\"text\": \"Alex\", \"into\": \"#name\", \"picture\": true").getAsJsonArray("content");
        assertEquals(2, typed.size());
        assertTrue(typed.get(0).getAsJsonObject().get("text").getAsString().contains("Changed since the last picture: "), typed.get(0).toString());
        assertEquals(1, call("type", "\"text\": \"Alex\"").getAsJsonArray("content").size());
    }

    @Test
    @DisplayName("値を変え、打ち、押せる。ページが送る動作は AI に返り、サーバーには行かない")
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
        assertTrue(facts.contains("#gold  mymod:enderframe_ui/shop.css:1 { color: red;"), facts);
        assertTrue(good("pages", "").contains("ai/mymod:shop  300 x 150  opened by you, not shown to the user"));
        assertTrue(good("tree", "\"page\": \"mymod:shop\"").startsWith("html"), "開いたときの名前でも選べる");
        assertEquals("Closed ai/mymod:shop.", good("close", ""));
        assertTrue(wrong("tree", "").startsWith("No page is open."));
    }

    @Test
    @DisplayName("一覧のボックスの中で、見えない所へ送られている要素も、送って見せてから押せる。隠れた要素・無い要素・覆われた要素は、理由を答える（EF13-15）")
    void bringsTheElementIntoView() {
        file("mymod:enderframe_ui/shop.html", """
                <div style="height: 40px; overflow: auto"><div style="height: 200px"></div><button id=last onclick="server:last">Last</button></div>
                <div style="position: relative; height: 40px"><button id=under>Under</button><div id=cover style="position: absolute; inset: 0"></div></div>
                <p id=hidden style="display: none">x</p>""");
        openWith("");
        assertTrue(good("click", "\"selector\": \"#last\"").startsWith("Clicked #last.\nThe page sent the action last"));
        assertEquals("#under cannot be reached: div#cover is in front of it", wrong("click", "\"selector\": \"#under\""));
        assertEquals("#hidden is not shown", wrong("click", "\"selector\": \"#hidden\""));
        assertEquals("no element matches #none", wrong("click", "\"selector\": \"#none\""));
    }

    @Test
    @DisplayName("パスワードの欄の値は、どのツールからも返らない")
    void neverReturnsPasswords() {
        open();
        good("type", "\"text\": \"hunter2\", \"into\": \"#secret\"");
        for (String all : List.of(good("values", ""), good("tree", ""), good("inspect", "\"selector\": \"#secret\""), good("find", "\"selector\": \"input\""))) assertFalse(all.contains("hunter2"), all);
        assertTrue(good("values", "").contains("secret = •••••••"));
    }

    @Test
    @DisplayName("エラーは、ファイルと行つきで分かる")
    void listsProblems() {
        open();
        assertEquals("No problems in 1 page.", good("problems", "\"page\": \"ai/mymod:shop\""));
        file("mymod:enderframe_ui/shop.css", "\n#gold { colour: red }");
        String problems = good("problems", "\"page\": \"ai/mymod:shop\"");
        assertTrue(problems.contains("mymod:enderframe_ui/shop.css:2 css") && problems.contains("colour: red"), problems);
    }

    @Test
    @DisplayName("ほかの人のサーバーと、LAN に公開したワールドでは、見るツールも操作するツールも、全て断る")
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
    @DisplayName("ツールが動いている間にサーバーへ入ったら、答えを渡さない")
    void checksAgainBeforeAnswering() {
        open();
        AiPlace[] now = {AiPlace.OWN, AiPlace.OTHERS};
        int[] asked = {0};
        AiTools moving = new AiTools(() -> now[Math.min(asked[0]++, 1)], () -> true);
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
    @DisplayName("ゲームそのもののツールは、プレイヤーが別に許したときだけ動く")
    void theGameNeedsItsOwnConsent() {
        String why = "The user has allowed only the tools for pages. To let you use the game itself, they type /ef dev ai on game in the chat.";
        assertEquals(why, wrong("game", ""));
        assertEquals(why, wrong("play", "\"steps\": [{\"wait\": 1}]"));
        playing = true;
        assertFalse(good("game", "").contains(why));
    }

    @Test
    @DisplayName("DevTools のパネルは、一覧に出ず、ID を書いても触れない（パネルの「ゲームも」を押して、許しを広げられない）")
    void thePanelIsOutOfReach() {
        OwnPage panel = new OwnPage(DevPanel.ID);
        panel.show(null, "<button id=more onclick='tool:ai.game'>more</button>", 100, 100);
        List<String> pressed = new ArrayList<>();
        panel.listener(new OwnPage.Listener() {
            @Override public void action(OwnPage.Action action) { pressed.add(action.name()); }

            @Override public void gone() {}
        });
        SessionTesting.step(panel.openForTool(new PageSize(100, 100, 1)));
        try {
            assertEquals("No page is open. Use \"open\" with the name of a page.", wrong("picture", ""));
            for (String tool : List.of("click", "find", "inspect")) {
                assertTrue(wrong(tool, "\"page\": \"" + DevPanel.ID + "\", \"selector\": \"#more\"").startsWith("No open page has the id " + DevPanel.ID), tool);
            }
            assertEquals(List.of(), pressed);
        } finally {
            panel.close();
        }
    }

    private String wrongStep(String steps) { return wrong("play", "\"steps\": [" + steps + "]"); }

    @Test
    @DisplayName("手順は、動かす前に全て読み、書き間違いを、何番目かと合わせて知らせる")
    void readsAllStepsFirst() {
        playing = true;
        assertEquals("\"steps\" is a list of 1 to 50 steps", wrongStep(""));
        assertEquals("\"steps\" is a list of 1 to 50 steps", wrongStep("{\"wait\": 1}, ".repeat(50) + "{\"wait\": 1}"));
        assertTrue(wrongStep("{\"wait\": 1}, {}").startsWith("step 2 needs exactly one of: press, at, "));
        assertTrue(wrongStep("{\"wait\": 1, \"key\": \"E\"}").startsWith("step 1 needs exactly one of: "));
        assertEquals("step 1: \"colour\" is not used here", wrongStep("{\"wait\": 1, \"colour\": 1}"));
        assertEquals("step 1: \"at\" is a list of 2 numbers", wrongStep("{\"at\": [1, 2, 3]}"));
        assertEquals("step 1: \"drag\" and \"times\" do not go together", wrongStep("{\"at\": \"#a\", \"drag\": \"#b\", \"times\": 2}"));
        assertEquals("\"times\" is a whole number from 1 to 100", wrongStep("{\"at\": \"#a\", \"times\": 101}"));
        assertEquals("step 1: \"page\" is not used here", wrongStep("{\"at\": [1, 2], \"page\": \"mymod:shop\"}"));
        assertEquals("There is no game", wrongStep("{\"at\": \"#a\", \"page\": \"mymod:shop\", \"times\": 10, \"button\": \"right\"}, {\"at\": [1, 2], \"drag\": \"#b\"}, {\"press\": \"+\", \"times\": 3}"));
        assertEquals("step 1: \"look\" is a list of 2 or 3 numbers", wrongStep("{\"look\": [1]}"));
        assertEquals("step 1: \"page\" is missing", wrongStep("{\"look\": \"#buy\"}"));
        assertEquals("step 1: \"button\" is \"left\" or \"right\"", wrongStep("{\"press\": \"Done\", \"button\": \"middle\"}"));
        assertEquals("step 1: \"control\" is a name, or a list of 1 to 8 names", wrongStep("{\"control\": [{}]}"));
        assertEquals("step 1: \"world\" is \"new\" or \"leave\"", wrongStep("{\"world\": \"My world\"}"));
        assertEquals("step 1, set: \"window\" is from [320, 240] to [4096, 4096]", wrongStep("{\"set\": {\"window\": [10, 10]}}"));
        assertEquals("There is no game", wrongStep("{\"wait\": 1}"), "ここまで書けていれば、動かす所へ進む");
    }

    @Test
    @DisplayName("一覧にある手順の名前は、全てゲームの側にある")
    void theStepsMatchTheList() throws IOException {
        String code = Files.readString(Path.of("src/devtools/java/com/nishiyu/enderframelib/devtools/ai/AiGame.java"));
        JsonObject play = list().asList().stream().map(JsonElement::getAsJsonObject).filter(t -> t.get("name").getAsString().equals("play")).findFirst().orElseThrow();
        JsonObject step = play.getAsJsonObject("inputSchema").getAsJsonObject("properties").getAsJsonObject("steps").getAsJsonObject("items");
        List<String> names = List.copyOf(step.getAsJsonObject("properties").keySet());
        assertTrue(names.containsAll(AiGame.ACTIONS));
        for (String name : names) assertTrue(code.contains("(\"" + name + "\"") || code.contains("f, \"" + name + "\""), name);
        assertTrue(play.get("description").getAsString().contains("exactly one of: " + String.join(", ", AiGame.ACTIONS) + "."), "説明の並び");
    }

    @Test
    @DisplayName("遅いページの、遅い段を、ファイルの名前つきで言う。読み直さずに測ることもできる。測り終えると、何も残さない")
    void tellsWhereTheTimeGoes() {
        open();
        McResourceText.client(name -> {
            if (name.endsWith("shop.css")) pause(60);
            return files.get(name);
        });
        String times = good("times", "\"ms\": 100");
        assertTrue(times.startsWith("Opening: "), times);
        assertTrue(times.lines().anyMatch(line -> line.startsWith("  reading files: ") && line.contains("<- longest") && line.contains("(shop.css ")), times);
        assertTrue(times.contains("\nLogic frames: ") && times.contains("The page is not on the screen"), times);
        String running = good("times", "\"ms\": 0, \"reload\": false");
        assertFalse(running.contains("Opening: "), running);
        assertFalse(ClientWebManager.getSession("ai/mymod:shop").work().on());
        assertTrue(good("find", "\"text\": \"Gold 5\"").contains("p#gold"), "読み直しても、値は残る");
        assertTrue(wrong("times", "\"ms\": 60000").contains("from 0 to 10000"));
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("開いておけるページと、1 回に返す量には、上限がある")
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
    @DisplayName("一覧にあるツールと引数は、全てゲームの側にある")
    void theListMatchesTheTools() throws IOException {
        String code = Files.readString(Path.of("src/devtools/java/com/nishiyu/enderframelib/devtools/ai/AiTools.java"));
        List<String> names = new ArrayList<>();
        for (JsonElement each : list()) {
            JsonObject tool = each.getAsJsonObject(), schema = tool.getAsJsonObject("inputSchema");
            names.add(tool.get("name").getAsString());
            assertEquals("object false", schema.get("type").getAsString() + " " + schema.get("additionalProperties").getAsString());
            for (String argument : schema.getAsJsonObject("properties").keySet()) assertTrue(code.contains("(\"" + argument + "\"") || argument.equals("page") || names.getLast().equals("guide"), names.getLast() + ": " + argument);
        }
        assertTrue(names.remove("guide"), "ゲームの外で答える（GuideTool）");
        assertEquals(java.util.regex.Pattern.compile("case \"(\\w+)\" ->").matcher(code).results().map(m -> m.group(1)).sorted().toList(), names.stream().sorted().toList());
    }
}
