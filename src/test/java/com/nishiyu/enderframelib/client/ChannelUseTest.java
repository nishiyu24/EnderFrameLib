package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nishiyu.enderframelib.network.SubscribeC2SPacket;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 頁がチャンネルを使わなくなったら、購読をやめる（EF2-3）。 */
class ChannelUseTest {
    private static final String ID = "channel_test:a", OTHER = "channel_test:b";
    private static final String PAGE = "<div id='box'><span data-channel='mymod:stats' data-bind='kills'></span>"
            + "<span data-channel='mymod:stats' data-bind='coins'></span></div>";

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private final List<String> sent = new ArrayList<>();
    private Consumer<SubscribeC2SPacket> before;

    @BeforeEach
    void setUp() {
        before = ClientPubSubManager.subscriptionSender;
        ClientPubSubManager.clearAll();
        ClientPubSubManager.subscriptionSender = p -> sent.add((p.isUnsubscribe() ? "-" : "+") + p.channel());
    }

    @AfterEach
    void tearDown() {
        ClientWebManager.clearSession(ID);
        ClientWebManager.clearSession(OTHER);
        ClientPubSubManager.clearAll();
        ClientPubSubManager.subscriptionSender = before;
    }

    private static SessionContext open(String id) {
        ClientWebManager.initOrBindSession(id, PAGE, null, 100, 100, false);
        return ClientWebManager.getSession(id);
    }

    private static void inPage(SessionContext session, String html) throws Exception {
        session.view().post(w -> w.getDocument().getElementById("box").setInnerHTML(html)).get();
    }

    @Test
    @DisplayName("同じチャンネルは 1 度だけ頼み、最後の頁が閉じたらやめて、値の写しも捨てる")
    void theLastPageEndsTheSubscription() {
        open(ID);
        assertEquals(List.of("+mymod:stats"), sent);
        open(OTHER);
        ClientPubSubManager.onReceiveUpdate("mymod:stats", true, Map.of("kills", 3));
        sent.clear();

        ClientWebManager.clearSession(ID);
        ClientPubSubManager.dropUnused();
        assertEquals(List.of(), sent, "別の頁がまだ使っている");
        ClientWebManager.clearSession(OTHER);
        ClientPubSubManager.dropUnused();
        ClientPubSubManager.dropUnused();
        assertEquals(List.of("-mymod:stats"), sent);
        assertEquals(Map.of(), ClientPubSubManager.getChannelData("mymod:stats"));
    }

    @Test
    @DisplayName("結んだ要素が文書から消えたらやめ、また入れば頼み直す")
    void removingTheLastBoundElementEndsTheSubscription() throws Exception {
        SessionContext session = open(ID);
        sent.clear();
        inPage(session, "<span data-channel='mymod:stats' data-bind='coins'></span>");
        ClientPubSubManager.dropUnused();
        assertEquals(List.of(), sent.stream().filter(s -> s.startsWith("-")).toList(), "入れ替えた要素が同じチャンネルを使う");
        inPage(session, "<p>nothing</p>");
        sent.clear();
        ClientPubSubManager.dropUnused();
        assertEquals(List.of("-mymod:stats"), sent);
        inPage(session, "<span data-channel='mymod:stats' data-bind='coins'></span>");
        assertEquals(List.of("-mymod:stats", "+mymod:stats"), sent);
    }
}
