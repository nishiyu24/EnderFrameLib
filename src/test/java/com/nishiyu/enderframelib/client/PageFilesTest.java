package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.nishiyu.enderframelib.resource.McResourceText;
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
        McResourceText.client(disk::get);
        files.opened(() -> disk.get("mymod:a.html"), disk.get("mymod:a.html"));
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
        files.servedByServer();
        disk.put("mymod:a.html", "<p>2</p>");
        assertFalse(files.changes().any());
    }
}
