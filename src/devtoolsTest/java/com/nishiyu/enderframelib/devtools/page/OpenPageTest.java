package com.nishiyu.enderframelib.devtools.page;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionKind;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.resource.PageOrigin;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.inspect.MatchedRule;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 開いているページのことを答える土台（EF13-7）。 */
class OpenPageTest {
    private static final String ID = "devtools_page", OTHER = "devtools_other";
    private static final PageNode.Limits ALL = new PageNode.Limits(1000, 100, 1000);

    @AfterEach
    void close() {
        ClientWebManager.clearSession(ID);
        ClientWebManager.clearSession(OTHER);
    }

    private static SessionContext open(String id, String html) {
        SessionContext session = ClientWebManager.getOrCreateSession(id);
        session.post(() -> session.loadLocalHtml(html, 400, 300));
        SessionTesting.step(session);
        return session;
    }

    private static ElementHandle handle(SessionContext session, String id) {
        return SessionTesting.read(session, () -> session.view().elements().handle(session.element(id)));
    }

    private static OpenPage page(String id) { return OpenPage.find(id).orElseThrow(); }

    private static PageNode tree(SessionContext session, String from, PageNode.Limits limits) {
        return page(session.sessionId()).tree(handle(session, from), limits).join().orElseThrow();
    }

    private static List<String> names(List<PageNode> nodes) { return nodes.stream().map(PageNode::selector).toList(); }

    @Test
    @DisplayName("ページの試験が動かしているページは、並べない（エラーの知らせにも出ない。EF13-4）")
    void leavesOutThePagesOfTests() {
        open(ID, "<p>a</p>");
        ClientWebManager.getOrCreateSession(OTHER).steer();
        assertEquals(List.of(ID), OpenPage.all().stream().map(p -> p.summary().id()).filter(id -> id.startsWith("devtools_")).toList());
    }

    @Test
    @DisplayName("開いているページが ID の順に並び、大きさと、どこのページかが分かる")
    void listsTheOpenPages() {
        open(OTHER, "<p>b</p>");
        open(ID, "<p>a</p>");
        List<OpenPage.Summary> ours = OpenPage.all().stream().map(OpenPage::summary).filter(s -> s.id().startsWith("devtools_")).toList();
        assertEquals(List.of(OTHER, ID), ours.stream().map(OpenPage.Summary::id).toList());
        OpenPage.Summary first = ours.get(1);
        assertEquals(new OpenPage.Summary(ID, SessionKind.LOCAL, PageOrigin.SERVER, 400, 300, 0, false), first, "Java が作った HTML は、手元のファイルではない");
        assertEquals(Optional.empty(), OpenPage.find("nowhere"));
    }

    @Test
    @DisplayName("要素の木は、名前・属性・すぐ中の文字を、書いた順に持つ")
    void copiesTheTree() {
        SessionContext session = open(ID, "<main id=top class='card  wide' data-x=1>one <b>two</b>\n  three<ul><li>a<li>b</ul></main>");
        PageNode top = tree(session, "top", ALL);
        assertEquals("main#top.card.wide", top.selector());
        assertEquals(List.of("id", "class", "data-x"), List.copyOf(top.attributes().keySet()));
        assertEquals("one three", top.text());
        assertEquals(List.of("b", "ul"), names(top.children()));
        assertEquals(List.of("a", "b"), top.children().get(1).children().stream().map(PageNode::text).toList());
        assertEquals(5, top.count());
        PageNode whole = page(ID).tree(ALL).join();
        assertEquals("html", whole.tag());
        assertEquals(List.of("head", "body"), names(whole.children()));
    }

    @Test
    @DisplayName("上限があれば、浅い要素から入れ、入れなかった数を言う")
    void keepsToTheLimits() {
        SessionContext session = open(ID, "<div id=top><i>1<u>deep</u></i><i>2</i><i>3</i><i>a long text</i></div>");
        PageNode few = tree(session, "top", new PageNode.Limits(4, 100, 5));
        assertEquals(List.of("1", "2", "3"), few.children().stream().map(PageNode::text).toList());
        assertEquals(1, few.left());
        assertEquals(1, few.children().getFirst().left(), "中の要素も、入れなかった数を言う");
        PageNode flat = tree(session, "top", new PageNode.Limits(100, 1, 6));
        assertEquals(4, flat.children().size());
        assertEquals("a long…", flat.children().get(3).text());
        assertEquals(5, flat.count());
        assertEquals(0, tree(session, "top", PageNode.Limits.ONE).children().size());
    }

