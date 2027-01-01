package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** ページごとの拡大率（EF14-4）: 段階と、ゲームを終えても残ること。 */
class PageZoomTest {
    private static final String SHOP = "mymod:enderframe_ui/shop.html", HELP = "mymod:enderframe_ui/help.html";

    @TempDir Path folder;

    @AfterEach
    void forget() { PageScripting.use(null); }

    private PageStorage game() {
        PageStorage storage = new PageStorage(folder);
        PageScripting.use(new PageScripting(null, storage));
        return storage;
    }

    private static int zoom(String page) { return PageZoom.of(page, 100); }

    @Test
    void oneNotchIsOneStep() {
        assertEquals(110, PageZoom.moved(100, 1, PageZoom.MOST));
        assertEquals(90, PageZoom.moved(100, -1, PageZoom.MOST));
        assertEquals(150, PageZoom.moved(100, 3, PageZoom.MOST));
        assertEquals(300, PageZoom.moved(250, 9, PageZoom.MOST), "一番大きい値で止まる");
        assertEquals(50, PageZoom.moved(67, -9, PageZoom.MOST), "一番小さい値で止まる");
        assertEquals(100, PageZoom.moved(100, 1, 100), "大きさの決まったページは、元より大きくならない");
        assertEquals(90, PageZoom.moved(100, -1, 100));
    }

    @Test
    void theZoomStaysForTheNextGame() {
        PageStorage game = game();
        PageZoom.keep(SHOP, 125);
        assertEquals(125, zoom(SHOP));
        assertEquals(100, zoom(HELP), "ほかのページは変わらない");
        assertEquals(100, zoom(null));
        game.write();

        PageStorage next = game();
        assertEquals(125, zoom(SHOP), "次のゲーム");
        PageZoom.keep(SHOP, PageZoom.NONE);
        next.write();
        game();
        assertEquals(100, zoom(SHOP), "元に戻したもの");
    }

    /** ページのスクリプトからは、どの名前のページでも届かない。 */
    @Test
    void noPageReachesTheZooms() {
        PageStorage game = game();
        PageZoom.keep(SHOP, 125);
        for (String at : new String[] {"~zoom:enderframe_ui/a.html", "zoom:enderframe_ui/a.html"}) {
            assertEquals(List.of(), game.of(at).keys(), at);
            game.of(at).clear();
        }
        assertEquals(125, zoom(SHOP));
    }

    @Test
    void withoutAPlaceToKeepItTheScreenKeepsItItself() {
        assertFalse(PageZoom.keep(SHOP, 125));
        assertEquals(80, PageZoom.of(SHOP, 80));
        game();
        assertFalse(PageZoom.keep(null, 125));
        assertTrue(PageZoom.keep(SHOP, 125));
        assertEquals(125, PageZoom.of(SHOP, 80));
    }

    /** 手で書き替えたファイルの、段階に無い値は使わない（0 や大きすぎる値で、ページが見えなくなる）。 */
    @Test
    void aValueThatIsNotAStepIsIgnored() throws Exception {
        for (String bad : new String[] {"0", "-50", "5000", "NaN", "125.0", ""}) {
            Files.writeString(folder.resolve("~zoom.json"), "{\"" + SHOP + "\":\"" + bad + "\"}");
            game();
            assertEquals(100, zoom(SHOP), bad);
        }
    }
}
