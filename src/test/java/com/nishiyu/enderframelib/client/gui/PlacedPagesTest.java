package com.nishiyu.enderframelib.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientViews;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.FromServer;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import com.nishiyu.enderframelib.network.PageContent;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.resource.FolderWatch;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageFolder;
import com.nishiyu.enderframelib.resource.PageOrigin;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLImageElement;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.function.Function;
import javax.imageio.ImageIO;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** ゲームのフォルダーに置いたページを、手元のページとして開き、保存した変更を出す（EF11-1）。 */
class PlacedPagesTest {
    private static final String ID = "placed_page", OTHER = "placed_other";
    private static final String PAGE = "<link rel=stylesheet href='style.css'><div id=p>old</div><img id=i src='img/a.png'>";

    @TempDir Path game;
    private FolderWatch watch;
    private int saves;

    @BeforeEach
    void start() throws IOException {
        ClientTemplateManager.clearCache();
        ClientViews.resourcesReloaded(); // 画像の記憶は全てのページで 1 つ。前の試験のフォルダーの画像を忘れる
        PageFolder folder = PageFolder.in(game);
        McResourceText.folder(folder);
        watch = folder.watch();
        save("shop.html", PAGE.getBytes());
        save("style.css", "#p{width:10px}".getBytes());
        save("img/a.png", png(4, 3));
    }

    @AfterEach
    void stop() {
        ClientWebManager.clearSession(ID);
        ClientWebManager.clearSession(OTHER);
        ClientTemplateManager.clearCache();
        McResourceText.folder(null);
        McResourceText.client(null);
    }

    private void save(String path, byte[] bytes) throws IOException {
        Path file = game.resolve("enderframelib/pages").resolve(path);
        Files.createDirectories(file.getParent());
        Files.write(file, bytes);
        Files.setLastModifiedTime(file, FileTime.fromMillis(1_700_000_000_000L + ++saves * 1000L));
    }

