package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.boot.EnderFrameClientInit;
import com.nishiyu.enderframelib.client.SessionTesting;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Node;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** モニターの頁（{@code monitor.html}）は、誰もいない・ほかの人が遊んでいる・本人が別のモニターで遊んでいる、のどれか 1 つの文だけを見せる。 */
class MonitorPageTest {
    private static final String TEMPLATE = "mcworld:monitor_test", ID = "monitor_page_test";

    @AfterEach
    void close() {
        ClientWebManager.clearSession(ID);
        ClientTemplateManager.clearCache();
    }

    /** 今見えている文（上に重なる不透明な板があれば、その文だけ）。 */
    private static List<String> seen(String who, boolean elsewhere) throws Exception {
        ClientTemplateManager.registerTemplate(TEMPLATE, Files.readString(Path.of("src/devTest/resources/assets/mcworld/monitor.html")));
        CompoundTag state = new CompoundTag();
        state.putString("who", who);
        state.putBoolean("playing", !who.isEmpty());
        state.putBoolean("idle", who.isEmpty());
        EnderFrameClientInit.handleOpenUiPacket(TEMPLATE, ID, state);
        var s = ClientWebManager.getSession(ID);
        s.dom().getBody().getClassList().toggle("elsewhere", elsewhere);
        SessionTesting.step(s, 1000);
        List<String> panels = new ArrayList<>();
        for (Node n : s.dom().querySelectorAll(".panel")) if (((Element) n).getBoundingClientRect().getWidth() > 0) panels.add(n.getTextContent().strip());
        return elsewhere ? panels.subList(panels.size() - 1, panels.size()) : panels;
    }

    @Test
    void showsOneMessageAtATime() throws Exception {
        assertEquals(List.of("Minecraft右クリックで遊ぶ"), seen("", false));
        close();
        assertEquals(List.of("Alex が遊んでいます"), seen("Alex", false));
        close();
        assertEquals(List.of("別のモニターで遊んでいます"), seen("", true));
    }
}
