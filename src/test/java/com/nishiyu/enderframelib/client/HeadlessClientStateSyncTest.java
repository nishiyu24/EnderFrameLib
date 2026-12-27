package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import com.nishiyu.enderframelib.network.OpenUiS2CPacket;
import com.nishiyu.enderframelib.network.StateDeltaS2CPacket;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import com.nishiyu.enderframelib.client.boot.EnderFrameClientInit;

/**
 * フェーズ H2: クライアント側 Headless State 同期テスト。
 * OpenUiS2CPacket による DOM 展開＋初期値投入と、StateDeltaS2CPacket による差分高速バインディングを検証。
 */
public class HeadlessClientStateSyncTest {

    private static final String TEMPLATE_ID = "mymod:crusher";
    private static final String INSTANCE_ID = "block:100,64,200";

    @BeforeEach
    void setUp() {
        ClientTemplateManager.clearCache();
        ClientWebManager.clearSession(INSTANCE_ID);

        // テスト用機械 UI テンプレートを登録
        String html = """
                <html>
                <head>
                    <style>
                        .running { color: green; }
                        .idle { color: gray; }
                    </style>
                </head>
                <body>
                    <div id="machine">
                        <span id="machine-status" data-bind="status">{{status}}</span>
                        <div id="progress-val">{{progress}}</div>
                        <div id="energy-val">Energy: {{energy}}</div>
                        <div id="conditional" data-if="running">Machine is Active</div>
                    </div>
                </body>
                </html>
                """;
        ClientTemplateManager.registerTemplate(TEMPLATE_ID, html);
    }

    @AfterEach
    void tearDown() {
        ClientWebManager.clearSession(INSTANCE_ID);
        ClientTemplateManager.clearCache();
    }

    @Test
    @DisplayName("OpenUiS2CPacket 受信時にテンプレートから DOM が展開され初期 State がバインドされること")
    void testOpenUiInitialStateBinding() {
        CompoundTag initialState = new CompoundTag();
        initialState.putString("status", "Running");
        initialState.putDouble("progress", 0.35);
        initialState.putInt("energy", 48000);
        initialState.putBoolean("running", true);

        // パケット受信ハンドラを実行
        EnderFrameClientInit.handleOpenUiPacket(TEMPLATE_ID, INSTANCE_ID, initialState);

        SessionContext session = ClientWebManager.getSession(INSTANCE_ID);
        assertNotNull(session, "セッションが作成されていること");
        assertEquals(SessionKind.TEMPLATE, session.kind(), "HeadlessState フラグが true であること");
        assertNotEquals(SessionKind.SERVER, session.kind(), "Headless State では DOM はクライアントローカルであること");

        Document root = session.dom();
        assertNotNull(root, "DOM ツリーが展開されていること");

        // 初期 State のバインディングを検証
        Element statusNode = root.getElementById("machine-status");
        assertNotNull(statusNode);
        assertEquals("Running", statusNode.getTextContent());

        Element progressNode = root.getElementById("progress-val");
        assertNotNull(progressNode);
        assertEquals("0.35", progressNode.getTextContent());

        Element energyNode = root.getElementById("energy-val");
        assertNotNull(energyNode);
        assertEquals("Energy: 48000", energyNode.getTextContent());

        Element conditional = root.getElementById("conditional");
        assertNotNull(conditional);
        assertFalse(conditional.hasAttribute("hidden"), "running=true のため hidden 属性が付かないこと");
    }

