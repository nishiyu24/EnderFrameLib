package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.network.PageContent;
import io.github.bulixengine.web.HTMLInputElement;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** サーバーの HTML のページを、初めから読み直す（開発者モードの F5 と、DevTools のパネル。EF13-12）。 */
class ServerPageAgainTest {
    private static final String ID = "test:page_again", HTML = "<p id=gold>{{gold}}</p><input id=name value=Alex>";

    @AfterEach
    void close() { ClientWebManager.clearSession(ID); }

    private static SessionContext session() { return ClientWebManager.getSession(ID); }

    private static void send(int gold) {
        CompoundTag values = new CompoundTag();
        values.putInt("gold", gold);
        FromServer.page(ID, PageContent.html(HTML, "p{color:red}", null), values, 200, 100);
        for (int i = 0; i < 3; i++) {
            SessionTesting.step(session());
            assertTrue(SessionTesting.read(session(), () -> session().element("gold") != null), "途中で空のページを見せない");
        }
    }

    private static String gold() { return SessionTesting.read(session(), () -> session().element("gold").getTextContent()); }

    private static boolean touched() { return SessionTesting.read(session(), () -> session().element("gold").hasAttribute("data-kept") || !((HTMLInputElement) session().element("name")).getValue().equals("Alex")); }

    @Test
    @DisplayName("サーバーのページも F5 で初めから作り直す。届くまでは前のページのままで、値と CSS は残る")
    void startsAServerPageAgain() {
        ClientWebManager.initOrBindSession(ID, null, null, 200, 100, false);
        send(120);
        session().onLogic(() -> {
            session().element("gold").setAttribute("data-kept", "");
            ((HTMLInputElement) session().element("name")).setValue("typed");
        });
        send(120);
        assertTrue(touched(), "同じページがもう 1 度届いただけなら、打った文字は残る");

        ClientWebManager.initOrBindSession(ID, null, null, 200, 100, true);
        SessionTesting.step(session());
        assertEquals("120", gold(), "届くまでは、前のページのまま");
        send(130);
        assertFalse(touched());
        assertEquals("130", gold());
        assertEquals("rgb(255, 0, 0)", SessionTesting.read(session(), () -> session().dom().getDefaultView().getComputedStyle(session().element("gold")).getPropertyValue("color")));

        session().onLogic(() -> session().element("gold").setAttribute("data-kept", ""));
        send(130);
        assertTrue(touched(), "作り直すのは、頼んだ 1 度だけ");
    }
}
