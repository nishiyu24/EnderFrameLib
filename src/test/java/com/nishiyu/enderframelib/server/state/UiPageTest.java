package com.nishiyu.enderframelib.server.state;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.network.OpenUiS2CPacket;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.resource.SourcedText;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

/** HTML のページを持つ {@link UIStateImpl}: 何をいつ送るか・受け付ける動作・放置での片付け（EF8-2・EF2-4・EF2-8・EF1-3）。 */
class UiPageTest {

    private static final String ID = "page:1";
    private static final long LATER = 11 * 60 * 1000L;

    private final ServerPlayer alice = TestServerPlayerHelper.createMockPlayer("Alice");
    private final ServerPlayer bob = TestServerPlayerHelper.createMockPlayer("Bob");

    @BeforeEach
    @AfterEach
    void clear() {
        EnderFrameServerState.clearAll();
    }

    private static UIStateImpl page(String id, String html) {
        UIStateImpl state = UIStateManager.getOrCreatePage(id);
        state.loadHtml(html);
        return state;
    }

    private static void idle() {
        UIStateManager.evictIdlePages(System.currentTimeMillis() + LATER);
    }

    private static String html(OpenUiS2CPacket packet) {
        return packet.page().html();
    }

    // ------------------------------------------------------------------ 何をいつ送るか

    @Test
    @DisplayName("見せると本文と値が 1 つのパケットで届き、値の更新は差分だけになる")
    void valuesTravelAsDeltas() {
        UIStateImpl state = page(ID, "<p>{{count}}</p>");
        SentPackets sent = SentPackets.of(state);
        state.resize(320, 200).set("count", 1);
        assertTrue(state.show(alice, UiPlacement.SCREEN));
        OpenUiS2CPacket open = sent.pagesTo(alice).getFirst();
        assertEquals("<p>{{count}}</p>", html(open));
        assertEquals(1, open.initialState().getInt("count"));
        assertEquals("320x200 SCREEN", open.width() + "x" + open.height() + " " + open.placement());
        state.flush();
        sent.clear();

        state.set("count", 2);
        UIStateManager.tickAll();
        assertEquals(0, sent.pagesTo(alice).size(), "値を替えるだけなら、ページを送り直さない");
        assertEquals(2, sent.deltasTo(alice).getFirst().deltas().getInt("count"));
    }

    @Test
    @DisplayName("本文を替えると見ている全員へ次の tick に 1 度だけ送り、同じ本文なら送らない")
    void onlyAChangedPageIsSentAgain() {
        UIStateImpl state = page(ID, "<p>old</p>");
        SentPackets sent = SentPackets.of(state);
        state.show(alice, UiPlacement.SCREEN);
        state.show(bob, UiPlacement.HUD);
        sent.clear();

        state.loadHtml("<p>old</p>");
        UIStateManager.tickAll();
        assertEquals(0, sent.count(), "同じ本文");

        state.loadHtml("<p>half</p>").loadHtml("<p>new</p>");
        UIStateManager.tickAll();
        UIStateManager.tickAll();
        for (ServerPlayer player : List.of(alice, bob)) {
            assertEquals(1, sent.to(player).size());
            OpenUiS2CPacket packet = sent.pagesTo(player).getFirst();
            assertEquals("<p>new</p>", html(packet));
            assertEquals(UiPlacement.CONTENT, packet.placement(), "映っている場所はそのまま");
        }
    }

    @Test
    @DisplayName("同じ本文は、何人・いくつの ID で使っても、サーバーで読むのは 1 度")
    void theSamePageIsReadOnce() {
        String html = "<button onclick='server:go'>go</button>";
        PageText first = PageText.of(SourcedText.unknown(html));
        for (int i = 0; i < 40; i++) assertSame(first, PageText.of(SourcedText.unknown(new String(html.toCharArray()))), "読み直した");
        PageText.forgetAll();
        assertNotSame(first, PageText.of(SourcedText.unknown(html)), "データパックの読み直しの後は、読み直す");
    }

