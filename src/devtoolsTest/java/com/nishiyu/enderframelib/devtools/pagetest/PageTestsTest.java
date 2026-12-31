package com.nishiyu.enderframelib.devtools.pagetest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.ServerLink;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.resource.SourcedText;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** ページを操作し、撮った絵を前と比べる試験（EF13-4）。 */
class PageTestsTest {
    private static final String PAGE = """
            <style>
            body { margin: 0; background: #203040; color: white; font: 16px sans-serif }
            button { position: absolute; left: 10px; top: 40px; width: 80px; height: 30px; background: #408040 }
            button:hover { background: #60c060 }
            #list { position: absolute; left: 10px; top: 80px; width: 100px; height: 40px; overflow: auto }
            #list div { height: 100px; background: linear-gradient(red, blue) }
            #far { margin-top: 400px }
            .cover { position: absolute; left: 150px; top: 0; width: 50px; height: 200px; background: black }
            .under { position: absolute; left: 155px; top: 10px; width: 20px; height: 20px }
            .late { position: absolute; left: 10px; top: 150px; margin: 0; animation: go .3s linear forwards }
            @keyframes go { from { opacity: 0 } to { opacity: 1 } }
            </style>
            <p id=gold>{{gold}}</p>
            <input id=name data-model="name" style="position: absolute; left: 100px; top: 40px; width: 40px">
            <button id=buy onclick="buy:3">Buy</button>
            <div id=list><div id=inside></div></div>
            <div class=under id=under></div><div class=cover></div>
            <p id=late class=late>late</p>
            <button id=far style="top: 700px" onclick="far">Far</button>
            <p id=hidden style="display: none">x</p>
            """;

    @TempDir Path folder;
    private final Map<String, String> pages = new HashMap<>(Map.of("mymod:shop", PAGE));
    /** サーバーへ送られたもの。 */
    private final List<String> toServer = new ArrayList<>();
    private PageTests tests;

    @BeforeEach
    void start() throws IOException {
        ServerLink.use(packet -> toServer.add(packet.type().id().getPath()));
        ClientTemplateManager.clearCache();
        ClientTemplateManager.addSource(name -> pages.containsKey(name) ? SourcedText.own(pages.get(name), name) : null);
        tests = new PageTests(folder.resolve("tests"), folder.resolve("results"));
        Files.createDirectories(tests.tests());
    }

    @AfterEach
    void stop() {
        ServerLink.use(null);
        ClientTemplateManager.clearSources();
        ClientTemplateManager.clearCache();
        assertEquals(List.of(), ClientWebManager.sessions().stream().map(s -> s.sessionId()).filter(id -> id.contains("test/")).toList(), "試験のページは、残さない");
    }

    private PageTests.Result run(String steps) throws IOException {
        Files.writeString(tests.tests().resolve("shop.json"), "{\"page\": \"mymod:shop\", \"size\": [200, 150], \"values\": {\"gold\": 120}, \"steps\": [" + steps + "]}");
        return tests.run("shop");
    }

    @Test
    @DisplayName("認めた絵と同じなら合格し、ページの見た目が変わると、違う所を言って落ちる")
    void failsWhenThePictureChanges() throws IOException {
        assertEquals(List.of("start: no accepted picture yet"), run("{\"shot\": \"start\"}").wrong());
        assertEquals(1, tests.accept(List.of("shop")));
        assertTrue(run("{\"shot\": \"start\"}").good(), "何度撮っても同じ絵");
        assertEquals(0, tests.accept(List.of("shop")), "同じ絵は、書き直さない");

        pages.put("mymod:shop", PAGE.replace("#408040", "#804040"));
        ClientTemplateManager.clearCache();
        String wrong = run("{\"shot\": \"start\"}").wrong().getFirst();
        assertTrue(wrong.matches("start: \\d+ pixels differ, in 80 x 30 at \\(10, 40\\)"), wrong);
        assertTrue(Files.isRegularFile(tests.results().resolve("shop/start.diff.png")));

        assertEquals(1, tests.accept(List.of("shop")));
        assertTrue(run("{\"shot\": \"start\"}").good());
        assertFalse(Files.exists(tests.results().resolve("shop/start.diff.png")), "前の違いの絵は残さない");
        assertFalse(Files.exists(tests.tests().resolve("shop/start.diff.png")));
    }

    @Test
    @DisplayName("押す・打つ・キー・値・送った動作・文字を確かめられる")
    void drivesThePage() throws IOException {
        assertEquals(List.of(), run("""
                {"expect": "#gold", "text": "120"}, {"set": {"gold": 90}}, {"expect": "#gold", "text": "90"},
                {"click": "#buy"}, {"sent": "buy", "value": "3"},
                {"type": "Alex", "into": "#name"}, {"key": "Backspace"}, {"key": "Shift+x"},
                {"wait": "#name"}, {"wait": 100},
                {"scroll": "#list", "by": 30}, {"wheel": "#list", "by": 1}, {"hover": "#buy"},
                {"click": "#far"}, {"sent": "far"}
                """).wrong());
    }

