package com.nishiyu.enderframelib.client;

import io.github.bulixengine.core.dom.node.NodeBuild;
import io.github.bulixengine.common.TestItems;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.ReactiveStateStore;
import io.github.bulixengine.core.dom.node.HtmlNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import io.github.bulixengine.common.Document;
import io.github.bulixengine.core.paint.*;
import io.github.bulixengine.core.text.*;
import io.github.bulixengine.core.text.model.*;
import io.github.bulixengine.common.ScrollState;
import io.github.bulixengine.core.layout.model.Viewport;
import io.github.bulixengine.core.layout.model.LayoutMetrics;
import io.github.bulixengine.core.css.model.Overflow;
import io.github.bulixengine.core.css.model.TextAlign;
import io.github.bulixengine.core.css.model.BorderStyle;

/**
 * R3: ReactiveStateStore の宣言的バインディング載せ替え（実 DOM 直接変更、
 * テンプレート文字列保持、data-for のキーによるノード再利用）を検証するテスト。
 */
public class ReactiveStateStoreTest {

    private static final String SESSION_ID = "test_store_session";

    @BeforeEach
    public void setup() {
        ClientWebManager.clearSession(SESSION_ID);
    }

    @AfterEach
    public void teardown() {
        ClientWebManager.clearSession(SESSION_ID);
    }

    private static SessionContext session() {
        return ClientWebManager.getOrCreateSession(SESSION_ID);
    }

    @Test
    public void testTextPlaceholderMultipleUpdates() {
        String html = "<div id='root'><p id='msg'>Hello {{name}}, count is {{count}}</p></div>";
        session().loadLocalHtml(html, 800, 600);

        ReactiveStateStore store = new ReactiveStateStore(SESSION_ID);
        store.set("name", "Alice").set("count", 1);
        store.syncToDom();

        HtmlNode msg = com.nishiyu.enderframelib.client.SessionTesting.root(session()).getElementById("msg");
        assertNotNull(msg);
        assertEquals("Hello Alice, count is 1", msg.getTextContent());

        // 2回目の更新: テンプレート文字列が保持され、正しく再置換されること
        store.set("name", "Bob").set("count", 42);
        store.syncToDom();
        assertEquals("Hello Bob, count is 42", msg.getTextContent());
    }

    @Test
    public void testAttributePlaceholderUpdates() {
        String html = "<div id='root'><a id='link' href='{{url}}' title='{{tooltip}}'>Click</a></div>";
        session().loadLocalHtml(html, 800, 600);

        ReactiveStateStore store = new ReactiveStateStore(SESSION_ID);
        store.set("url", "https://example.com").set("tooltip", "Example Site");
        store.syncToDom();

        HtmlNode link = com.nishiyu.enderframelib.client.SessionTesting.root(session()).getElementById("link");
        assertNotNull(link);
        assertEquals("https://example.com", link.getAttribute("href"));
        assertEquals("Example Site", link.getAttribute("title"));

        // 更新
        store.set("url", "https://google.com").set("tooltip", "Google");
        store.syncToDom();
        assertEquals("https://google.com", link.getAttribute("href"));
        assertEquals("Google", link.getAttribute("title"));
    }

    @Test
    public void testDataModelTwoWayBinding() {
        String html = "<div id='root'><input id='username' type='text' data-model='user' value='initial' /></div>";
        session().loadLocalHtml(html, 800, 600);

        ReactiveStateStore store = new ReactiveStateStore(SESSION_ID);
        store.syncToDom();

        // 初回同期で input の value が store に取り込まれる
        assertEquals("initial", store.get("user"));

        // store の変更が DOM へ反映される
        store.set("user", "changedFromStore");
        store.syncToDom();
        HtmlNode input = com.nishiyu.enderframelib.client.SessionTesting.root(session()).getElementById("username");
        assertEquals("changedFromStore", input.getAttribute("value"));

        // UI 側の入力変更が store へ反映される
        store.notifyElementModelChanged("username", "userInputText");
        assertEquals("userInputText", store.get("user"));
    }

