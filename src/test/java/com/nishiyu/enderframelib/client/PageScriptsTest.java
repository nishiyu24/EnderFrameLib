package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.network.PageContent;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageOrigin;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Window;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** ページのどの {@code <script>} を、どの名前と行で動かすか（EF12-3）。どの入口のページで動くかは {@link PageOriginTest}、書けることは {@code RhinoPagesTest}。 */
class PageScriptsTest {
    private static final String ID = "page_scripts", FILE = "mymod:ui/shop.html";

    private final Map<String, SourcedText> files = new HashMap<>();
    /** 動いたもの（{@code 名前:行 本文}）。 */
    private final List<String> ran = new ArrayList<>();
    private final List<PageScriptHost> hosts = new ArrayList<>();
    private Consumer<Window> onRun = window -> { };
    private PageStorage storage;

    @BeforeEach
    void start(@TempDir Path folder) {
        storage = new PageStorage(folder);
        PageScripting.use(new PageScripting((window, host) -> {
            hosts.add(host);
            return new PageScriptRealm() {
                @Override
                public void run(String code, String file, int line) {
                    ran.add(file + ":" + line + " " + code.strip());
                    onRun.accept(window);
                }

                @Override
                public void type(String code, Element chosen) {
                    ran.add("typed " + code);
                    host.log(ConsoleLevel.ANSWER, "answer", chosen == null ? List.of() : List.of(chosen), "", 0);
                }
            };
        }, storage));
        McResourceText.client(files::get);
    }

    @AfterEach
    void stop() {
        ClientWebManager.clearSession(ID);
        ClientWebManager.clearSession(ID + "2");
        McResourceText.client(null);
        PageScripting.use(null);
    }

    private void file(String name, String text) { files.put(name, SourcedText.own(text, name)); }

    private SessionContext open(String html) {
        file(FILE, html);
        ClientWebManager.initOrBindSession(ID, null, ResourceLocation.parse(FILE), 200, 100, true);
        SessionContext session = ClientWebManager.getSession(ID);
        SessionTesting.step(session);
        return session;
    }

    @Test
    @DisplayName("名前と行: ページの中のものはページの行、src のものは、ページから見たファイルの名前")
    void namesAndLines() {
        file("mymod:ui/a.js", "file()");
        file("mymod:lib/b.js", "lib()");
        open("<p>one()</p>\r\n<script>one()</script>\r\n\r\n<script src='a.js' defer></script><SCRIPT>\r\ntwo()\r\n</SCRIPT>\r\n<script>one()</script><script src='/lib/b.js'></script><script type='text/template'>no()</script>");
        assertEquals(List.of("mymod:ui/shop.html:2 one()", "mymod:ui/shop.html:4 two()", "mymod:ui/shop.html:7 one()", "mymod:lib/b.js:1 lib()", "mymod:ui/a.js:1 file()"), ran);
        assertEquals(1, hosts.size(), "文書に 1 つの場");
    }

    @Test
    @DisplayName("後から入れた <script> と、値から出来た <script> は動かない")
    void onlyWhatTheFileSays() {
        SessionContext session = open("<div id=d>{{html}}</div><script id=s>value('{{name}}')</script>");
        CompoundTag values = new CompoundTag();
        values.putString("name", "'); evil('");
        values.putString("html", "<script>evil()</script>");
        FromServer.change(ID, values);
        SessionTesting.step(session);
        session.post(() -> {
            Element d = session.element("d");
            d.setInnerHTML("<script>evil()</script>");
            Element made = session.dom().createElement("script");
            made.setTextContent("evil()");
            session.dom().getBody().appendChild(made);
            session.element("s").setTextContent("evil()");
        });
        SessionTesting.step(session);
        assertTrue(ran.stream().noneMatch(r -> r.contains("evil")), ran.toString());
        int before = ran.size();
        session.post(() -> session.loadLocalHtml(files.get(FILE), null, 200, 100)); // 値があるまま、もう 1 度開く
        SessionTesting.step(session);
        assertTrue(ran.subList(before, ran.size()).stream().noneMatch(r -> r.contains("evil")), ran.toString());
    }

    @Test
    @DisplayName("値で src を選ばせない")
    void aValueDoesNotChooseTheFile() {
        file("other:tool.js", "tool()");
        SessionContext session = ClientWebManager.getOrCreateSession(ID);
        session.stateStore().set("tool", "other:tool.js");
        open("<script src='{{tool}}'></script>");
        assertEquals(List.of(), ran);
    }

