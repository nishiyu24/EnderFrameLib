package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.nishiyu.enderframelib.client.media.ImageNames;
import com.nishiyu.enderframelib.resource.McResourceText;
import com.nishiyu.enderframelib.resource.PageProblems;
import com.nishiyu.enderframelib.resource.ProblemKind;
import com.nishiyu.enderframelib.resource.PageProblem;
import com.nishiyu.enderframelib.resource.SourcedText;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** ページの読んだファイルのうち、変わったものを答える（EF6-1）。 */
class PageFilesTest {
    private final Map<String, String> disk = new HashMap<>(Map.of("mymod:a.html", "<p>1</p>", "mymod:a.css", "p{color:red}"));
    private final PageProblems problems = new PageProblems();
    private final PageFiles files = new PageFiles(problems, new WorkTimes());

    @BeforeEach
    void open() {
        McResourceText.client(name -> SourcedText.own(disk.get(name)));
        files.opened(() -> disk.get("mymod:a.html"), SourcedText.own(disk.get("mymod:a.html")));
        files.style("mymod:a.css");
    }

    @AfterEach
    void close() { McResourceText.client(null); }

    @Test
    @DisplayName("1 つの変化は 1 度だけ答える（隠れた画面のページは、戻るまで読み直さない）")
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
    @DisplayName("無い CSS はエラーとして残り、ページを読み直すと消える（EF13-2）")
    void aMissingFileIsAProblemOfThePage() {
        assertNull(files.style("gone.css"));
        assertNull(files.style("gone.css"));
        files.images("p").missing("gone.png");
        assertEquals(List.of(new PageProblem(ProblemKind.FILE, "gone.css", "", null, 0, 2), new PageProblem(ProblemKind.IMAGE, "gone.png", "", null, 0, 1)), problems.list());
        disk.put("gone.css", "p{}");
        files.style("gone.css");
        assertEquals(List.of("gone.png"), problems.list().stream().map(PageProblem::subject).toList(), "置いたファイルは、ページを読み直さなくても消える");
        int version = files.version();
        files.opened(() -> disk.get("mymod:a.html"), SourcedText.own(disk.get("mymod:a.html")));
        assertEquals(List.of(), problems.list());
        assertNotEquals(version, files.version());
    }

    @Test
    @DisplayName("値で決まる名前は、値が入る前には探さない（EF15-2）")
    void aNameThatWaitsForAValueIsNotMissing() {
        int version = files.version();
        assertEquals("", files.style("enderframelib:{{theme}}.css"), "null を返すと、エンジンが自分で探し、名前がおかしいとログに書く");
        assertEquals(List.of(), problems.list());
        assertEquals(version, files.version());
    }

    @Test
    @DisplayName("ページが使っているファイルを、名前と今の中身で答える（EF13-2）")
    void theUsedFilesAreReadAgain() {
        disk.put("mymod:a.css", "p{color:blue}");
        assertEquals(List.of("", "mymod:a.css"), files.used().stream().map(PageFiles.Used::written).toList());
        assertEquals(List.of("<p>1</p>", "p{color:blue}"), files.used().stream().map(u -> u.file().text()).toList());
        files.opened(null, SourcedText.unknown("<p>made</p>"));
        assertEquals(List.of("<p>made</p>"), files.used().stream().map(u -> u.file().text()).toList());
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
    @DisplayName("サーバーのページに替わったら、HTML のファイルは見ない")
    void theServerWatchesItsOwnPages() {
        files.servedByServer(null);
        disk.put("mymod:a.html", "<p>2</p>");
        assertFalse(files.changes().any());
    }

    @Test
    @DisplayName("サーバーのフォルダーの画像: ほかのサーバーのページでは、プレイヤーのフォルダーを見ない。このゲームの中のサーバーなら、同じフォルダーなので見る")
    void imagesOfTheServersFolder() {
        for (boolean here : new boolean[]{false, true}) {
            PageFiles page = new PageFiles(problems, new WorkTimes(), () -> here);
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
            assertEquals("pages:a.png", names.here("a.png"), "プレイヤーが開いたページ");
            assertNull(names.atServer("mymod:a.png"), "サーバーのページでなければ、頼まない");
        }
    }

    @Test
    @DisplayName("ファイルに書いていない書き替えは、ページにだけ見せる。書いたら見張りに言わせず、ほかで変わったファイルには負ける（EF13-1）")
    void showsWhatIsNotSavedYet() {
        PageFiles.Used css = files.used().get(1);
        files.rewrite(css, "p{color:blue}");
        assertEquals("p{color:blue}", files.style("mymod:a.css"));
        assertEquals("p{color:blue}", files.used().get(1).file().text());
        assertFalse(files.changes().any(), "ファイルは変わっていない");
        files.rewrite(files.used().get(1), "p{color:red}");
        assertEquals(List.of(), files.rewritten(), "元に戻せば、書き替えていないのと同じ");

        files.rewrite(files.used().get(1), "p{color:lime}");
        PageFiles.Rewritten lime = files.rewritten().getFirst();
        assertEquals(new PageFiles.Rewritten("mymod:a.css", css.file().at(), "p{color:red}", "p{color:lime}"), lime);
        disk.put("mymod:a.css", lime.to());
        files.saved(lime);
        assertFalse(files.changes().any());
        assertEquals("p{color:lime}", files.style("mymod:a.css"));

        files.rewrite(files.used().get(1), "p{color:blue}");
        disk.put("mymod:a.css", "p{color:black}");
        assertEquals(Set.of("mymod:a.css"), files.changes().styles());
        assertEquals("p{color:black}", files.style("mymod:a.css"));
        assertEquals(List.of(), files.rewritten());

        files.rewrite(files.used().getFirst(), "<p>3</p>");
        assertEquals("<p>3</p>", files.used().getFirst().file().text());
        files.opened(() -> disk.get("mymod:a.html"), SourcedText.own(disk.get("mymod:a.html")));
        assertEquals("<p>1</p>", files.used().getFirst().file().text(), "ページを読み直したら、捨てる");
    }

    @Test
    @DisplayName("このゲームの中のサーバーが送った CSS のファイルも、使っているファイルに入る。ほかのサーバーのものは入らない（EF13-1）")
    void knowsTheStylesThatTheServerSent() {
        for (boolean here : new boolean[]{false, true}) {
            PageFiles page = new PageFiles(problems, new WorkTimes(), () -> here);
            page.servedByServer("pages:shop.html");
            assertNull(page.style("shop.css"), "本文は、サーバーがページと一緒に送っている");
            assertEquals(here ? List.of("", "shop.css") : List.of(""), page.used().stream().map(PageFiles.Used::written).toList());
        }
    }
}