    @Test
    @DisplayName("大きすぎるページは送らず、同じページでは 1 人に 1 度だけ伝え、小さいページに替えれば届く")
    void anOversizedPageIsRefusedAndReportedOnce() {
        UIStateImpl state = page(ID, "<p>small</p>");
        SentPackets sent = SentPackets.of(state);
        assertTrue(state.show(alice, UiPlacement.SCREEN));
        sent.clear();

        state.loadHtml("<p>" + "x".repeat(2_100_000));
        assertFalse(state.show(alice, UiPlacement.SCREEN), "false でないと、呼び手が空の画面を開く");
        state.set("count", 1);
        for (int i = 0; i < 3; i++) UIStateManager.tickAll();
        assertEquals(0, sent.pagesTo(alice).size());
        assertEquals(1, sent.deltasTo(alice).size(), "前のページのまま、値は届く");

        state.loadHtml("<p>small again</p>");
        UIStateManager.tickAll();
        assertEquals("<p>small again</p>", html(sent.pagesTo(alice).getFirst()));
    }

    @Test
    @DisplayName("本文と値を合わせて 1 つのパケットに入らないときは、入る値だけを添える")
    void valuesNeverMakeThePacketTooLarge() {
        UIStateImpl state = page(ID, "<p>" + "x".repeat(1_500_000));
        SentPackets sent = SentPackets.of(state);
        state.set("small", 1).set("large", "y".repeat(900_000));
        assertTrue(state.show(alice, UiPlacement.SCREEN));
        OpenUiS2CPacket open = sent.pagesTo(alice).getFirst();
        assertTrue(open.initialState().contains("small") && !open.initialState().contains("large"));
    }

    @Test
    @DisplayName("閉じると、見ていた人の画面へ閉じた知らせが届き、その後は閲覧者を持たない")
    void closingTellsTheViewers() {
        UIStateImpl state = page(ID, "<p>old site</p>");
        SentPackets sent = SentPackets.of(state);
        state.show(alice, UiPlacement.SCREEN);
        sent.clear();
        state.close();
        assertTrue(sent.deltasTo(alice).getFirst().closed());
        assertEquals(1, sent.count());
        assertTrue(state.viewers().isEmpty());
        assertNull(UIStateManager.find(ID));
    }

    @Test
    @DisplayName("値とページの元が失敗しても、空のページを見せない")
    void aFailingSourceShowsNothing() {
        assertThrows(IllegalStateException.class, () -> UIStateManager.getOrCreatePage(ID).loadFrom(() -> null));
        UIStateImpl state = UIStateManager.find(ID);
        SentPackets sent = SentPackets.of(state);
        assertFalse(state.show(alice, UiPlacement.SCREEN));
        assertEquals(0, sent.count());
    }

    @Test
    @DisplayName("テンプレートの状態には、ページを読み込ませられない")
    void aTemplateHasNoPage() {
        var state = UIStateManager.createState("mymod:t", "inst:1");
        assertThrows(IllegalStateException.class, () -> state.loadHtml("<p>x"));
        assertThrows(IllegalStateException.class, () -> state.resize(1, 1));
        assertThrows(IllegalStateException.class, () -> UIStateManager.getOrCreatePage("inst:1"), "同じ ID の HTML のページも作らない");
        page(ID, "<p>x");
        assertThrows(IllegalStateException.class, () -> UIStateManager.getOrCreateState("mymod:t", ID));
        assertThrows(IllegalArgumentException.class, () -> UIStateManager.getOrCreatePage("no such id"));
    }

    // ------------------------------------------------------------------ 受け付ける動作（R3・I-3）

    @Test
    @DisplayName("送ったページに書いてある動作だけを受け付ける。handler のある動作は、ページに無くても受け付ける")
    void onlyActionsInThePageAreAccepted() {
        UIStateImpl state = page(ID, "<body>"
                + "<button id=\"buy\" data-forward=\"click\" data-forward-action=\"buy:sword\">buy</button>"
                + "<button id=\"sell\" onclick=\"server:sell\">sell</button>"
                + "<button id=\"local\" onclick=\"close\">close</button>"
                + "</body>");
        assertTrue(state.declares("buy"));
        assertTrue(state.declares("sell"));
        assertFalse(state.declares("close"), "server: の付かない動作は、サーバーへ送る動作ではない");
        assertFalse(state.declares("drop_database"));
        state.onAction("from_script", (player, payload) -> {});
        assertTrue(state.declares("from_script"));
    }

