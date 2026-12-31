package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.network.PageContent;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageFolder;
import com.nishiyu.enderframelib.resource.SourcedText;
import com.nishiyu.enderframelib.server.state.SentPackets;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** サーバーのゲームのフォルダーに置いたページを、サーバーのページとして配る（EF11-1）。 */
class PlacedServerPagesTest {
    private static final ResourceLocation SHOP = ResourceLocation.parse("pages:shop");

    @TempDir Path game;
    private final ServerPlayer alice = TestServerPlayerHelper.createMockPlayer("Alice");
    private PageWatch watch;
    private int saves;

    @BeforeEach
    void start() throws IOException {
        EnderFrameServerState.clearAll();
        PageFolder folder = PageFolder.in(game);
        McResourceText.folder(folder);
        watch = new PageWatch(folder.watch(), false);
        save("shop.html", "<link rel=stylesheet href=shop.css><p>old</p>");
        save("shop.css", "p{color:red}");
    }

    @AfterEach
    void stop() {
        McResourceText.folder(null);
        EnderFrameServerState.clearAll();
    }

    private void save(String path, String text) throws IOException {
        Path file = game.resolve("enderframelib/pages").resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
        Files.setLastModifiedTime(file, FileTime.fromMillis(1_700_000_000_000L + ++saves * 1000L));
    }

    private List<PageContent> sent(SentPackets sent) {
        List<PageContent> pages = sent.pagesTo(alice).stream().map(p -> p.page()).toList();
        sent.clear();
        return pages;
    }

    @Test
    @DisplayName("ページと、相対の名前の CSS と、ページの名前を送る。保存したら、見ている人へ 1 度だけ送り直す")
    void aPlacedPageIsServedAndFollowsTheFile() throws IOException {
        UIStateImpl state = UiOpener.loadUi("board", SHOP, 320, 200);
        SentPackets sent = SentPackets.of(state);
        state.show(alice, UiPlacement.SURFACE);
        state.flush();
        assertEquals(List.of(PageContent.html("<link rel=stylesheet href=shop.css><p>old</p>", "p{color:red}\n", "pages:shop.html")), sent(sent));

        watch.lookAtFolder();
        UIStateManager.tickAll();
        assertEquals(List.of(), sent(sent), "何も変わっていない");

        save("shop.css", "p{color:blue}");
        watch.lookAtFolder();
        watch.lookAtFolder();
        UIStateManager.tickAll();
        assertEquals(List.of("p{color:blue}\n"), sent(sent).stream().map(PageContent::css).toList());

        save("shop.html", "<p>new</p>");
        watch.lookAtFolder();
        UIStateManager.tickAll();
        assertEquals(List.of("<p>new</p>"), sent(sent).stream().map(PageContent::html).toList());
    }

    @Test
    @DisplayName("開発のツールは、サーバーの見張りの回を待たずに見られる。後から見張りが同じ変化を見つけても、送り直さない")
    void toolsDoNotWaitForTheWatch() throws IOException {
        UIStateImpl state = UiOpener.loadUi("board", SHOP, 320, 200);
        SentPackets sent = SentPackets.of(state);
        state.show(alice, UiPlacement.SURFACE);
        state.flush();
        sent.clear();
        PageWatch tools = PageWatch.open();
        assertFalse(tools.lookAtFolder());
        save("shop.html", "<p>new</p>");
        assertTrue(tools.lookAtFolder());
        UIStateManager.tickAll();
        assertEquals(List.of("<p>new</p>"), sent(sent).stream().map(PageContent::html).toList());
        assertTrue(watch.lookAtFolder());
        UIStateManager.tickAll();
        assertEquals(List.of(), sent(sent));
    }

    @Test
    @DisplayName("コマンドの候補と、選べるサイトに出る。同じ名前のデータパックのページより先。後から置いたページも、すぐ開ける")
    void placedPagesAreListed() throws IOException {
        EnderFrameDataPackManager.load(Map.of(SHOP, SourcedText.own("<p>datapack</p>"), ResourceLocation.parse("mymod:map"), SourcedText.own("<p>map</p>")));
        assertEquals("[mymod:map, pages:shop]", EnderFrameDataPackManager.getAvailableShortIds().stream().sorted().toList().toString());
        assertTrue(EnderFrameDataPackManager.getHtml(SHOP).contains("old"));
        assertNull(UiOpener.loadUi("later", ResourceLocation.parse("pages:admin/users"), 0, 0));
        save("admin/users.html", "<p>users</p>");
        assertEquals("<p>users</p>", UiOpener.serverPage(ResourceLocation.parse("pages:admin/users")).text());
    }

    @Test
    @DisplayName("消えたページを見ている人には、今のページを見せ続ける")
    void aDeletedPageStays() throws IOException {
        UIStateImpl state = UiOpener.loadUi("board", SHOP, 320, 200);
        SentPackets sent = SentPackets.of(state);
        state.show(alice, UiPlacement.SURFACE);
        state.flush();
        sent.clear();
        Files.delete(game.resolve("enderframelib/pages/shop.html"));
        save("shop.css", "p{color:blue}");
        watch.lookAtFolder();
        UIStateManager.tickAll();
        assertEquals(List.of(), sent(sent));
    }
}
