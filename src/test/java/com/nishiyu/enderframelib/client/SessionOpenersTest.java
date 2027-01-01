package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.LoggedLines;
import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.client.gui.EnderScreenDelegate;
import com.nishiyu.enderframelib.client.gui.InvisibleInputScreen;
import com.nishiyu.enderframelib.client.renderer.SurfaceRenderer;
import com.nishiyu.enderframelib.client.renderer.HudList;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.network.RequestUiC2SPacket;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.function.Executable;

/** セッションを作るのは「開く」口だけ。閉じたセッションは、触っても空で復活しない（EF8-1・EF2-9）。 */
class SessionOpenersTest {
    private static final String ID = "openers_test:page";

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void close() {
        ClientWebManager.clearSession(ID);
        PageRequests.clear();
        WebHudRenderer.leaveWorld();
    }

    @TestFactory
    @DisplayName("閉じたセッションに触っても、作り直さず、例外にもならない")
    Stream<DynamicTest> touchingAClosedSessionDoesNotReviveIt() {
        SessionContext opened = ClientWebManager.getOrCreateSession(ID);
        EnderScreenDelegate screen = new EnderScreenDelegate(ID);
        AbstractEnderScreen page = new AbstractEnderScreen(Component.literal("t"), ID);
        InvisibleInputScreen typing = new InvisibleInputScreen(ID, null);
        return Stream.of(
                touch("サーバーとの同期の確かめ", () -> ClientScreenInteractionManager.ensureSynced(ID)),
                touch("タイマー", () -> {
                    assertEquals(-1, ClientScheduler.setTimeout(ID, () -> {}, 10));
                    assertEquals(-1, ClientScheduler.setInterval(ID, () -> {}, 10));
                    assertEquals(-1, ClientScheduler.requestAnimationFrame(ID, t -> {}));
                }),
                touch("canvas", () -> page.getCanvas("c").resize(10, 10).fillRect(0, 0, 5, 5, -1).clear()),
                touch("3D の場面", () -> assertNotNull(page.getScene("s"))),
                touch("画面のポインター", () -> {
                    page.support().hover(5, 5);
                    assertFalse(screen.handleMouseClicked(5, 5, 0, null, null));
                    assertFalse(screen.handleMouseDragged(5, 5, null));
                    screen.handleMouseReleased(5, 5, 0);
                    assertFalse(screen.handleMouseScrolled(5, 5, 0, 1));
                    screen.dropFiles(5, 5, List.of());
                }),
                touch("画面のキー", () -> {
                    assertFalse(screen.handleKeyPressed(65, 0, 0, null, null, null, null));
                    assertFalse(screen.handleCharTyped('a', 0, null));
                    assertFalse(screen.handleKeyReleased(65, 0));
                }),
                touch("画面の DOM の補助", () -> {
                    page.setElementText("a", "b");
                    page.setInputValue("a", "b");
                    page.addClass("a", "b");
                    page.unfocusWebInput();
                    assertNull(page.getInputValue("a"));
                    assertNull(page.elementBounds("a"));
                }),
                touch("見えない入力の画面", () -> {
                    typing.charTyped('a', 0);
                    typing.keyReleased(65, 0, 0);
                }));
    }

    private static DynamicTest touch(String name, Executable touch) {
        return DynamicTest.dynamicTest(name, () -> {
            ClientWebManager.clearSession(ID);
            assertDoesNotThrow(touch);
            assertNull(ClientWebManager.getSession(ID));
        });
    }

    @Test
    @DisplayName("ワールドの面を描く側は、ページを頼むだけでセッションを作らない。ID の無い面は頼みもしない（EF2-18）")
    void drawingASurfaceAsksForItsPage() {
        List<String> sent = new ArrayList<>();
        ServerLink.use(p -> sent.add(p.type().id().getPath()));
        try {
            for (int frame = 0; frame < 3; frame++) assertNull(SurfaceRenderer.open(ID));
            assertNull(SurfaceRenderer.open(""));
            assertNull(HudList.open(ID), "頭に着けたアイテムの画面");
            assertNull(ClientWebManager.getSession(ID));
            assertEquals(List.of("request_ui"), sent, "答えを待つ間は送り直さない");
            assertNull(PageRequests.asker(ID), "決まった大きさの無い面");
            FromServer.page(ID, "<p>x</p>", 200, 100);
            assertNotNull(SurfaceRenderer.open(ID));
            assertNotNull(HudList.open(ID), "頭に着けたアイテムの画面");
        } finally {
            ServerLink.use(null);
        }
    }

    @Test
    @DisplayName("1 つのパケットに書けない長さの ID は頼まない（書くと切断される）。知らせるのは、ワールドを離れるまで 1 度だけ（EF1-17）")
    void anIdTooLongToSendIsNotAskedFor() {
        List<CustomPacketPayload> sent = new ArrayList<>();
        ServerLink.use(sent::add);
        String tooLong = "x".repeat(257), longest = "y".repeat(256);
        Runnable tenMinutes = () -> {
            for (int second = 0; second < 600; second++) PageRequests.ask(tooLong, null, second * 1000.0);
        };
        try {
            List<String> logged = LoggedLines.during(tenMinutes);
            assertEquals(List.of(), sent);
            assertEquals(1, logged.size(), () -> "1 度だけ: " + logged);
            PageRequests.clear();
            assertEquals(1, LoggedLines.during(tenMinutes).size(), "次のワールドでは、また知らせる");

            assertNull(HudList.open(tooLong), "頭に着けたアイテムの画面");
            assertNull(SurfaceRenderer.open(longest));
            assertEquals(List.of(new RequestUiC2SPacket(longest)), sent, "書ける長さなら頼む");
        } finally {
            ServerLink.use(null);
        }
    }

    @Test
    @DisplayName("テンプレートが無くて断ったページを、描くたびに頼み直さない")
    void aRefusedPageIsNotAskedForOnEveryFrame() {
        List<String> sent = new ArrayList<>();
        ServerLink.use(p -> sent.add(p.type().id().getPath()));
        try {
            SurfaceRenderer.open(ID);
            FromServer.openSurface("mymod:missing", ID, new CompoundTag(), 200, 100);
            for (int frame = 0; frame < 3; frame++) SurfaceRenderer.open(ID);
            assertEquals(List.of("request_ui", "stop_viewing"), sent);
        } finally {
            ServerLink.use(null);
        }
    }

    @Test
    @DisplayName("閉じた HUD は宛先も外れ、復活しない（EF2-9）")
    void aClosedHudIsForgotten() {
        ClientWebManager.getOrCreateSession(ID);
        HudList.show(ID, HudOptions.DEFAULT);
        assertNotNull(HudList.open(ID));

        ClientWebManager.clearSession(ID);
        assertNull(HudList.open(ID));
        assertNull(ClientWebManager.getSession(ID));
        assertTrue(HudList.shown().isEmpty());
    }
}
