package com.nishiyu.enderframelib.resource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** ゲームのフォルダーに置いたページ（EF11-1）。 */
class PageFolderTest {
    @TempDir Path game;
    private Path root;
    private PageFolder pages;
    private int saves;

    @BeforeEach
    void start() {
        root = game.resolve("enderframelib/pages");
        pages = PageFolder.in(game);
    }

    private void save(String path, String text) throws IOException { save(root.resolve(path), text); }

    /** 続けて保存しても、時刻が同じにならないようにする。 */
    private void save(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
        Files.setLastModifiedTime(file, FileTime.fromMillis(1_700_000_000_000L + ++saves * 1000L));
    }

    private String text(String name) { return pages.text(name).text(); }

    @Test
    @DisplayName("置いたファイルは、起動し直さずに見つかる。後ろを省くと html・htm・md の順に探す。手元のページになる")
    void aFileIsFoundAsSoonAsItIsThere() throws IOException {
        assertEquals(SourcedText.NONE, pages.text("pages:shop"));
        save("shop.html", "<p>shop</p>");
        assertEquals(new SourcedText("<p>shop</p>", PageOrigin.OWN, "pages:shop.html"), pages.text("pages:shop"));
        assertEquals("<p>shop</p>", text("pages:shop.html"));
        save("admin/users.htm", "<p>users</p>");
        assertEquals("pages:admin/users.htm", pages.text("pages:admin/users").at());
        save("v1.2.md", "# notes");
        assertTrue(text("pages:v1.2").contains("notes</h1>"));
        save("style.css", "p{}");
        assertEquals("p{}", text("pages:style.css"));
        save("img/a.png", "png");
        assertArrayEquals("png".getBytes(StandardCharsets.UTF_8), pages.bytes("pages:img/a.png", 3));
        assertNull(pages.bytes("pages:img/a.png", 2), "上限を超える");
        assertEquals(SourcedText.NONE, pages.text("mymod:shop"), "ほかの名前空間は見ない");
    }

    @Test
    @DisplayName("メモ帳が付ける印（BOM）は、本文に入れない")
    void theByteOrderMarkIsDropped() throws IOException {
        save("shop.html", "\uFEFF<p>店</p>");
        assertEquals("<p>店</p>", text("pages:shop"));
    }

    @Test
    @DisplayName("フォルダーの外へ出る名前・. で始まる名前・大きすぎるページは読まない")
    void nothingOutsideIsRead() throws IOException {
        save(game.resolve("enderframelib/secret.html"), "secret");
        save(game.resolve("options.html"), "secret");
        save("a/b.html", "b");
        save(".git/config.html", "hidden");
        for (String name : List.of("pages:../secret.html", "pages:a/../../secret.html", "pages:..\\secret.html", "pages:a\\..\\..\\secret.html", "pages:/../secret.html",
                "pages:" + game.resolve("options.html"), "pages:/" + game.resolve("options.html"), "pages:%2e%2e/secret.html", "pages:.git/config.html", "pages:a/./b.html",
                "pages:a//b.html", "pages:", "pages:/", "pages:b.html::$DATA", "pages:nul", "pages:a")) {
            assertEquals(SourcedText.NONE, pages.text(name), name);
            assertNull(pages.bytes(name, 100), name);
            assertNull(pages.open(name), name);
        }
        Files.write(root.resolve("big.html"), new byte[PageFolder.MAX_TEXT_BYTES + 1]);
        assertEquals(SourcedText.NONE, pages.text("pages:big"));
    }

    /** Windows では、権限の要らないフォルダーのつなぎ（ジャンクション）。 */
    private static void link(Path from, Path to) throws Exception {
        if (File.separatorChar == '/') Files.createSymbolicLink(from, to);
        else assertEquals(0, new ProcessBuilder("cmd", "/c", "mklink", "/J", from.toString(), to.toString()).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD).start().waitFor());
    }

    @Test
    @DisplayName("フォルダーの中のリンクの先は、読まず、一覧にも出さない。フォルダーそのものがリンクなら使える")
    void linksInsideAreRefused() throws Exception {
        save(game.resolve("private/diary.html"), "secret");
        save("shop.html", "shop");
        link(root.resolve("way"), game.resolve("private"));
        assertEquals(SourcedText.NONE, pages.text("pages:way/diary"));
        assertNull(pages.bytes("pages:way/diary.html", 100));
        assertEquals("[pages:shop]", pages.pages().toString());

        Path other = Files.createDirectories(game.resolve("other/enderframelib"));
        link(other.resolve("pages"), root);
        assertEquals("shop", PageFolder.in(game.resolve("other")).text("pages:shop").text());
    }

    @Test
    @DisplayName("大文字と小文字が違う名前では読まない（Windows で動いたページが、Linux のサーバーで消えない）")
    void lettersMustMatch() throws IOException {
        save("Shop.html", "shop");
        assertEquals(SourcedText.NONE, pages.text("pages:shop"));
    }

    @Test
    @DisplayName("一覧は、開けるページの ID だけ。フォルダーが無ければ空")
    void theListHasWhatCanBeOpened() throws IOException {
        assertEquals(List.of(), pages.pages());
        for (String file : List.of("shop.html", "shop.md", "admin/users.htm", "Shop List.html", "style.css", "a.png", ".old/x.html", "admin/.x.html")) save(file, "x");
        assertEquals("[pages:admin/users, pages:shop]", pages.pages().toString());
    }

    @Test
    @DisplayName("見張り: 何も読んでいなければ見る物が無い。1 つの変化は 1 度だけで、見張る側ごとに答える")
    void eachWatchTellsAChangeOnce() throws IOException {
        FolderWatch client = pages.watch(), server = pages.watch();
        save("shop.html", "1");
        assertTrue(client.idle(), "まだ誰も読んでいない");
        assertEquals(Set.of(), client.changed());

        text("pages:shop");
        assertFalse(client.idle());
        assertEquals(Set.of(), client.changed());
        save("shop.html", "2");
        text("pages:shop"); // 別のページが先に新しい方を読んでも、古い方を出しているページへ知らせる
        assertEquals(Set.of("pages:shop.html"), client.changed());
        assertEquals(Set.of(), client.changed());
        assertEquals(Set.of("pages:shop.html"), server.changed());
        save("other.html", "1");
        assertEquals(Set.of(), client.changed(), "読んでいないファイル");
    }

    @Test
    @DisplayName("見張り: 後から出来たファイルは変化。消えたものと、書いている途中の空のものは違う")
    void aNewFileIsAChangeAndAMissingOneIsNot() throws IOException {
        FolderWatch watch = pages.watch();
        pages.bytes("pages:a.png", 100);
        text("pages:style.css");
        assertEquals(Set.of(), watch.changed());
        save("a.png", "png");
        assertEquals(Set.of("pages:a.png"), watch.changed());
        save("style.css", "");
        assertEquals(Set.of(), watch.changed());
        save("style.css", "p{}");
        assertEquals(Set.of("pages:style.css"), watch.changed());
        Files.delete(root.resolve("a.png"));
        assertEquals(Set.of(), watch.changed());
    }

    @Test
    @DisplayName("見張る数には上限がある")
    void theWatchIsBounded() {
        for (int i = 0; i < PageFolder.MOST_WATCHED + 100; i++) pages.bytes("pages:missing" + i + ".png", 1);
        assertEquals(PageFolder.MOST_WATCHED, pages.read().size());
    }
}
