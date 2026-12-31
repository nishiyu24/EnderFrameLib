package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.network.PageContent;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.SourcedText;
import com.nishiyu.enderframelib.server.state.PageText;
import com.nishiyu.enderframelib.server.state.SentPackets;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** {@code /reload} で、開いているページと置いた画面のページも替わる（EF6-1）。 */
class DatapackReloadTest {
    private static final long LATER = 11 * 60 * 1000L;

    private final ServerPlayer alice = TestServerPlayerHelper.createMockPlayer("Alice");
    private final Map<ResourceLocation, SourcedText> files = new HashMap<>();
    /** データパックの外（クライアントの資源・jar）の CSS。 */
    private final Map<String, String> assets = new HashMap<>();

    @BeforeEach
    void start() {
        EnderFrameServerState.clearAll();
        McResourceText.datapack(name -> {
            String text = EnderFrameDataPackManager.getHtml(name);
            return SourcedText.own(text != null ? text : assets.get(name));
        });
        file("mymod:shop", "<link rel=stylesheet href='mymod:shop.css'><p>old</p>");
        file("mymod:shop.css", "p{color:red}");
        file("mymod:map", "<p>map</p>");
        EnderFrameDataPackManager.load(files);
    }

    @AfterEach
    void stop() {
        McResourceText.datapack(null);
        EnderFrameServerState.clearAll();
    }

    private void file(String name, String text) {
        files.put(ResourceLocation.parse(name), SourcedText.own(text));
    }

    /** {@code /reload} と、その次の tick。 */
    private void reload() {
        EnderFrameDataPackManager.load(files);
        EnderFrameServerState.onDatapacksReloaded();
        UIStateManager.tickAll();
    }

    private SentPackets show(String id, String ui) {
        UIStateImpl state = UiOpener.loadUi(id, ResourceLocation.parse(ui), 320, 200);
        SentPackets sent = SentPackets.of(state);
        state.show(alice, UiPlacement.SURFACE);
        state.flush();
        sent.clear();
        return sent;
    }

    @Test
    @DisplayName("変わったページだけを、見ている人へ 1 度だけ送る。値はそのまま")
    void onlyChangedPagesAreSentAgain() {
        SentPackets shop = show("board", "mymod:shop"), map = show("wall", "mymod:map");
        UIStateManager.find("board").set("count", 3);
        UIStateManager.tickAll();
        shop.clear();

        reload();
        assertEquals(0, shop.count() + map.count(), "何も変わっていない");

        file("mymod:shop", "<p>new</p>");
        reload();
        UIStateManager.tickAll();
        assertEquals(1, shop.count());
        assertEquals("<p>new</p>", shop.pagesTo(alice).getFirst().page().html());
        assertEquals(3, shop.pagesTo(alice).getFirst().initialState().getInt("count"));
        assertEquals(UiPlacement.CONTENT, shop.pagesTo(alice).getFirst().placement(), "映っている場所はそのまま");
        assertEquals(0, map.count());
    }

    @Test
    @DisplayName("<link> の先の CSS だけが変わっても送る")
    void aChangedStylesheetIsSentToo() {
        SentPackets shop = show("board", "mymod:shop");
        file("mymod:shop.css", "p{color:blue}");
        reload();
        assertEquals("p{color:blue}\n", shop.pagesTo(alice).getFirst().page().css());
    }

    @Test
    @DisplayName("消えた UI を見ている人には、今のページを見せ続ける。戻れば、また替わる")
    void aDeletedPageStaysForItsViewers() {
        SentPackets map = show("wall", "mymod:map");
        ResourceLocation id = ResourceLocation.parse("mymod:map");
        files.remove(id);
        reload();
        assertEquals(0, map.count());
        assertFalse(UIStateManager.find("wall").isClosed());
        file("mymod:map", "<p>back</p>");
        reload();
        assertEquals(List.of("<p>back</p>"), map.pagesTo(alice).stream().map(p -> p.page().html()).toList());
    }

    @Test
    @DisplayName("見る人がいなくて手放したページは、次に見る人が来たときに新しい方を読む")
    void aSleepingPageIsReadForTheNextViewer() {
        SentPackets map = show("wall", "mymod:map");
        UIStateImpl state = UIStateManager.find("wall");
        state.removeViewer(alice);
        UIStateManager.evictIdlePages(System.currentTimeMillis() + LATER);
        file("mymod:map", "<p>new</p>");
        reload();
        assertEquals(0, map.count());
        state.show(alice, UiPlacement.SURFACE);
        assertEquals(PageContent.html("<p>new</p>", "", null), map.pagesTo(alice).getFirst().page());
    }

    @Test
    @DisplayName("開発の見張り: データパックの外にある CSS の変化にも気づく")
    void theWatchSeesStylesheetsOutsideTheDatapack() {
        assets.put("mymod:css/panel.css", "p{color:red}");
        file("mymod:map", "<link rel=stylesheet href='mymod:css/panel.css'><p>map</p>");
        EnderFrameDataPackManager.load(files);
        show("wall", "mymod:map");
        assertTrue(EnderFrameDataPackManager.isLoaded(files));
        assertFalse(PageText.linksChanged());
        assets.put("mymod:css/panel.css", "p{color:blue}");
        assertTrue(PageText.linksChanged());
    }
}
