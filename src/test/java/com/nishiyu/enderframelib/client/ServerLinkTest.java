package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.network.RequestUiC2SPacket;
import com.nishiyu.enderframelib.network.SubscribeC2SPacket;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** EnderFrameLib の無いサーバーには何も送らない（EF10-1）。 */
class ServerLinkTest {
    private final List<CustomPacketPayload> sent = new ArrayList<>();

    @AfterEach
    void clean() { ServerLink.leaveWorld(); }

    private boolean deliver(CustomPacketPayload packet, boolean accepts) { return ServerLink.deliver(packet, p -> accepts, sent::add); }

    @Test
    @DisplayName("受ける口があれば送る。無ければ送らず、理由は 1 つの接続で 1 度だけ書く")
    void nothingIsSentWithoutAChannel() {
        RequestUiC2SPacket page = new RequestUiC2SPacket("a");
        assertFalse(deliver(page, true));
        assertEquals(List.of(page), sent);

        assertTrue(deliver(page, false), "理由を書かない");
        assertFalse(deliver(new SubscribeC2SPacket("mymod:stats"), false), "同じ接続で 2 度書いた");
        assertEquals(List.of(page), sent, "口の無い相手へ送った");

        ServerLink.leaveWorld();
        assertTrue(deliver(page, false), "次のサーバーで書かない");
    }

    @Test
    @DisplayName("つないでいなければ、送っても落ちず、サーバーに EnderFrameLib があるとも答えない")
    void withoutAConnectionNothingHappens() {
        ServerLink.send(new RequestUiC2SPacket("a"));
        assertFalse(ServerLink.isOpen());
    }
}
