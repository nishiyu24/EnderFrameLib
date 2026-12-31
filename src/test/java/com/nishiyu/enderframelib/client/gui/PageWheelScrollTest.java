package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * 画面（{@link AbstractEnderScreen}）のホイールが、配布のページ（アイテムとブロックのページ）の内側のスクロール領域を回す（M6f-7H-7）。ゲームの中では
 * 窓へ送ったホイールの知らせが素の画面（クリエイティブのインベントリ）にも届かず確かめられないので、画面の口から論理の側までをここで見る。
 */
public class PageWheelScrollTest {
    private static final String SESSION = "page_wheel_scroll_test";

    @AfterEach
    void tearDown() {
        ClientWebManager.clearSession(SESSION);
    }

    /** Minecraft が窓の大きさを決めて {@code init} を呼ぶのと同じ口を持つ画面。 */
    private static final class Probe extends AbstractEnderScreen {
        Probe() {
            super(Component.literal("wheel"), SESSION, 854, 480);
        }

        @Override
        protected String buildInitialHtml() {
            return null;
        }

        void open(int w, int h) {
            this.width = w;
            this.height = h;
            init();
        }
    }

    @Test
    void theScreensWheelScrollsTheInnerScrollerUnderThePointer() throws Exception {
        String html;
        try (InputStream in = getClass().getResourceAsStream("/data/enderframelib/enderframe_ui/item_block_test.html")) {
            html = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        SessionContext session = ClientWebManager.getOrCreateSession(SESSION);
        session.loadLocalHtml(html, 854, 480);
        Probe screen = new Probe();
        screen.open(533, 300); // 1600×900 の窓・GUI の倍率 3
        SessionTesting.step(session);
        double before = scrollTop(session);

        assertTrue(screen.mouseScrolled(266, 166, 0, -1), "ページの上のホイールを画面が使わない");
        for (int i = 0; i < 30; i++) SessionTesting.step(session); // 1 目盛りは減速して動く（ビューの時刻で進む）

        double after = scrollTop(session);
        assertTrue(after > before, "ホイールで内側のスクロール領域が動かない（前 " + before + "・後 " + after + "）");
    }

    private static double scrollTop(SessionContext session) {
        return SessionTesting.read(session, () -> session.dom().querySelector(".lab-workspace").getScrollTop());
    }
}
