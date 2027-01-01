package com.nishiyu.enderframelib.client.files;

import com.nishiyu.enderframelib.api.ChosenFile;
import com.nishiyu.enderframelib.api.FileChoice;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 選べるファイルの一覧（EF15-1）。 */
class FileListTest {
    @TempDir Path folder;

    private static List<String> names(FileList.Folder shown) { return shown.entries().stream().map(FileList.Entry::name).toList(); }

    @Test
    @DisplayName("フォルダーが先、名前の順。選べる種類だけで、隠しファイルは出ない")
    void sortedAndFiltered() throws IOException {
        for (String name : new String[] {"b.json", "A.JSON", "c.txt", ".hidden.json", "json"}) Files.writeString(folder.resolve(name), "{}");
        for (String name : new String[] {"Zoo", "art", ".git"}) Files.createDirectory(folder.resolve(name));
        FileList.Folder shown = FileList.of(folder, FileChoice.of(".json"));
        assertEquals(List.of("art", "Zoo", "A.JSON", "b.json"), names(shown));
        assertEquals(folder.getParent(), shown.parent());
        assertEquals(List.of("art", "Zoo", "A.JSON", "b.json", "c.txt", "json"), names(FileList.of(folder, FileChoice.of())));
    }

    @Test
    @DisplayName("多すぎる中身は、上限で止め、止めたことが分かる")
    void tooMany() throws IOException {
        for (int i = 0; i < FileList.MOST; i++) Files.createFile(folder.resolve("f" + i));
        assertFalse(FileList.of(folder, FileChoice.of()).more());
        Files.createFile(folder.resolve("last"));
        FileList.Folder shown = FileList.of(folder, FileChoice.of());
        assertTrue(shown.more());
        assertEquals(FileList.MOST, shown.entries().size());
    }

    @Test
    @DisplayName("並べた後に大きくなったファイルも、上限を超えては読まない")
    void neverReadsMoreThanAsked() throws IOException {
        Path file = Files.writeString(folder.resolve("a.txt"), "\uFEFF12345");
        ChosenFile read = FileList.read(file, 8);
        assertEquals("a.txt", read.name());
        assertEquals("12345", read.text());
        assertThrows(IOException.class, () -> FileList.read(file, 7));
    }

    @Test
    void sizes() {
        assertEquals("1023 B", FileList.size(1023));
        assertEquals("1 KB", FileList.size(1024));
        assertEquals("1.5 MB", FileList.size(3 << 19));
        assertThrows(IllegalArgumentException.class, () -> FileChoice.of().withMostBytes(0));
        assertThrows(IllegalArgumentException.class, () -> FileChoice.of().withMostBytes(FileChoice.MOST_BYTES + 1));
    }
}
