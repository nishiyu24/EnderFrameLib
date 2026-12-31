package com.nishiyu.enderframelib.resource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** サーバーのページが使う画像のファイル（EF11-5）。名前は、つないでいる人が決める。 */
class ServedFilesTest {
    private static final int MOST = 1000;

    @TempDir Path game;
    private Path pages;
    private PageFolder folder;
    private ServedFiles files;
    private final Map<String, byte[]> datapack = new HashMap<>();

    @BeforeEach
    void open() throws IOException {
        pages = Files.createDirectories(game.resolve("enderframelib/pages"));
        folder = PageFolder.in(game);
        files = new ServedFiles(folder, MOST);
    }

    private ServedFiles.Datapacks packs() {
        return file -> datapack.containsKey(file.toString()) ? new ByteArrayInputStream(datapack.get(file.toString())) : null;
    }

    private byte[] read(String name) { return files.read(name, packs()).bytes(); }

    @Test
    @DisplayName("フォルダーと、データパックの enderframe_ui の画像を読む。2 度目は覚えている")
    void imagesOfTheServer() throws IOException {
        Files.createDirectories(pages.resolve("ui"));
        Files.write(pages.resolve("ui/logo.png"), new byte[]{1, 2, 3});
        datapack.put("mypack:enderframe_ui/a.gif", new byte[]{4});
        assertNull(files.known("pages:ui/logo.png"));
        assertArrayEquals(new byte[]{1, 2, 3}, read("pages:ui/logo.png"));
        assertArrayEquals(new byte[]{1, 2, 3}, files.known("pages:ui/logo.png").bytes());
        assertArrayEquals(new byte[]{4}, read("mypack:enderframe_ui/a.gif"));
        assertArrayEquals(new byte[]{4}, read("mypack:a.gif"), "ページと CSS と同じ、短い名前");
    }

    @Test
    @DisplayName("画像でない名前・フォルダーの外・データパックのほかのファイル・大きすぎる物は渡さない")
    void nothingElseIsGiven() throws IOException {
        Files.write(game.resolve("secret.png"), new byte[]{9});
        Files.write(pages.resolve("shop.html"), new byte[]{9});
        Files.write(pages.resolve("big.png"), new byte[MOST + 1]);
        Files.write(pages.resolve("fits.png"), new byte[MOST]);
        datapack.put("mypack:loot_table/a.png", new byte[]{9});
        for (String name : new String[]{"pages:../../secret.png", "pages:shop.html", "pages:big.png", "pages:none.png", "pages:ui/.hidden.png", "mypack:loot_table/a.png",
                "mypack:../loot_table/a.png", "mypack:enderframe_ui/../loot_table/a.png", "no colon.png", ":a.png", "C:\\secret.png"}) {
            assertTrue(files.read(name, packs()).isNone(), name);
        }
        assertEquals(MOST, read("pages:fits.png").length);
    }

    @Test
    @DisplayName("替わった画像と、頼まれた後で出来た画像を 1 度だけ答える。消えた物と空の物は、替わっていないとみなす")
    void changesAreToldOnce() throws IOException {
        Path logo = pages.resolve("logo.png");
        Files.write(logo, new byte[]{1});
        read("pages:logo.png");
        read("pages:later.png");
        assertEquals(Set.of(), files.changed(null));
        Files.write(logo, new byte[]{1, 2});
        Files.write(pages.resolve("later.png"), new byte[]{3});
        assertEquals(Set.of("pages:logo.png", "pages:later.png"), files.changed(null));
        assertEquals(Set.of(), files.changed(null));
        assertArrayEquals(new byte[]{1, 2}, read("pages:logo.png"));
        Files.write(logo, new byte[0]);
        assertEquals(Set.of(), files.changed(null));
        Files.delete(logo);
        assertEquals(Set.of(), files.changed(null));
    }

    @Test
    @DisplayName("データパックの画像は、/reload の後に中身を比べる")
    void datapackImagesAreComparedAfterAReload() {
        datapack.put("mypack:enderframe_ui/a.png", new byte[]{1});
        datapack.put("mypack:enderframe_ui/b.png", new byte[]{1});
        read("mypack:a.png");
        read("mypack:b.png");
        datapack.put("mypack:enderframe_ui/a.png", new byte[]{2});
        assertEquals(Set.of(), files.changed(null));
        assertEquals(Set.of("mypack:a.png"), files.changed(packs()));
    }

    @Test
    @DisplayName("覚える中身の量には上限がある。溢れた画像も、替わったことは知らせる")
    void theMemoryIsBounded() throws IOException {
        files = new ServedFiles(folder, MOST, 2500);
        for (int i = 0; i < 5; i++) {
            Files.write(pages.resolve(i + ".png"), new byte[MOST]);
            read("pages:" + i + ".png");
            assertTrue(files.held() <= 2500, "" + files.held());
        }
        assertNull(files.known("pages:0.png"));
        assertNotNull(files.known("pages:4.png"));
        Files.write(pages.resolve("0.png"), new byte[]{1});
        assertEquals(Set.of("pages:0.png"), files.changed(null));
    }

    @Test
    @DisplayName("無い名前をいくら頼まれても、ページのファイルを見張る対象は減らない")
    void askingDoesNotPushOutThePages() throws IOException {
        Files.writeString(pages.resolve("shop.html"), "<p>1");
        folder.text("pages:shop");
        FolderWatch watch = folder.watch();
        for (int i = 0; i < PageFolder.MOST_WATCHED + 10; i++) read("pages:x" + i + ".png");
        Files.writeString(pages.resolve("shop.html"), "<p>changed");
        assertEquals(Set.of("pages:shop.html"), watch.changed());
    }
}