    @Test
    @DisplayName("src の先がサーバーのパックのファイルなら、それも、そのページの残りも動かない")
    void aFileOfTheServer() {
        files.put("mymod:ui/a.js", new SourcedText("evil()", PageOrigin.SERVER, "mymod:ui/a.js"));
        SessionContext session = open("<script>one()</script><script src='a.js'></script><script>two()</script>");
        assertEquals(List.of("mymod:ui/shop.html:1 one()"), ran);
        assertEquals(PageOrigin.SERVER, session.origin());
        assertEquals(false, hosts.getFirst().allowed(), "先に動いたものの受け手とタイマーも止まる");
    }

    @Test
    @DisplayName("続けて 2 つ読んでも、サーバーのページを手元のページと取り違えない")
    void twoPagesInOneTask() {
        SessionContext session = ClientWebManager.getOrCreateSession(ID);
        session.post(() -> {
            session.loadLocalHtml("<script>evil()</script>", 200, 100);
            session.loadLocalHtml(SourcedText.own("<script>one()</script>", FILE), null, 200, 100);
        });
        SessionTesting.step(session);
        assertEquals(List.of("mymod:ui/shop.html:1 one()"), ran);
        ran.clear();
        session.post(() -> {
            session.loadLocalHtml(SourcedText.own("<script>one()</script>", FILE), null, 200, 100);
            session.loadLocalHtml("<script>evil()</script>", 200, 100);
        });
        SessionTesting.step(session);
        assertEquals(List.of("mymod:ui/shop.html:1 one()"), ran);
        assertEquals(PageOrigin.SERVER, session.origin());
    }

    @Test
    @DisplayName("ページが替わるか閉じると、前の文書の受け手とタイマーは動かない")
    void anOldDocumentIsSilent() {
        open("<script>one()</script>");
        assertTrue(hosts.getFirst().allowed());
        SessionContext session = open("<script>two()</script>");
        assertEquals(List.of(false, true), hosts.stream().map(PageScriptHost::allowed).toList());
        assertEquals(PageOrigin.OWN, session.origin());
        ClientWebManager.clearSession(ID);
        assertEquals(List.of(false, false), hosts.stream().map(PageScriptHost::allowed).toList());
    }

    @Test
    @DisplayName("動かしたスクリプトのファイルが変わると、ページの変化として答える（CSS だけの差し替えでは済まない）")
    void aChangedScriptIsAChangeOfThePage() {
        file("mymod:ui/a.js", "one()");
        file("mymod:ui/a.css", "p{color:red}");
        SessionContext session = open("<link rel=stylesheet href='a.css'><script src='a.js'></script>");
        assertEquals(false, session.files().changes().any());
        file("mymod:ui/a.css", "p{color:blue}");
        assertEquals(new PageFiles.Changes(false, Set.of("a.css")), session.files().changes());
        file("mymod:ui/a.js", "two()");
        assertEquals(new PageFiles.Changes(true, Set.of()), session.files().changes());
    }

    @Test
    @DisplayName("残した値は、ページの MOD のもの")
    void valuesOfTheMod() {
        open("<script>one()</script>");
        file("other:x.html", "<script>two()</script>");
        ClientWebManager.initOrBindSession(ID + "2", null, ResourceLocation.parse("other:x.html"), 200, 100, true);
        SessionTesting.step(ClientWebManager.getSession(ID + "2"));
        hosts.getFirst().storage().set("k", "mine");
        assertEquals("mine", storage.of("mymod:any.html").get("k"));
        assertNull(hosts.getLast().storage().get("k"));
    }

    @Test
    @DisplayName("動かす側が別にいるページ（ページの試験）は、前に残した値を見ず、値も残さない（EF13-4）")
    void aSteeredPageKeepsNothing() {
        storage.of("mymod:any.html").set("k", "mine");
        file(FILE, "<script>one()</script>");
        SessionContext session = ClientWebManager.getOrCreateSession(ID, () -> PageSize.of(200, 100, 1));
        session.steer();
        ClientWebManager.initOrBindSession(ID, null, ResourceLocation.parse(FILE), 200, 100, true);
        SessionTesting.step(session);
        KeptValues seen = hosts.getFirst().storage();
        assertNull(seen.get("k"));
        seen.set("k", "test");
        assertEquals("mine", storage.of("mymod:any.html").get("k"));
    }

    @Test
    @DisplayName("サーバーが送ったページに <script> があれば、動かないことを知らせる（/ef open で開いた、手元のフォルダーのページも）")
    void aServedPageSaysWhy() {
        FromServer.open("", ID, new CompoundTag());
        FromServer.page(ID, "<p>no script</p>", 200, 100);
        SessionTesting.step(ClientWebManager.getSession(ID));
        assertEquals(Set.of(), PageScripting.current().told);
        FromServer.page(ID, PageContent.html("<p>1</p><script>one()</script>", "", "pages:shop.html"), new CompoundTag(), 200, 100);
        SessionTesting.step(ClientWebManager.getSession(ID));
        assertEquals(Set.of(PageScripts.NOT_OWN), PageScripting.current().told);
        assertEquals(List.of(), ran);
    }