    private static byte[] png(int width, int height) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB), "png", out);
        return out.toByteArray();
    }

    private static <T> T read(String session, String element, Function<Element, T> what) {
        SessionContext s = ClientWebManager.getSession(session);
        SessionTesting.step(s);
        SessionTesting.step(s);
        return SessionTesting.read(s, () -> what.apply(s.element(element)));
    }

    private static double width(String session) { return read(session, "p", p -> p.getBoundingClientRect().getWidth()); }

    private static double width() { return width(ID); }

    private static String text() { return read(ID, "p", Element::getTextContent); }

    private static int imageWidth(String session) { return read(session, "i", i -> ((HTMLImageElement) i).getNaturalWidth()); }

    private static void openScreen(String session, String name) { ClientWebManager.initOrBindSession(session, null, ResourceLocation.parse(name), 200, 100, false); }

    private static void openTemplate() { FromServer.send(PageContent.template("pages:shop"), ID, new CompoundTag(), UiPlacement.SCREEN, 200, 100); }

    @Test
    @DisplayName("画面としてもテンプレートとしても開け、相対の名前の CSS と画像が出る。手元のページになる")
    void aPlacedPageOpensWithItsFiles() {
        for (Runnable open : new Runnable[]{() -> openScreen(ID, "pages:shop"), PlacedPagesTest::openTemplate}) {
            open.run();
            assertEquals("old", text());
            assertEquals(10, width());
            assertEquals(4, imageWidth(ID));
            assertEquals(PageOrigin.OWN, ClientWebManager.getSession(ID).origin());
            ClientWebManager.clearSession(ID);
        }
    }

    @Test
    @DisplayName("同じ名前のページがパックにもあれば、置いた方")
    void thePlacedPageWins() {
        McResourceText.client(name -> name.startsWith("pages:") ? new SourcedText("<div id=p>pack</div>", PageOrigin.SERVER, name) : SourcedText.NONE);
        openScreen(ID, "pages:shop");
        assertEquals("old", text());
        ClientWebManager.clearSession(ID);
        openTemplate();
        assertEquals("old", text());
        openScreen(OTHER, "pages:only_in_the_pack");
        assertEquals("pack", read(OTHER, "p", Element::getTextContent));
    }

    @Test
    @DisplayName("別のフォルダーのページに書いた同じ名前の画像は、それぞれのフォルダーのもの")
    void theSameNameInTwoFolders() throws IOException {
        save("admin/users.html", "<img id=i src='img/a.png'>".getBytes());
        save("admin/img/a.png", png(9, 9));
        openScreen(ID, "pages:shop");
        openScreen(OTHER, "pages:admin/users");
        assertEquals(4, imageWidth(ID));
        assertEquals(9, imageWidth(OTHER));
    }

    @Test
    @DisplayName("ツールが時刻を進めているページの変化は、見張りが取らず、ツールが聞いたときに分かる")
    void theWatchLeavesSteeredPagesToTheTool() throws IOException {
        openTemplate();
        width();
        ClientWebManager.getSession(ID).steer();
        PageRefresh.lookOnce(watch, null);
        save("style.css", "#p{width:30px}".getBytes());
        PageRefresh.lookOnce(watch, null);
        assertTrue(PageRefresh.refresh(null));
        assertFalse(PageRefresh.refresh(null), "1 つの変化は 1 度だけ");
    }

    @Test
    @DisplayName("保存すると、HTML・CSS・画像のどれも、開いているページに出る。CSS と画像だけなら、ページはそのまま")
    void aSavedFileIsShown() throws IOException {
        openTemplate();
        width();
        imageWidth(ID);
        Element before = read(ID, "p", p -> p);
        PageRefresh.lookOnce(watch, null);
        save("style.css", "#p{width:30px}".getBytes());
        save("img/a.png", png(8, 6));
        PageRefresh.lookOnce(watch, null);
        assertEquals(30, width());
        assertEquals(8, imageWidth(ID));
        assertSame(before, read(ID, "p", p -> p));

        save("shop.html", PAGE.replace("old", "new").getBytes());
        PageRefresh.lookOnce(watch, null);
        assertEquals("new", text());
    }

    @Test
    @DisplayName("開いた後に作った CSS と画像も出る")
    void aFileMadeLaterIsShown() throws IOException {
        save("late.html", "<link rel=stylesheet href='late.css'><div id=p>x</div><img id=i src='late.png'>".getBytes());
        openScreen(ID, "pages:late");
        assertEquals(0, imageWidth(ID));
        PageRefresh.lookOnce(watch, null);
        save("late.css", "#p{width:50px}".getBytes());
        save("late.png", png(7, 7));
        PageRefresh.lookOnce(watch, null);
        assertEquals(50, width());
        assertEquals(7, imageWidth(ID));
    }

    @Test
    @DisplayName("閉じている間に直したページは、次に開いたときに新しい")
    void aClosedPageIsFreshNextTime() throws IOException {
        openTemplate();
        assertEquals("old", text());
        ClientWebManager.clearSession(ID);
        save("shop.html", PAGE.replace("old", "new").getBytes());
        PageRefresh.lookOnce(watch, null);
        openTemplate();
        assertEquals("new", text());
    }

    @Test
    @DisplayName("ほかのサーバーの pages:… のページに、プレイヤーのフォルダーの同じ名前の CSS と画像を混ぜない")
    void anotherServersPageDoesNotUseTheOwnFolder() {
        FromServer.send(PageContent.html(PAGE, "", "pages:shop.html"), ID, new CompoundTag(), UiPlacement.SCREEN, 200, 100);
        assertEquals(200, width(), 20);
        assertEquals(0, imageWidth(ID));
        FromServer.page(ID, PageContent.html(PAGE + "<i></i>", "#p{width:70px}", "pages:shop.html"), new CompoundTag(), 200, 100);
        assertEquals(70, width());
        openScreen(OTHER, "pages:shop");
        assertEquals(10, width(OTHER), "自分で開いたページは、自分の物");
    }

    @Test
    @DisplayName("MOD のページの相対の名前も、ページのファイルから見る。無ければ、書いてあるままの名前で引く")
    void aPageOfAModHasRelativeNamesToo() {
        McResourceText.client(name -> switch (name) {
            case "mymod:ui/shop.html" -> SourcedText.own("<link rel=stylesheet href='shop.css'><link rel=stylesheet href='theme/plain.css'><div id=p>x</div>", name);
            case "mymod:ui/shop.css" -> SourcedText.own("#p{width:15px}", name);
            case "theme/plain.css" -> SourcedText.own("#p{height:25px}", name);
            default -> SourcedText.NONE;
        });
        openScreen(ID, "mymod:ui/shop.html");
        assertEquals(15, width());
        assertEquals("25.0", read(ID, "p", p -> String.valueOf(p.getBoundingClientRect().getHeight())));
    }
}
