package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** ページのスクリプトが残す値（{@code localStorage}。EF12-3）。 */
class PageStorageTest {
    @TempDir
    Path folder;

    private List<String> files() throws IOException {
        if (!Files.exists(folder.resolve("s"))) return List.of();
        try (Stream<Path> all = Files.walk(folder)) { return all.filter(Files::isRegularFile).map(f -> folder.relativize(f).toString().replace('\\', '/')).sorted().toList(); }
    }

    private PageStorage storage() { return new PageStorage(folder.resolve("s")); }

    @Test
    @DisplayName("同じ MOD のページは分け合い、ほかの MOD のページの値は見えない。ゲームを起こし直しても残る")
    void valuesBelongToTheMod() throws IOException {
        PageStorage storage = storage();
        assertSame(storage.of("a:ui/one.html"), storage.of("a:enderframe_ui/two.html"));
        storage.of("a:ui/one.html").set("名前", "値\n\"1\"");
        storage.of("b:ui/one.html").set("k", "b");
        assertNull(storage.of("b:ui/one.html").get("名前"));
        assertTrue(storage.changed());
        storage.write();
        assertFalse(storage.changed());
        assertEquals(List.of("s/a.json", "s/b.json"), files());
        PageStorage next = storage();
        assertEquals("値\n\"1\"", next.of("a:x.html").get("名前"));
        assertEquals("b", next.of("b:x.html").get("k"));
    }

    @Test
    @DisplayName("変わっていなければ書かず、消したものは残らない")
    void onlyChangesAreWritten() throws IOException {
        PageStorage storage = storage();
        storage.write();
        storage.of("a:x.html").get("k");
        storage.of("a:x.html").remove("k");
        storage.of("a:x.html").clear();
        assertFalse(storage.changed());
        assertEquals(List.of(), files());
        storage.of("a:x.html").set("k", "1");
        storage.of("a:x.html").set("l", "2");
        storage.write();
        storage.of("a:x.html").set("k", "1");
        assertFalse(storage.changed());
        storage.of("a:x.html").remove("k");
        storage.write();
        assertEquals(List.of("l"), storage().of("a:x.html").keys());
    }

    @Test
    @DisplayName("1 つの MOD が残せる量には上限があり、消せばまた残せる")
    void theLimit() {
        KeptValues values = storage().of("a:x.html");
        assertTrue(values.set("big", "x".repeat(KeptValues.LIMIT - 3)));
        assertFalse(values.set("b", ""));
        assertNull(values.get("b"));
        assertTrue(values.set("big", "x"));
        assertTrue(values.set("b", "x".repeat(KeptValues.LIMIT - 5)));
        values.remove("big");
        values.clear();
        assertTrue(values.set("big", "x".repeat(KeptValues.LIMIT - 3)));
    }

    @Test
    @DisplayName("どの MOD のページか分からないページと、フォルダーの外を指す名前は、ファイルに残らない")
    void strangeNames() throws IOException {
        PageStorage storage = storage();
        for (String at : new String[] {null, "", "x.html", "..:x.html", ".:x.html", "a/../../b:x.html", "A:x.html", ":x"}) {
            KeptValues values = storage.of(at);
            assertTrue(values.set("k", "v"));
            assertEquals("v", values.get("k"));
        }
        storage.write();
        assertEquals(List.of(), files());
    }

    @Test
    @DisplayName("壊れたファイルでもページは開き、空から始まる")
    void aBrokenFile() throws IOException {
        Files.createDirectories(folder.resolve("s"));
        for (String broken : List.of("{", "[1]", "", "{\"a\": {}}", "{\"a\": null}")) {
            Files.writeString(folder.resolve("s/a.json"), broken);
            assertEquals(List.of(), storage().of("a:x.html").keys(), broken);
        }
    }
}
