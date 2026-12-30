package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.nishiyu.enderframelib.client.media.ImageNames;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.SourcedText;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** 頁の読んだファイルのうち、変わったものを答える（EF6-1）。 */
class PageFilesTest {
    private final Map<String, String> disk = new HashMap<>(Map.of("mymod:a.html", "<p>1</p>", "mymod:a.css", "p{color:red}"));
    private final PageFiles files = new PageFiles();

    @BeforeEach
    void open() {
        McResourceText.client(name -> SourcedText.own(disk.get(name)));
        files.opened(() -> disk.get("mymod:a.html"), SourcedText.own(disk.get("mymod:a.html")));
        files.style("mymod:a.css");
    }

    @AfterEach
    void close() { McResourceText.client(null); }

    @Test
    @DisplayName("1 つの変化は 1 度だけ答える（隠れた画面の頁は、戻るまで読み直さない）")
    void eachChangeIsToldOnce() {
        assertFalse(files.changes().any());
        disk.put("mymod:a.html", "<p>2</p>");
        assertEquals(new PageFiles.Changes(true, Set.of()), files.changes());
        assertFalse(files.changes().any());
        disk.put("mymod:a.css", "p{color:blue}");
        assertEquals(new PageFiles.Changes(false, Set.of("mymod:a.css")), files.changes());
        assertFalse(files.changes().any());
    }

    @Test
    @DisplayName("消えたファイルと、書いている途中の空のファイルは、変わっていないとみなす")
    void anEmptyFileIsNotAChange() {
        disk.put("mymod:a.css", "");
        disk.remove("mymod:a.html");
        assertFalse(files.changes().any());
        disk.put("mymod:a.css", "p{color:red}");
        disk.put("mymod:a.html", "<p>1</p>");
        assertFalse(files.changes().any());
    }

    @Test
    @DisplayName("サーバーの頁に替わったら、HTML のファイルは見ない")
    void theServerWatchesItsOwnPages() {
        files.servedByServer(null);
        disk.put("mymod:a.html", "<p>2</p>");
        assertFalse(files.changes().any());
    }

    @Test
    @DisplayName("サーバーのフォルダーの画像: ほかのサーバーの頁では、遊ぶ人のフォルダーを見ない。このゲームの中のサーバーなら、同じフォルダーなので見る")
    void imagesOfTheServersFolder() {
        for (boolean here : new boolean[]{false, true}) {
            PageFiles page = new PageFiles(() -> here);
            page.servedByServer("pages:admin/users.html");
            ImageNames names = page.images("shop");
            assertEquals(here ? "pages:admin/a.png" : null, names.here("a.png"));
            assertEquals(here ? "pages:b.png" : null, names.here("pages:b.png"));
            assertEquals("mymod:a.png", names.here("mymod:a.png"));
            assertEquals("https://example.com/a.png", names.here("https://example.com/a.png"));
            assertEquals(here ? null : "pages:admin/a.png", names.atServer("a.png"), "ここに無い分は、サーバーに頼む（EF11-5）");
            assertEquals("mymod:a.png", names.atServer("mymod:a.png"), "データパックの物かもしれない");
            assertNull(names.atServer("pages:rules.txt"), "画像だけ");
            page.opened(null, new SourcedText("<p>", com.nishiyu.enderframelib.resource.PageOrigin.OWN, "pages:shop.html"));
            assertEquals("pages:a.png", names.here("a.png"), "遊ぶ人が開いた頁");
            assertNull(names.atServer("mymod:a.png"), "サーバーの頁でなければ、頼まない");
        }
    }
}
