package com.nishiyu.enderframelib.server;

import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * セッションを捨てたとき（ブロック画面を消した・壊した）、見ていたプレイヤーへ「空になった」が届くこと。
 * 以前は閲覧者を空にしてから配信していたため誰にも届かず、同じ ID のセッションに別のサイトを読み込んでも
 * クライアントは古い文書を持ち続け、前の画面が映り続けた。
 */
public class WebSessionClearNotifiesViewersTest {

    @Test
    @DisplayName("clear() は、捨てる前に見ていたプレイヤーへ空の文書を配信し、その後は閲覧者を持たない")
    void clearBroadcastsToPreviousViewers() {
        List<Set<ServerPlayer>> broadcasts = new ArrayList<>();
        List<Boolean> documentPresent = new ArrayList<>();
        WebSession session = new WebSession("screen_test_0_0_0", s -> {
            broadcasts.add(Set.copyOf(s.viewers()));
            documentPresent.add(s.getDocument() != null);
        });
        session.updateSize(320, 240);
        session.loadHtml("<html><body><p id=\"a\">old site</p></body></html>");

        ServerPlayer alice = TestServerPlayerHelper.createMockPlayer("Alice", UUID.randomUUID());
        session.addViewer(alice);
        broadcasts.clear();
        documentPresent.clear();

        session.clear();

        assertEquals(1, broadcasts.size(), "空になったことを 1 回配信する");
        assertEquals(Set.of(alice), broadcasts.get(0), "捨てる前に見ていたプレイヤーへ届く");
        assertFalse(documentPresent.get(0), "配信するのは空の文書");
        assertFalse(session.hasViewers(), "配信の後は閲覧者を持たない");
        assertNull(session.getDocument());
    }

    @Test
    @DisplayName("誰も見ていないセッションの clear() は何も配信しない")
    void clearWithoutViewersIsSilent() {
        List<Object> broadcasts = new ArrayList<>();
        WebSession session = new WebSession("screen_test_1_0_0", broadcasts::add);
        session.loadHtml("<html><body>x</body></html>");
        broadcasts.clear();
        session.clear();
        assertTrue(broadcasts.isEmpty());
    }
}