    @Test
    public void testDataIfAndDataShow() {
        String html = "<div id='root'>"
                + "<div id='if_target' data-if='ready'>Ready</div>"
                + "<div id='show_target' data-show='count > 0' style='display: block;'>Count</div>"
                + "</div>";
        session().loadLocalHtml(html, 800, 600);

        ReactiveStateStore store = new ReactiveStateStore(SESSION_ID);
        store.set("ready", false).set("count", 0);
        store.syncToDom();

        HtmlNode ifTarget = com.nishiyu.enderframelib.client.SessionTesting.root(session()).getElementById("if_target");
        HtmlNode showTarget = com.nishiyu.enderframelib.client.SessionTesting.root(session()).getElementById("show_target");

        assertTrue(ifTarget.hasAttribute("hidden"), "data-if が false の場合 hidden 属性が付く");
        assertTrue(showTarget.getAttribute("style").contains("display: none"), "data-show が false の場合 display: none になる");

        // 条件を反転
        store.set("ready", true).set("count", 5);
        store.syncToDom();

        assertFalse(ifTarget.hasAttribute("hidden"), "data-if が true の場合 hidden 属性が外れる");
        assertFalse(showTarget.getAttribute("style").contains("display: none"), "data-show が true の場合 display: none が解除される");
    }

    /**
     * バインディングで書き換えた style・class・表示が、他の操作（クリックによるフォーカス移動など）無しで
     * 次のレイアウトに反映されること。以前は書き換えた要素の算出スタイルのキャッシュが捨てられず、
     * 古いスタイルのまま描かれていた。
     */
    @Test
    public void testBoundStyleChangesReachLayoutWithoutOtherInvalidation() {
        try {
            String html = "<style>#mover{position:absolute;width:10px;height:10px;background:red}"
                    + "#overlay{display:none;position:absolute;width:20px;height:20px;background:blue}"
                    + "#mover.wide{width:40px}</style>"
                    + "<div id='mover' data-bind='style.left:x' data-class='wide:isWide'></div>"
                    + "<div id='overlay' data-show='shown' data-orig-display='block'></div>";
            session().loadLocalHtml(html, 200, 200);
            ReactiveStateStore store = new ReactiveStateStore(SESSION_ID);
            store.set("x", "5px").set("isWide", false).set("shown", false);
            store.syncToDom();
            assertEquals(5, itemById("mover").x(), "初回のバインディングが反映される");
            assertNull(itemById("overlay"));

            store.set("x", "50px").set("isWide", true).set("shown", true);
            store.syncToDom();
            assertEquals(50, itemById("mover").x(), "style.left の変更が反映される");
            assertEquals(40, itemById("mover").width(), "data-class の変更が反映される");
            assertNotNull(itemById("overlay"), "スタイルシートで display:none の要素を data-show で表示できる");
        } finally {
        }
    }

    /**
     * 数値のスタイルバインディングは style 属性を書き換えず BindingPatchTable の列へ直接書かれ、
     * それでも実際のレイアウトに反映され続けること（初回・更新・数値でない値への退避と復帰）。
     */
    @Test
    public void testNumericStyleBindingsReachLayoutThroughThePatchTable() {
        try {
            String html = "<style>#bar{position:absolute;left:0;top:0;height:10px;background:red}"
                    + "#pct{position:absolute;left:0;top:20px;height:10px;background:blue}</style>"
                    + "<div id='bar' style='width: {{w}}px'></div>"
                    + "<div id='pct' style='width: {{p}}%'></div>";
            session().loadLocalHtml(html, 200, 200);
            ReactiveStateStore store = new ReactiveStateStore(SESSION_ID);
            store.set("w", "30").set("p", "25");
            store.syncToDom();
            assertEquals(30, itemById("bar").width(), "初回の値が反映される");
            assertEquals(50, itemById("pct").width(), "% も反映される（200 の 25%）");
            HtmlNode bar = com.nishiyu.enderframelib.client.SessionTesting.root(session()).getElementById("bar");
            assertTrue(bar.getAttribute("style").isBlank(), "属性には書き戻さない: " + bar.getAttribute("style"));
            assertNotNull(bar.inlineOverlay());

            for (int w = 31; w <= 60; w += 7) {
                store.set("w", String.valueOf(w));
                store.syncToDom();
                assertEquals(w, itemById("bar").width(), "更新ごとに追随する w=" + w);
            }
            store.set("p", "50");
            store.syncToDom();
            assertEquals(100, itemById("pct").width());
            assertEquals(59, itemById("bar").width(), "無関係のキーの更新で他の値は変わらない");

            store.set("w", "80");
            store.syncToDom();
            assertEquals(80, itemById("bar").width());
        } finally {
        }
    }

    private static io.github.bulixengine.common.TestItem itemById(String id) {
        return io.github.bulixengine.common.TestItems.absolute(TestItems.of(framed(session()))).stream().filter(i -> id.equals(i.id())).findFirst().orElse(null);
    }

