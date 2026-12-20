package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.MouseEvent;
import com.nishiyu.enderframelib.client.boot.EnderFrameClientInit.EnderFrameClientAPIImpl;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import com.nishiyu.enderframelib.network.WebActionC2SPacket;
import io.github.bulixengine.core.dom.node.CoreEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import io.github.bulixengine.core.paint.*;
import io.github.bulixengine.core.text.*;
import io.github.bulixengine.core.text.model.*;
import io.github.bulixengine.common.ScrollState;
import io.github.bulixengine.core.layout.model.Viewport;
import io.github.bulixengine.core.layout.model.LayoutMetrics;
import io.github.bulixengine.core.css.model.Overflow;
import io.github.bulixengine.core.css.model.TextAlign;
import io.github.bulixengine.core.css.model.BorderStyle;
import com.nishiyu.enderframelib.client.boot.EnderFrameClientInit;

/**
 * R3: クライアント駆動 API (EnderFrameClientAPI) およびスケジューラ (rAF, setTimeout, setInterval)、
 * preventDefault によるサーバ転送抑止のテスト。
 */
public class ClientDrivenApiTest {

    private static final String SESSION_ID = "client_test_session";

    @BeforeEach
    public void setup() {
        ClientWebManager.clearSession(SESSION_ID);
        EnderFrameClientAPI.setInstance(EnderFrameClientAPIImpl.INSTANCE);
        ClientScheduler.clearAll();
    }

    @AfterEach
    public void teardown() {
        ClientWebManager.clearSession(SESSION_ID);
        ClientScheduler.clearAll();
    }

    @Test
    public void testClientDrivenDocumentCreationAndManipulation() {
        String html = "<div id='container'><h1 id='title'>Original Title</h1></div>";
        ClientWebManager.getOrCreateSession(SESSION_ID).loadLocalHtml(html, 800, 600);
        SessionContext session = ClientWebManager.getOrCreateSession(SESSION_ID);
        session.sync().setServerManaged(false);

        Document doc = session.dom();
        assertNotNull(doc, "クライアント駆動の Document ハンドルが取得できること");
        assertFalse(session.sync().isServerManaged(), "クライアント駆動セッションは serverManaged が false");

        // DOM API による直接操作
        Element title = doc.getElementById("title");
        assertNotNull(title);
        assertEquals("Original Title", title.getTextContent());

        title.setTextContent("Modified Client Title");
        assertEquals("Modified Client Title", title.getTextContent());

        // 新しい要素の生成と追加
        Element p = doc.createElement("p");
        p.setId("para1");
        p.setTextContent("Dynamically added paragraph");
        Element container = doc.getElementById("container");
        assertNotNull(container);
        container.appendChild(p);

        Element foundP = doc.getElementById("para1");
        assertNotNull(foundP);
        assertEquals("Dynamically added paragraph", foundP.getTextContent());
    }

