package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.FromServer;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import io.github.bulixengine.web.KeyboardEvent;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.lwjgl.glfw.GLFW;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** ページを作る人のキー F5（EF6-1）。F12 は DevTools のキーで、本体だけならページに届く（EF13-7。入れた画面は {@code src/devtoolsTest} の InspectorTest）。 */
class DeveloperKeysTest {
    private static final String ID = "developer_keys";

    @AfterEach
    void clear() {
        EnderFrameBuiltInConfig.CURRENT.developerMode = false;
        ClientWebManager.clearSession(ID);
        ClientTemplateManager.clearCache();
        ClientTemplateManager.clearSources();
    }

    private static String text(String id) {
        SessionContext s = ClientWebManager.getSession(ID);
        SessionTesting.step(s);
        return SessionTesting.read(s, () -> s.element(id).getTextContent());
    }

    @Test
    @DisplayName("プレイヤーの F5 はページに届くだけで、ページを読み直さない。開発者モードでは読み直す。F12 はいつもページに届く")
    void onlyADeveloperReadsThePageAgain() {
        AtomicInteger read = new AtomicInteger();
        AbstractEnderScreen screen = new AbstractEnderScreen(Component.literal("x"), ID, 200, 100) {
            @Override protected String buildInitialHtml() { return "<p id=p>page</p>"; }

            @Override protected void registerWebActions() { read.incrementAndGet(); }
        };
        screen.support().load(false);
        SessionContext s = ClientWebManager.getSession(ID);
        SessionTesting.step(s);
        s.post(() -> s.element("p").setTextContent("changed by Java"));
        List<String> keys = new ArrayList<>();
        s.post(() -> s.dom().addEventListener("keydown", e -> keys.add(((KeyboardEvent) e).getKey())));

        screen.support().keyPressed(GLFW.GLFW_KEY_F5, 0, 0);
        screen.support().keyPressed(GLFW.GLFW_KEY_F12, 0, 0);
        assertEquals("changed by Java", text("p"));
        assertEquals(1, read.get());

        EnderFrameBuiltInConfig.CURRENT.developerMode = true;
        screen.support().keyPressed(GLFW.GLFW_KEY_F12, 0, 0);
        assertTrue(screen.support().keyPressed(GLFW.GLFW_KEY_F5, 0, 0));
        assertEquals(List.of("F5", "F12", "F12"), keys);
        assertEquals("page", text("p"));
        assertEquals(2, read.get(), "画面が、操作とリスナーをつなぎ直す");
    }

    /** 以前は、サーバーが開いたテンプレートの画面では、F5 が何もしなかった。 */
    @Test
    @DisplayName("サーバーが開いたテンプレートも、F5 でファイルから読み直し、サーバーの値を当て直す")
    void f5ReadsATemplateTheServerOpened() {
        AtomicReference<String> file = new AtomicReference<>("<p id=p>old</p>");
        ClientTemplateManager.clearCache();
        ClientTemplateManager.addSource(id -> id.equals("mymod:enderframe_ui/panel.html") ? com.nishiyu.enderframelib.resource.SourcedText.own(file.get()) : null);
        CompoundTag values = new CompoundTag();
        values.putInt("n", 7);
        FromServer.open("mymod:panel", ID, values);
        UiScreen screen = new UiScreen(ID, 200, 100, null, false);
        screen.support().load(false);
        assertEquals("old", text("p"));

        file.set("<p id=p>new</p><i id=n data-bind=n></i>");
        EnderFrameBuiltInConfig.CURRENT.developerMode = true;
        screen.support().keyPressed(GLFW.GLFW_KEY_F5, 0, 0);
        assertEquals("new", text("p"));
        assertEquals("7", text("n"));
    }
}