    @Test
    public void testDataShowRestoresOriginalDisplayInsteadOfForcingFlex() {
        // id の無い要素が複数あっても、それぞれ元の display を保つこと
        String html = "<div id='root'>"
                + "<div class='page' data-show='a'><h2>A</h2><p>a</p></div>"
                + "<div class='page' data-show='b' style='display: grid; color: red;'><h2>B</h2></div>"
                + "<div class='page' data-show='c' data-orig-display='inline-block'>C</div>"
                + "</div>";
        session().loadLocalHtml(html, 800, 600);
        HtmlNode root = com.nishiyu.enderframelib.client.SessionTesting.root(session()).getElementById("root");
        HtmlNode a = root.children().get(0);
        HtmlNode b = root.children().get(1);
        HtmlNode c = root.children().get(2);

        ReactiveStateStore store = new ReactiveStateStore(SESSION_ID);
        store.set("a", false).set("b", false).set("c", false);
        store.syncToDom();
        assertEquals("none", a.getStyleProperty("display"));
        assertEquals("none", b.getStyleProperty("display"));
        assertEquals("none", c.getStyleProperty("display"));

        store.set("a", true).set("b", true).set("c", true);
        store.syncToDom();
        assertNull(a.getStyleProperty("display"),
                "インライン display が無い要素は display を外してスタイルシート（div なら block）に委ねる。flex を付けない");
        assertEquals("grid", b.getStyleProperty("display"), "元のインライン display を復元する");
        assertEquals("red", b.getStyleProperty("color"), "他のインライン宣言は残す");
        assertEquals("inline-block", c.getStyleProperty("display"), "data-orig-display の指定を優先する");

        store.set("a", false).set("b", false);
        store.syncToDom();
        store.set("a", true).set("b", true);
        store.syncToDom();
        assertNull(a.getStyleProperty("display"), "切り替えを繰り返しても元に戻る");
        assertEquals("grid", b.getStyleProperty("display"));
    }

    @Test
    public void testDataClass() {
        String html = "<div id='root'><div id='box' data-class='active:isActive, alert:errorCount > 0'>Box</div></div>";
        session().loadLocalHtml(html, 800, 600);

        ReactiveStateStore store = new ReactiveStateStore(SESSION_ID);
        store.set("isActive", true).set("errorCount", 0);
        store.syncToDom();

        HtmlNode box = com.nishiyu.enderframelib.client.SessionTesting.root(session()).getElementById("box");
        assertTrue(box.hasClass("active"));
        assertFalse(box.hasClass("alert"));

        store.set("isActive", false).set("errorCount", 2);
        store.syncToDom();

        assertFalse(box.hasClass("active"));
        assertTrue(box.hasClass("alert"));
    }

    @Test
    public void testDataForReusesNodesByKey() {
        String html = "<div id='root'>"
                + "<ul id='user_list' data-for='item in items'>"
                + "<li id='row' data-key='{{item.id}}'>{{item.title}}</li>"
                + "</ul>"
                + "</div>";
        session().loadLocalHtml(html, 800, 600);

        ReactiveStateStore store = new ReactiveStateStore(SESSION_ID);
        store.setList("items", List.of(
                Map.of("id", "k1", "title", "First"),
                Map.of("id", "k2", "title", "Second")
        ));
        store.syncToDom();

        HtmlNode list = com.nishiyu.enderframelib.client.SessionTesting.root(session()).getElementById("user_list");
        assertNotNull(list);
        assertEquals(2, list.children().size());

        HtmlNode firstNode = list.children().get(0);
        HtmlNode secondNode = list.children().get(1);
        assertEquals("First", firstNode.getTextContent());
        assertEquals("Second", secondNode.getTextContent());

        // 順序入れ替え + 更新 + 新規追加:
        // k2 (先頭へ移動・更新), k1 (2番目へ移動・更新), k3 (新規追加)
        store.setList("items", List.of(
                Map.of("id", "k2", "title", "Second Updated"),
                Map.of("id", "k1", "title", "First Updated"),
                Map.of("id", "k3", "title", "Third New")
        ));
        store.syncToDom();

        assertEquals(3, list.children().size());

        // 鍵による同一ノード再利用の検証 (R3要件)
        assertSame(secondNode, list.children().get(0), "k2 のノードインスタンスが再利用されること");
        assertSame(firstNode, list.children().get(1), "k1 のノードインスタンスが再利用されること");

        assertEquals("Second Updated", list.children().get(0).getTextContent());
        assertEquals("First Updated", list.children().get(1).getTextContent());
        assertEquals("Third New", list.children().get(2).getTextContent());
    }