    @Test
    public void testClientSchedulerRafAndTimers() {
        // 時計はビューの注入した時刻（ゲームの時刻。M6f-7C: 論理のフレームを進めるたびに渡す。実時間を待たない）
        SessionContext session = ClientWebManager.getOrCreateSession(SESSION_ID);
        SessionTesting.step(session, 1000);
        AtomicBoolean rafExecuted = new AtomicBoolean(false);
        int rafId = ClientScheduler.requestAnimationFrame(SESSION_ID, timestamp -> {
            rafExecuted.set(true);
        });
        assertTrue(rafId > 0);

        // フレーム前は未実行
        assertFalse(rafExecuted.get());
        SessionTesting.step(session, 1016);
        assertTrue(rafExecuted.get(), "次のフレームで rAF コールバックが実行されること");

        // 1回実行されたら自動解除
        rafExecuted.set(false);
        SessionTesting.step(session, 1032);
        assertFalse(rafExecuted.get(), "rAF は1回実行後に解除されること");

        // setTimeout
        AtomicBoolean timeoutExecuted = new AtomicBoolean(false);
        int timeoutId = ClientScheduler.setTimeout(SESSION_ID, () -> timeoutExecuted.set(true), 20);
        assertTrue(timeoutId > 0);

        SessionTesting.step(session, 1040);
        assertFalse(timeoutExecuted.get(), "20ms 経過前は実行されない");

        SessionTesting.step(session, 1060);
        assertTrue(timeoutExecuted.get(), "20ms 経過後に setTimeout コールバックが実行されること");

        // setInterval
        AtomicInteger intervalCount = new AtomicInteger(0);
        int intervalId = ClientScheduler.setInterval(SESSION_ID, intervalCount::incrementAndGet, 10);
        assertTrue(intervalId > 0);

        SessionTesting.step(session, 1075);
        assertEquals(1, intervalCount.get());

        SessionTesting.step(session, 1085);
        assertEquals(2, intervalCount.get());

        // キャンセル
        assertTrue(ClientScheduler.clearInterval(intervalId));
        SessionTesting.step(session, 1100);
        assertEquals(2, intervalCount.get(), "キャンセル後は実行されない");
    }

    @Test
    public void testClearSessionDiscardsAllSchedulerTasks() {
        SessionContext session = ClientWebManager.getOrCreateSession(SESSION_ID);
        int raf = ClientScheduler.requestAnimationFrame(SESSION_ID, t -> {});
        int timeout = ClientScheduler.setTimeout(SESSION_ID, () -> {}, 10);
        int interval = ClientScheduler.setInterval(SESSION_ID, () -> {}, 10);

        // セッション破棄
        ClientWebManager.clearSession(SESSION_ID);

        assertTrue(session.view().isClosed(), "ビューのタイマーはビューと共に消える");
        assertFalse(ClientScheduler.cancelAnimationFrame(raf), "clearSession 後は紐づく全タスクが解除されること（リーク防止）");
        assertFalse(ClientScheduler.clearTimeout(timeout));
        assertFalse(ClientScheduler.clearInterval(interval));
    }

    @Test
    public void testPreventDefaultStopsServerActionTransfer() {
        List<WebActionC2SPacket> sentPackets = new ArrayList<>();
        ClientScreenInteractionManager.setServerActionSender(sentPackets::add);
        try {
            String html = "<div id='root'><button id='btn' onclick='server:doSomething'>Click</button></div>";
            ClientWebManager.getOrCreateSession(SESSION_ID).loadLocalHtml(html, 800, 600);

            Document doc = ClientWebManager.getOrCreateSession(SESSION_ID).dom();
            Element btn = doc.getElementById("btn");
            assertNotNull(btn);

            AtomicBoolean clientListenerRan = new AtomicBoolean(false);
            // クライアントリスナーで preventDefault を呼ぶ
            btn.addEventListener("click", evt -> {
                clientListenerRan.set(true);
                evt.preventDefault();
            });

            MouseEvent cancelled = CoreEvent.click(10, 10, 0);
            btn.dispatchEvent(cancelled);

            assertTrue(clientListenerRan.get(), "クライアントの DOM リスナーが先に実行されること");
            assertTrue(cancelled.isDefaultPrevented(), "preventDefault() が反映されていること");
            assertTrue(sentPackets.isEmpty(), "preventDefault されたためサーバアクションは転送されないこと");

            // 取り消すリスナーが無ければ、同じ要素のクリックはサーバーへ転送される
            ClientWebManager.getOrCreateSession(SESSION_ID).loadLocalHtml(html, 800, 600);
            ClientWebManager.getOrCreateSession(SESSION_ID).dom().getElementById("btn").dispatchEvent(CoreEvent.click(10, 10, 0));
            assertEquals(1, sentPackets.size());
            assertEquals("server:doSomething", sentPackets.get(0).payload().getString("ActionName"));
        } finally {
            ClientScreenInteractionManager.setServerActionSender(null);
        }
    }
}