    @Test
    @DisplayName("StateDeltaS2CPacket 受信時に変更キーのみが DOM に差分バインドされること")
    void testStateDeltaUpdateBinding() {
        // 1. 初回オープン
        CompoundTag initialState = new CompoundTag();
        initialState.putString("status", "Idle");
        initialState.putDouble("progress", 0.0);
        initialState.putInt("energy", 50000);
        initialState.putBoolean("running", false);
        EnderFrameClientInit.handleOpenUiPacket(TEMPLATE_ID, INSTANCE_ID, initialState);

        SessionContext session = ClientWebManager.getSession(INSTANCE_ID);
        assertNotNull(session);
        Element progressNode = session.dom().getElementById("progress-val");
        assertEquals("0.0", progressNode.getTextContent());

        // 2. 稼働中の差分更新（progress と energy のみが変更）
        CompoundTag delta = new CompoundTag();
        delta.putDouble("progress", 0.65);
        delta.putInt("energy", 45000);
        delta.putString("status", "Working");
        delta.putBoolean("running", true);

        EnderFrameClientInit.handleStateDeltaPacket(INSTANCE_ID, delta, List.of());

        // DOM が更新されていることを検証
        assertEquals("0.65", progressNode.getTextContent());
        assertEquals("Energy: 45000", session.dom().getElementById("energy-val").getTextContent());
        assertEquals("Working", session.dom().getElementById("machine-status").getTextContent());

        // ReactiveStateStore の値も整合していること
        assertEquals("0.65", session.stateStore().get("progress"));
        assertEquals("45000", session.stateStore().get("energy"));
    }

    @Test
    @DisplayName("StateDeltaS2CPacket でのキー削除が反映されること")
    void testStateDeltaKeyRemoval() {
        CompoundTag initialState = new CompoundTag();
        initialState.putString("status", "Active");
        initialState.putString("extraInfo", "Overclocked");
        EnderFrameClientInit.handleOpenUiPacket(TEMPLATE_ID, INSTANCE_ID, initialState);

        SessionContext session = ClientWebManager.getSession(INSTANCE_ID);
        assertEquals("Overclocked", session.stateStore().get("extraInfo"));

        // extraInfo を削除する差分パケット
        CompoundTag delta = new CompoundTag();

        EnderFrameClientInit.handleStateDeltaPacket(INSTANCE_ID, delta, List.of("extraInfo"));

        assertEquals("", session.stateStore().get("extraInfo"), "削除されたキーは空になること");
    }

    private static ListTag rows(String... names) {
        ListTag rows = new ListTag();
        for (String name : names) {
            CompoundTag row = new CompoundTag();
            row.putString("name", name);
            rows.add(row);
        }
        return rows;
    }

    private static int shownRows() {
        SessionContext session = ClientWebManager.getSession(INSTANCE_ID);
        SessionTesting.step(session);
        return SessionTesting.read(session, () -> session.dom().querySelectorAll(".row").getLength());
    }

    @Test
    @DisplayName("状態から一覧を消すと、画面の行も消えること（EF2-16）")
    void removingAListRemovesItsRows() {
        ClientTemplateManager.registerTemplate("mymod:rows", "<div data-for='item in items'><p class='row'>{{item.name}}</p></div>");
        CompoundTag state = new CompoundTag();
        state.put("items", rows("a", "b"));
        EnderFrameClientInit.handleOpenUiPacket("mymod:rows", INSTANCE_ID, state);
        assertEquals(2, shownRows());

        CompoundTag delta = new CompoundTag();
        EnderFrameClientInit.handleStateDeltaPacket(INSTANCE_ID, delta, List.of("items"));
        assertEquals(0, shownRows());
    }

    @Test
    @DisplayName("離れている間にサーバーで消えた値は、開き直した画面に出ないこと。画面が自分で入れた値は残ること（EF2-16）")
    void openingAgainReplacesWhatTheServerSent() {
        ClientTemplateManager.registerTemplate("mymod:rows",
                "<p id='note'>{{note}}</p><p id='tab'>{{tab}}</p><div data-for='item in items'><p class='row'>{{item.name}}</p></div>");
        CompoundTag state = new CompoundTag();
        state.putString("note", "sold");
        state.put("items", rows("a", "b"));
        EnderFrameClientInit.handleOpenUiPacket("mymod:rows", INSTANCE_ID, state);
        SessionContext session = ClientWebManager.getSession(INSTANCE_ID);
        session.stateStore().set("tab", "2");
        assertEquals(2, shownRows());

        EnderFrameClientInit.handleOpenUiPacket("mymod:rows", INSTANCE_ID, new CompoundTag());
        assertEquals(0, shownRows());
        assertEquals("", SessionTesting.read(session, () -> session.element("note").getTextContent()));
        assertEquals("2", SessionTesting.read(session, () -> session.element("tab").getTextContent()));
    }