    /** 以前は、ページを書き換えても受け付ける動作の一覧が替わらず、足したボタンが断られた（EF2-14）。 */
    @Test
    @DisplayName("ページを替えると、受け付ける動作も替わる")
    void actionsFollowThePage() {
        UIStateImpl state = page(ID, "<button onclick='server:old'>old</button>");
        assertTrue(state.declares("old"));
        state.loadHtml("<button onclick='server:buy'>buy</button>");
        assertTrue(state.declares("buy"), "足したボタン");
        assertFalse(state.declares("old"), "消したボタン");
    }

    // ------------------------------------------------------------------ 放置（EF2-8）

    @Test
    @DisplayName("片付けた後の古い状態の更新が、同じ ID で作り直したページの閲覧者へ届かない")
    void anEvictedStateReachesNobodyElse() {
        UIStateImpl old = page(ID, "<p>old</p>");
        SentPackets sentByOld = SentPackets.of(old);
        idle();
        assertTrue(old.isClosed());
        UIStateImpl fresh = page(ID, "<p>new</p>");
        SentPackets sent = SentPackets.of(fresh);
        assertNotSame(old, fresh);
        fresh.show(alice, UiPlacement.SCREEN);
        sent.clear();

        old.loadHtml("<p>late</p>").set("x", 1);
        old.flush();
        assertFalse(old.show(alice, UiPlacement.SCREEN));
        UIStateManager.tickAll();
        assertEquals(0, sentByOld.count() + sent.count(), "ほかのページの更新が届いた");
    }

    @Test
    @DisplayName("元から読み直せるページは、登録と値が残り、次に見せるときに今の中身を読む")
    void aPageWithASourceIsReadAgain() {
        int[] reads = {0};
        UIStateImpl state = UIStateManager.getOrCreatePage(ID);
        state.loadFrom(() -> "<p>" + ++reads[0] + "</p><button onclick='server:go'>go</button>").set("name", "kept");
        state.flush();
        idle();
        assertEquals(1, reads[0], "見る人がいない間は読まない");
        assertSame(state, UIStateManager.find(ID));
        SentPackets sent = SentPackets.of(state);
        assertTrue(state.show(alice, UiPlacement.SCREEN));
        OpenUiS2CPacket open = sent.pagesTo(alice).getFirst();
        assertTrue(html(open).startsWith("<p>2</p>"), html(open));
        assertEquals("kept", open.initialState().getString("name"));
        assertTrue(state.declares("go"));
    }

    @Test
    @DisplayName("固定したページ・見ている人がいるページ・更新が続くページは、放置で片付けない")
    void pagesInUseAreKept() {
        UIStateImpl pinned = page("idle:pinned", "<p>x"), watched = page("idle:watched", "<p>x"), unused = page("idle:unused", "<p>x");
        pinned.setPinned(true);
        watched.show(alice, UiPlacement.SCREEN);
        idle();
        assertFalse(pinned.isClosed() || watched.isClosed());
        assertTrue(unused.isClosed());

        UIStateImpl updated = page("idle:updated", "<p>x");
        long before = updated.lastUsedMillis();
        while (System.currentTimeMillis() == before) Thread.onSpinWait();
        updated.set("p", "y");
        UIStateManager.tickAll();
        assertTrue(updated.lastUsedMillis() > before, "更新も使っているうちに入る");
    }

    @Test
    @DisplayName("共有のページは 256 枚まで。古いものから片付け、見ている人がいるページとその人だけのページは残す")
    void sharedPagesAreBounded() {
        UIStateImpl watched = page("many:watched", "<p>x");
        watched.show(alice, UiPlacement.SCREEN);
        UIStateImpl personal = page(UiIds.personal("own", bob), "<p>x");
        personal.setPersonal(bob);
        for (int i = 0; i < 400; i++) page("many:" + i, "<p>x");
        assertEquals(256 + 1, UIStateManager.stateCount());
        assertNotNull(UIStateManager.find("many:399"));
        assertFalse(watched.isClosed() || personal.isClosed());
    }
}
