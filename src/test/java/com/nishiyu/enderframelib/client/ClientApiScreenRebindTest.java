package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.boot.EnderFrameClientAPIImpl;
import com.nishiyu.enderframelib.command.NoCommands;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.web.DOMRect;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * クライアント API で開いた画面（{@link EnderFrameClientAPI#open}）に Java でつないだリスナーが、画面の初期化
 * （{@code AbstractEnderScreen#init} が同じ HTML で結び直す）で消えない（ブロックのサンプルをゲームの中で動かして見つけた）。
 */
public class ClientApiScreenRebindTest {
    private static final String ID = "client_api_rebind";
    private static final String HTML = "<body style='margin:0'><button id=b style='width:80px;height:30px'>Go</button></body>";

    @AfterEach
    void tearDown() {
        ClientWebManager.clearSession(ID);
    }

    @Test
    void listenersWiredAfterOpenSurviveTheScreenBindingTheSamePage() {
        EnderFrameClientAPI.setInstance(new EnderFrameClientAPIImpl(NoCommands.none()));
        ClientSession handle = EnderFrameClientAPI.get().open(Ui.html(HTML).size(200, 100).session(ID));
        SessionContext s = ClientWebManager.getSession(ID);
        assertNotNull(s);
        s.requestTick(16, null);
        AtomicInteger clicks = new AtomicInteger();
        handle.post(() -> handle.document().getElementById("b").addEventListener("click", e -> clicks.incrementAndGet()));
        s.requestTick(32, null);

        // 画面の init（AbstractEnderScreen#reloadWebUI）は同じ HTML で結ぶ
        ClientWebManager.initOrBindSession(ID, HTML, null, 200, 100, false);
        s.requestTick(48, null);

        ElementHandle h = s.answer(() -> s.view().elements().handle(s.element("b")), () -> null);
        DOMRect r = s.frame().committed().bounds(h).orElseThrow();
        double x = r.getX() + r.getWidth() / 2, y = r.getY() + r.getHeight() / 2;
        s.input().press(x, y, 0);
        s.input().release(x, y, 0);
        s.requestTick(64, null);
        assertEquals(1, clicks.get(), "open の後につないだリスナーが残る");
    }
}