    /**
     * 差分で文字が長くなった flex アイテムが、max-content の幅のまま 1 行に収まること。
     *
     * 何が壊れていたか: 行の折り返しが語ごとの幅の和で判定していたため、"running" から "two-viewers" に
     * 変わった状態表示が "two-" の後で折り返し、隣の要素がずれていた（runClient + 専用サーバーで確認）。
     */
    @Test
    @DisplayName("差分で長くなった flex アイテムの文字が折り返さないこと")
    void testGrownFlexItemTextStaysOnOneLine() {
        try {
            String templateId = "mymod:flex_status";
            ClientTemplateManager.registerTemplate(templateId, """
                    <style>.row { display: flex; gap: 12px; align-items: center; }</style>
                    <div class="row"><span>status:</span><span id="status">{{status}}</span><span id="next">RUNNING</span></div>
                    """);
            CompoundTag initialState = new CompoundTag();
            initialState.putString("status", "running");
            EnderFrameClientInit.handleOpenUiPacket(templateId, INSTANCE_ID, initialState);

            CompoundTag delta = new CompoundTag();
            delta.putString("status", "two-viewers");
            EnderFrameClientInit.handleStateDeltaPacket(INSTANCE_ID, delta, List.of());

            SessionContext session = ClientWebManager.getSession(INSTANCE_ID);
            SessionTesting.step(session);
            DOMRect status = rect(session, "status");
            DOMRect next = rect(session, "next");
            assertEquals(next.getHeight(), status.getHeight(), 0.01, "状態表示が 2 行になった");
            assertEquals(next.getY(), status.getY(), 0.01, "隣の要素の縦位置がずれた");
        } finally {
        }
    }

    private static DOMRect rect(SessionContext session, String id) {
        return SessionTesting.read(session, () -> session.element(id).getBoundingClientRect());
    }

    /**
     * ゲームと同じに論理の仕事を後で回しても（論理のスレッドの実行器を溜めて後で回す）、開いたテンプレートの {@code {{key}}} に初めの状態と
     * 差分が写る。開いた画面が HTML を持たずにセッションへ結んでも同じ（7H-7D の E-3 の調べで、MOD の側の届け方を確かめた。描いた文字まで
     * 届くことはエンジンの {@code StatePlaceholderRenderTest} が見る）。
     */
    @Test
    void theInitialStateReachesPlaceholdersWhenTheLogicRunsLater() {
        java.util.ArrayDeque<Runnable> pending = new java.util.ArrayDeque<>();
        java.util.concurrent.Executor was = ClientLogicThreads.executor();
        ClientLogicThreads.use(pending::add);
        try {
            CompoundTag initialState = new CompoundTag();
            initialState.putString("status", "Idle");
            initialState.putDouble("progress", 0.25);
            initialState.putInt("energy", 50000);
            EnderFrameClientInit.handleOpenUiPacket(TEMPLATE_ID, INSTANCE_ID, initialState);
            SessionContext session = ClientWebManager.getSession(INSTANCE_ID);
            while (!pending.isEmpty()) pending.poll().run();
            // 開いた画面（AbstractEnderScreen#init）は HTML を持たずにセッションへ結ぶ
            ClientWebManager.initOrBindSession(INSTANCE_ID, null, null, 854, 480, false);
            for (int i = 0; i < 3; i++) {
                ClientWebManager.beginFrame();
                while (!pending.isEmpty()) pending.poll().run();
            }
            assertEquals("Idle", session.element("machine-status").getTextContent());
            assertEquals("0.25", session.element("progress-val").getTextContent(), "{{progress}} に初めの値が写る");
            assertEquals("Energy: 50000", session.element("energy-val").getTextContent());

            CompoundTag delta = new CompoundTag();
            delta.putInt("energy", 42);
            EnderFrameClientInit.handleStateDeltaPacket(INSTANCE_ID, delta, List.of());
            ClientWebManager.beginFrame();
            while (!pending.isEmpty()) pending.poll().run();
            assertEquals("Energy: 42", session.element("energy-val").getTextContent(), "差分も {{key}} に写る");
        } finally {
            ClientLogicThreads.use(was);
        }
    }
}