    @Test
    @DisplayName("動くページも、動きが止まってから撮る")
    void waitsForAnimations() throws IOException {
        run("{\"shot\": \"a\"}, {\"wait\": 2000}, {\"shot\": \"b\"}");
        Path shots = tests.results().resolve("shop");
        assertEquals(com.nishiyu.enderframelib.devtools.page.Picture.read(shots.resolve("a.png")), com.nishiyu.enderframelib.devtools.page.Picture.read(shots.resolve("b.png")));
    }

    /** 手順と、出るはずの文。 */
    private static final String WRONG = """
            {"click": "#none"}, {"shot": "a"}              | step 1: no element matches #none
            {"click": "#hidden"}, {"shot": "a"}            | step 1: #hidden is not shown
            {"click": "#under"}, {"shot": "a"}             | step 1: #under cannot be reached: div.cover is in front of it
            {"expect": "#gold", "text": "1"}               | step 1: #gold says "120", not "1"
            {"click": "#buy"}, {"sent": "sell"}            | step 2: the page did not send sell; it sent [buy:3]
            {"wait": "#none"}, {"shot": "a"}               | step 1: no element matched #none for 10 seconds
            {"clik": "#buy"}, {"shot": "a"}                | step 1: no such step: [clik]
            {"click": "#buy", "text": "x"}, {"shot": "a"}  | step 1: "text" is not used here
            {"shot": "a"}, {"shot": "a"}                   | step 2: there is already a shot named a
            {"shot": "../a"}                               | step 1: a shot's name is made of a-z, 0-9, '_', '-' and '.': ../a
            {"key": "Entr"}, {"shot": "a"}                 | step 1: no such key: Entr
            {"click": "#buy"}                              | the test checks nothing: add a "shot", an "expect" or a "sent" step
            """;

    @Test
    @DisplayName("できなかった手順と書き間違いは、何番目の何が悪いかを言う")
    void saysWhatWentWrong() throws IOException {
        for (String line : WRONG.lines().toList()) {
            String[] parts = line.split("\\s*\\|\\s*", 2);
            assertEquals(List.of(parts[1]), run(parts[0]).wrong(), parts[0]);
        }
    }

    @Test
    @DisplayName("ページが無い・ページのファイルが無いときも落ちる")
    void failsForPageProblems() throws IOException {
        pages.put("mymod:shop", "<link rel=stylesheet href=gone.css><p>a</p>");
        String wrong = run("{\"expect\": \"p\", \"text\": \"a\"}").wrong().getFirst();
        assertEquals("the page has problems: mymod:shop:1 file gone.css", wrong);
        pages.clear();
        ClientTemplateManager.clearCache();
        assertEquals(List.of("no such page: mymod:shop"), run("{\"shot\": \"a\"}").wrong());
    }

    @Test
    @DisplayName("サーバーへ送ると書いた動作も、試験が受ける。サーバーには、購読も含めて何も届かない")
    void sendsNothingToTheServer() throws IOException {
        pages.put("mymod:shop", "<button id=a onclick=\"server:dig\">a</button><button id=b onclick=\"server:buy:miner\">b</button><p data-channel=\"mymod:gold\" data-bind=\"x\">1</p>");
        assertEquals(List.of(), run("{\"click\": \"#a\"}, {\"sent\": \"dig\"}, {\"click\": \"#b\"}, {\"sent\": \"buy\", \"value\": \"miner\"}").wrong());
        assertEquals(List.of(), toServer);
    }

    @Test
    @DisplayName("試験の中のコピーと貼り付けは、試験の中だけ")
    void keepsItsOwnClipboard() throws IOException {
        pages.put("mymod:shop", "<input id=a data-model=a><input id=b data-model=b><p id=said>{{b}}</p>");
        assertEquals(List.of(), run("{\"type\": \"Alex\", \"into\": \"#a\"}, {\"key\": \"Ctrl+A\"}, {\"key\": \"Ctrl+C\"}, {\"click\": \"#b\"}, {\"key\": \"Ctrl+V\"}, {\"expect\": \"#said\", \"text\": \"Alex\"}").wrong());
    }

    @Test
    @DisplayName("試験は名前の順に並び、使えない名前は数えない")
    void listsTests() throws IOException {
        for (String name : List.of("b.json", "a.json", "Bad Name.json", "a.png")) Files.writeString(tests.tests().resolve(name), "{}");
        assertEquals(List.of("a", "b"), tests.names());
        assertEquals(List.of(), new PageTests(folder.resolve("none"), folder).names());
    }
}
