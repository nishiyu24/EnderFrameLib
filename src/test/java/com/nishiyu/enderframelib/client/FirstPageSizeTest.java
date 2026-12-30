package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.network.PageContent;
import com.nishiyu.enderframelib.network.UiPlacement;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/** 頁は、初めから映す大きさと細かさで作る。後から変えると、ビューの描画器を丸ごと作り直す（EF3-15）。 */
class FirstPageSizeTest {
    private static final String ID = "first_size:page";

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void close() {
        ClientWebManager.clearSession(ID);
        WebHudRenderer.leaveWorld(); // HUD の一覧にも残さない（同じプロセスの HudListTest が落ちる）
    }

    @TestFactory
    @DisplayName("サーバーの頁を開いても、描画器を作り直さない")
    Stream<DynamicTest> openingAServerPageBuildsItsViewOnce() {
        return Stream.of(UiPlacement.values()).map(placement -> DynamicTest.dynamicTest(placement.name(), () -> {
            close();
            FromServer.send(PageContent.html("<p>a</p>", "", null), ID, new CompoundTag(), placement, 320, 200);
            ClientWebManager.beginFrame();
            SessionContext session = ClientWebManager.getSession(ID);
            if (placement != UiPlacement.HUD) assertEquals("320x200", size(session)); // HUD は窓に合わせる
            assertEquals(0, session.stats().rebuilds());
        }));
    }

    @Test
    @DisplayName("画面は、頁の大きさでセッションを作る")
    void aScreenCreatesItsPageAtItsSize() {
        new AbstractEnderScreen(Component.literal("t"), ID, 320, 200);
        SessionContext session = ClientWebManager.getSession(ID);
        assertEquals("320x200", size(session));
        assertEquals(0, session.stats().rebuilds());
    }

    private static String size(SessionContext session) { return session.view().width() + "x" + session.view().height(); }
}
