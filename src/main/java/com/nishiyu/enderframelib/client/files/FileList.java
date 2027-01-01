package com.nishiyu.enderframelib.client.files;

import com.nishiyu.enderframelib.api.ChosenFile;
import com.nishiyu.enderframelib.api.FileChoice;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** 選べるファイルの一覧。ディスクを読むので、裏のスレッドで呼ぶ。Minecraft には触らない。 */
final class FileList {
    /** 1 つのフォルダーから並べる数の上限（ページの要素の数を抑える）。 */
    static final int MOST = 2000;

    /**
     * 一覧の 1 行。
     *
     * @param bytes ファイルの大きさ（フォルダーなら 0）
     */
    record Entry(Path path, String name, boolean folder, long bytes) {}

    /**
     * 1 つのフォルダーの中身。
     *
     * @param folder  フォルダーの場所
     * @param parent  1 つ上（無ければ null）
     * @param more    {@link #MOST} を超えて、並べていないものがあるか
     */
    record Folder(Path folder, @Nullable Path parent, List<Entry> entries, boolean more) {}

    private FileList() {}

    /** フォルダー {@code folder} の中の、フォルダーと、{@code choice} で選べる種類のファイル。隠しファイルと、調べられないものは並べない。 */
    static Folder of(Path folder, FileChoice choice) throws IOException {
        List<Entry> entries = new ArrayList<>();
        boolean more = false;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path file : files) {
                Entry entry = entry(file, choice);
                if (entry == null) continue;
                more = entries.size() == MOST;
                if (more) break;
                entries.add(entry);
            }
        } catch (java.nio.file.DirectoryIteratorException e) {
            throw e.getCause();
        }
        entries.sort(Comparator.comparing((Entry e) -> !e.folder).thenComparing(e -> e.name.toLowerCase(Locale.ROOT)).thenComparing(Entry::name));
        return new Folder(folder, folder.getParent(), List.copyOf(entries), more);
    }

    private static @Nullable Entry entry(Path file, FileChoice choice) {
        try {
            String name = file.getFileName().toString();
            if (name.startsWith(".") || Files.isHidden(file)) return null;
            if (Files.isDirectory(file)) return new Entry(file, name, true, 0);
            return Files.isRegularFile(file) && choice.allows(name) ? new Entry(file, name, false, Files.size(file)) : null;
        } catch (IOException | SecurityException e) {
            return null;
        }
    }

    /** 初めに行ける所: 家のフォルダーと、その中のよく使うもの、ゲームのフォルダー、ドライブ。 */
    static List<Path> places(Path home, Path game) {
        List<Path> places = new ArrayList<>();
        for (Path each : List.of(home, home.resolve("Desktop"), home.resolve("Documents"), home.resolve("Downloads"), game)) if (Files.isDirectory(each)) places.add(each);
        for (Path root : home.getFileSystem().getRootDirectories()) places.add(root);
        return List.copyOf(places);
    }

    /** ファイルを読む。並べてから大きくなっていても、{@code most} バイトを超えては読まない。 */
    static ChosenFile read(Path file, int most) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            byte[] bytes = in.readNBytes(most + 1);
            if (bytes.length > most) throw new IOException("larger than " + most + " bytes");
            return new ChosenFile(file.getFileName().toString(), bytes);
        }
    }

    static String name(Path place) { return place.getFileName() != null ? place.getFileName().toString() : place.toString(); }

    /** 大きさを、読みやすい文字で。 */
    static String size(long bytes) {
        if (bytes < 1024) return bytes + " B";
        double kib = bytes / 1024.0;
        return kib < 1024 ? String.format(Locale.ROOT, "%.0f KB", kib) : String.format(Locale.ROOT, "%.1f MB", kib / 1024);
    }
}