    @Test
    @DisplayName("実行系が無ければ、スクリプトは動かず、ページはそのまま出る")
    void withoutAnEngine() {
        PageScripting.use(new PageScripting(null, storage));
        SessionContext session = open("<p id=a>1</p><script>one()</script><p id=b>2</p>");
        assertEquals(List.of(), ran);
        assertEquals("12", SessionTesting.read(session, () -> session.element("a").getTextContent() + session.element("b").getTextContent()));
    }

    private static List<String> lines(SessionContext session) {
        return PageConsole.of(session).lines().stream().map(each -> each.level() + " " + each.text() + (each.place().isEmpty() ? "" : " @" + each.place()) + (each.times() == 1 ? "" : " x" + each.times())
                + each.elements().stream().map(el -> " <" + el.name() + ">").reduce("", String::concat)).toList();
    }

    @Test
    @DisplayName("出力と失敗は、ページごとに残る。続けて同じなら数え、ページを読み直しても残り、区切りが入る（EF13-9）")
    void theOutputOfThePageIsKept() {
        SessionContext session = open("<p id=a class='x y'>1</p><script>one()</script>");
        assertEquals(List.of(), lines(session), "開いただけでは、何も出ない");
        PageScriptHost host = hosts.getFirst();
        for (int i = 0; i < 3; i++) host.log(ConsoleLevel.LOG, "hi", List.of(), FILE, 2);
        host.log(ConsoleLevel.WARN, "el", List.of(session.element("a")), FILE, 0);
        host.failed("broken", FILE, 7);
        assertEquals(List.of("LOG hi @mymod:ui/shop.html:2 x3", "WARN el @mymod:ui/shop.html <p#a.x.y>", "ERROR broken @mymod:ui/shop.html:7"), lines(session));
        long version = PageConsole.of(session).version();
        open("<p id=a>2</p>");
        assertEquals("PAGE mymod:ui/shop.html", lines(session).getLast());
        assertTrue(PageConsole.of(session).version() > version);
        host.clearLog();
        assertEquals(List.of(), lines(session));

        for (int i = 0; i < PageConsole.MOST + 5; i++) host.log(ConsoleLevel.LOG, "line " + i, List.of(), "", 0);
        assertEquals(PageConsole.MOST, lines(session).size());
        assertEquals("LOG line 5", lines(session).getFirst());
        host.log(ConsoleLevel.LOG, "x".repeat(5_000), List.of(), "", 0);
        assertEquals("LOG ".length() + PageConsole.LONGEST + 1, lines(session).getLast().length());
    }

    @Test
    @DisplayName("打ったコードは、手元のページでだけ動く（スクリプトの無いページでも）。その失敗は、ページのエラーに数えない（EF13-9）")
    void typedCodeRunsOnlyInOwnPages() {
        SessionContext session = open("<p id=a>1</p>");
        PageConsole console = PageConsole.of(session);
        assertTrue(console.canType());
        session.post(() -> console.type(session.dom().getDefaultView(), "1 + 1", session.element("a")));
        assertEquals(List.of("typed 1 + 1"), ran);
        assertEquals(List.of("TYPED 1 + 1", "ANSWER answer <p#a>"), lines(session));
        hosts.getFirst().failed("no such name", PageScriptHost.TYPED, 1);
        assertEquals("ERROR no such name", lines(session).getLast());
        assertEquals(List.of(), session.problems().list());

        FromServer.page(ID, PageContent.html("<p>1</p>", "", "pages:shop.html"), new CompoundTag(), 200, 100);
        SessionContext now = ClientWebManager.getSession(ID);
        SessionTesting.step(now);
        PageConsole served = PageConsole.of(now);
        assertEquals(List.of(true, false), List.of(served.hasRuntime(), served.canType()));
        now.post(() -> served.type(now.dom().getDefaultView(), "evil()", null));
        assertEquals(List.of("typed 1 + 1"), ran);
    }

    @Test
    @DisplayName("スクリプトの後に書いてある所も、値と CSS が当たる")
    void theRestOfThePageAfterAScript() {
        SessionContext session = ClientWebManager.getOrCreateSession(ID);
        session.stateStore().set("name", "iron");
        open("<style>p{width:50px}</style><script>one()</script><p id=p>{{name}}</p>");
        assertEquals("iron 50", SessionTesting.read(session, () -> session.element("p").getTextContent() + " " + Math.round(session.element("p").getBoundingClientRect().getWidth())));
    }
}