    @Test
    @DisplayName("要素の、掛かった規則・勝った宣言・ボックス・欄の値")
    void tellsEverythingAboutAnElement() {
        SessionContext session = open(ID, "<style>body{margin:0} p{color:red;padding:3px} #p{color:blue}</style><p id=p style='width:50px'>x</p>"
                + "<input id=name value=Tom><input id=key type=password value=secret><i id=gone style='display:none'>x</i>");
        ElementFacts p = page(ID).facts(handle(session, "p")).join().orElseThrow();
        assertEquals("p#p", p.node().selector());
        assertNotNull(p.report());
        assertEquals("blue", p.report().declarations().get("color").value());
        List<String> own = p.report().rules().stream().filter(r -> r.origin() == MatchedRule.Origin.AUTHOR && r.source() == MatchedRule.Source.RULE).map(MatchedRule::selector).toList();
        assertEquals(List.of("p", "#p"), own);
        assertEquals(3, p.report().padding().left());
        assertEquals(56, p.report().borderBox().getWidth());
        assertNull(p.value());
        assertEquals("Tom", page(ID).facts(handle(session, "name")).join().orElseThrow().value());
        assertEquals("••••••", page(ID).facts(handle(session, "key")).join().orElseThrow().value(), "パスワードは見せない");
        ElementFacts gone = page(ID).facts(handle(session, "gone")).join().orElseThrow();
        assertEquals("i", gone.node().tag());
        assertNull(gone.report(), "ボックスの無い要素");
    }

    @Test
    @DisplayName("パスワードの欄は、属性に書いた初めの値も見せない")
    void hidesThePasswordInTheAttributesToo() {
        SessionContext session = open(ID, "<form id=f><input id=key type=PassWord value=secret></form>");
        assertEquals("••••••", page(ID).facts(handle(session, "key")).join().orElseThrow().node().attributes().get("value"));
        assertEquals("••••••", tree(session, "f", ALL).children().getFirst().attributes().get("value"));
    }

    @Test
    @DisplayName("ページに渡っている値と、もう無い要素")
    void valuesAndElementsThatAreGone() {
        SessionContext session = open(ID, "<b id=n data-bind=n></b>");
        session.stateStore().set("n", 7);
        assertEquals("7", page(ID).values().join().get("n"));
        ElementHandle n = handle(session, "n");
        assertEquals("b#n", page(ID).lately(n).selector());
        session.post(() -> session.element("n").remove());
        assertEquals(Optional.empty(), page(ID).tree(n, ALL).join());
        assertEquals(Optional.empty(), page(ID).facts(n).join());
    }

    @Test
    @DisplayName("先に頼んだ仕事の後のページを答える。答える前にページが閉じたら、待たせずに取り消す")
    void answersAfterTheWorkBeforeIt() {
        ArrayDeque<Runnable> pending = new ArrayDeque<>();
        boolean[] hold = {false};
        Executor was = ClientLogicThreads.executor();
        ClientLogicThreads.use(work -> { // セッションは、開いたときの実行器を使い続ける
            if (hold[0]) pending.add(work);
            else work.run();
        });
        try {
            SessionContext session = open(ID, "<b id=n>1</b>");
            ElementHandle n = handle(session, "n");
            hold[0] = true;
            session.post(() -> session.element("n").setTextContent("2"));
            CompletableFuture<Optional<PageNode>> answer = page(ID).tree(n, ALL);
            assertTrue(!answer.isDone());
            while (!pending.isEmpty()) pending.poll().run();
            assertEquals("2", answer.join().orElseThrow().text());

            session.post(() -> {});
            CompletableFuture<Optional<PageNode>> late = page(ID).tree(n, ALL);
            ClientWebManager.clearSession(ID);
            assertTrue(late.isCancelled());
        } finally {
            ClientLogicThreads.use(was);
        }
    }
}