    // ------------------------------------------------------------------
    // R0+: 宣言的バインディング・入力同期が MutationObserver を通ること（監査 2026-10-25）
    // DOM API（setAttribute）を通すので観測される（Phase 1 / T8）。
    // ------------------------------------------------------------------

    private static java.util.List<io.github.bulixengine.web.MutationRecord> observeAttributes(
            io.github.bulixengine.web.MutationObserver observer, HtmlNode target) {
        observer.observe(target, io.github.bulixengine.web.MutationObserverInit.builder()
                .attributes(true).attributeOldValue(true).subtree(true).build());
        return new java.util.ArrayList<>();
    }

    private static boolean hasAttributeRecord(java.util.List<io.github.bulixengine.web.MutationRecord> records,
                                              String name) {
        return records.stream().anyMatch(r -> "attributes".equals(r.getType()) && name.equals(r.getAttributeName()));
    }

    @Test
    public void testApplyI18nAttributesFiresMutationObserver() {
        java.util.function.Function<String, String> saved = io.github.bulixengine.core.EngineContext.global().host().i18nResolver();
        io.github.bulixengine.core.EngineContext.global().updateHost(h -> h.withI18nResolver(key -> "tr:" + key));
        try {
            HtmlNode input = io.github.bulixengine.core.dom.node.HtmlElement.create("input");
            NodeBuild.bindDocument(input, new io.github.bulixengine.core.dom.node.HtmlDocument());
            input.setAttribute("data-i18n-placeholder", "ui.name");
            java.util.List<io.github.bulixengine.web.MutationRecord> received = new java.util.ArrayList<>();
            var observer = input.getOwnerDocument().getDefaultView().newMutationObserver((records, obs) -> received.addAll(records));
            observeAttributes(observer, input);

            assertTrue(io.github.bulixengine.core.dom.Bindings.applyI18nAttributes(input));
            received.addAll(observer.takeRecords());

            assertEquals("tr:ui.name", input.getAttribute("placeholder"));
            assertTrue(hasAttributeRecord(received, "placeholder"), "placeholder の変更が MutationObserver に届くこと");
        } finally {
            io.github.bulixengine.core.EngineContext.global().updateHost(h -> h.withI18nResolver(saved));
        }
    }

    @Test
    public void testApplyLocalVariablesFiresMutationObserver() {
        HtmlNode live = io.github.bulixengine.core.dom.node.HtmlElement.create("div");
        live.setAttribute("title", "Level {{@level}}");
        NodeBuild.bindDocument(live, new io.github.bulixengine.core.dom.node.HtmlDocument());
        java.util.List<io.github.bulixengine.web.MutationRecord> received = new java.util.ArrayList<>();
        var observer = live.getOwnerDocument().getDefaultView().newMutationObserver((records, obs) -> received.addAll(records));
        observeAttributes(observer, live);

        com.nishiyu.enderframelib.dom.TemplateVariables vars = new com.nishiyu.enderframelib.dom.TemplateVariables((k, a) -> k);
        vars.collect(live);
        assertTrue(vars.apply(Map.of("@level", "7")));
        received.addAll(observer.takeRecords());

        assertEquals("Level 7", live.getAttribute("title"));
        assertTrue(hasAttributeRecord(received, "title"), "テンプレート変数による属性変更が MutationObserver に届くこと");
    }

    @Test
    public void testInputValueSyncFiresMutationObserver() {
        session().loadLocalHtml("<div><input id='name' type='text' value='a'></div>", 800, 600);
        HtmlNode input = com.nishiyu.enderframelib.client.SessionTesting.root(session()).getElementById("name");
        java.util.List<io.github.bulixengine.web.MutationRecord> received = new java.util.ArrayList<>();
        var observer = input.getOwnerDocument().getDefaultView().newMutationObserver((records, obs) -> received.addAll(records));
        observeAttributes(observer, input);

        new com.nishiyu.enderframelib.client.gui.EnderScreenDelegate(SESSION_ID, session().stateStore())
                .syncInputValueToDomNodes("name", "typed");
        received.addAll(observer.takeRecords());

        assertEquals("typed", input.getAttribute("value"));
        assertTrue(hasAttributeRecord(received, "value"), "入力値の DOM 同期が MutationObserver に届くこと");
    }

    /** フレームの最初の論理の側（M4-6b の ClientWebManager#beginFrame。MOD はフレームごとに 1 回）を済ませたビュー。 */
    private static io.github.bulixengine.host.View framed(SessionContext s) {
        com.nishiyu.enderframelib.client.ClientWebManager.beginFrame(); // フレームの最初の論理の側（M4-6b。MOD はフレームごとに 1 回）
        return s.view();
    }
}
