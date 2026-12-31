package com.nishiyu.enderframelib.resource;

import com.nishiyu.enderframelib.EnderFrameLib;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * ゲームのフォルダーに置いたページ（EF11-1）: {@code enderframelib/pages/shop.html} が {@code pages:shop} になる。MOD もパックも要らず、置いたファイルも
 * 保存した変更も、起動し直さずに使える。どのスレッドからでもよい。
 *
 * <p>名前はサーバーやクライアントから届くこともあるので、フォルダーの外は決して読まない: 名前の文字を限り、実際の場所が、フォルダーに名前を続けた
 * ものと同じファイルだけを読む（フォルダーの中のリンクも、大文字と小文字が違う名前も断る）。{@code .} で始まる名前は、エディターなどの物なので見ない。</p>
 */
public final class PageFolder {
    /** このフォルダーのページの名前空間。 */
    public static final String NAMESPACE = "pages";
    /** 1 つのページ・CSS の大きさの上限（間違えて置いた大きなファイルで、メモリを使い切らない）。 */
    static final int MAX_TEXT_BYTES = 8 << 20;
    /** 一覧に出す数と、そのために見るファイルの数と、見張る数。 */
    static final int MOST_LISTED = 2000, MOST_VISITED = 20_000, MOST_WATCHED = 4000;
    private static final int DEPTH = 8;
    /** ページとして開けるファイル。名前の後ろを省いたときは、この順に探す。 */
    private static final List<String> PAGES = List.of(".html", ".htm", ".md");

    /** 何も無いフォルダー（起動の前と、試験）。 */
    static final PageFolder NONE = new PageFolder(null);

    /** ファイルの中身が替わったかの目印。 */
    record Stamp(long bytes, long modified) {
        static final Stamp NONE = new Stamp(-1, -1);
    }

    private final @Nullable Path root;
    /** 読んだ（読もうとした）ファイルと、初めに見たときの目印。錠は自分。 */
    private final Map<String, Stamp> read = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Stamp> eldest) { return size() > MOST_WATCHED; }
    };
    /** 使えない名前だと知らせたファイル。錠は自分。 */
    private final Set<String> told = new HashSet<>();

    PageFolder(@Nullable Path root) { this.root = root; }

    /** ゲームのフォルダー {@code game} の下のもの（まだ無くてよい）。 */
    public static PageFolder in(Path game) { return new PageFolder(game.resolve(EnderFrameLib.MODID).resolve(NAMESPACE)); }

    /** {@code name} が、このフォルダーのファイルの名前か。 */
    public static boolean names(@Nullable String name) { return name != null && name.startsWith(NAMESPACE + ":"); }

    // ------------------------------------------------------------------ 読む

    /** ページか CSS の本文（無ければ {@link SourcedText#NONE}）。{@code pages:shop} のように後ろを省くと、ページを探す。 */
    public SourcedText text(@Nullable String name) {
        String path = pathOf(name);
        if (path == null) return SourcedText.NONE;
        if (path.endsWith(".css") || PAGES.stream().anyMatch(path::endsWith)) return textAt(path);
        for (String ending : PAGES) {
            SourcedText page = textAt(path + ending);
            if (!page.isEmpty()) return page;
        }
        return SourcedText.NONE;
    }

    private SourcedText textAt(String path) {
        byte[] bytes = bytesAt(path, MAX_TEXT_BYTES);
        if (bytes == null) return SourcedText.NONE;
        String text = new String(bytes, StandardCharsets.UTF_8);
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        if (path.endsWith(".md")) text = MarkdownPage.html(text);
        return SourcedText.own(text, NAMESPACE + ":" + path);
    }

    /** 画像などの中身（無い・{@code most} より大きいなら null）。 */
    public byte @Nullable [] bytes(@Nullable String name, int most) {
        String path = pathOf(name);
        return path == null ? null : bytesAt(path, most);
    }

    /** 大きなファイルを順に読む口（無ければ null）。呼び手が閉じる。 */
    public @Nullable InputStream open(@Nullable String name) throws IOException {
        String path = pathOf(name);
        if (path != null) noteRead(path, stamp(path));
        return peek(name);
    }

    /** {@link #open} と同じで、見張らない。名前をほかの人が決めるときに使う（無い名前を並べるだけで、ページのファイルを見張る対象から追い出せてしまう）。 */
    @Nullable InputStream peek(@Nullable String name) throws IOException {
        String path = pathOf(name);
        Path file = path == null ? null : file(path);
        return file == null ? null : Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS);
    }

    /** {@code name} のファイルの、今の目印（無い・使えない名前なら {@link Stamp#NONE}）。 */
    Stamp stampOf(@Nullable String name) {
        String path = pathOf(name);
        return path == null ? Stamp.NONE : stamp(path);
    }

    private byte @Nullable [] bytesAt(String path, int most) {
        Path file = file(path);
        noteRead(path, stamp(file)); // 読む前の目印。読んでいる間に替わったら、見張りが気づく
        if (file == null) return null;
        try (InputStream in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = in.readNBytes(most + 1);
            return bytes.length > most ? null : bytes;
        } catch (IOException e) {
            EnderFrameLib.LOGGER.debug("Could not read {}: {}", file, e.toString()); // 保存の途中。次に見たときに読む
            return null;
        }
    }

    /** 名前の、フォルダーからの道（このフォルダーの名前でない・使えない名前なら null）。 */
    /** ページか CSS {@code name}（{@link SourcedText#at} の形）のファイル。無ければ null。 */
    public @Nullable Path fileOf(@Nullable String name) {
        String path = pathOf(name);
        return path == null ? null : file(path);
    }

    private static @Nullable String pathOf(@Nullable String name) {
        if (!names(name)) return null;
        String path = McResources.sanitizeResourcePath(name.trim().substring(NAMESPACE.length() + 1));
        return path == null || path.startsWith(".") || path.contains("/.") ? null : path;
    }

    /** 道 {@code path} にあるファイル。実際の場所が違えば（リンク・大文字と小文字の違い）null。 */
    private @Nullable Path file(String path) {
        if (root == null) return null;
        try {
            Path folder = root.toRealPath(), wanted = folder.resolve(path), real = wanted.toRealPath();
            return real.toString().equals(wanted.toString()) && Files.isRegularFile(real) ? real : null;
        } catch (IOException | RuntimeException e) {
            return null; // 無い
        }
    }

    // ------------------------------------------------------------------ 一覧

    /** 置いてあるページの ID（後ろを省いたもの。ID 順）。フォルダーが無ければ空。 */
    public List<ResourceLocation> pages() {
        if (root == null || !Files.isDirectory(root)) return List.of();
        Set<ResourceLocation> found = new TreeSet<>();
        try {
            Path folder = root.toRealPath();
            Files.walkFileTree(folder, Set.of(), DEPTH, new SimpleFileVisitor<>() {
                private int left = MOST_VISITED;

                @Override
                public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes is) {
                    boolean leave = !dir.equals(folder) && (is.isOther() || dir.getFileName().toString().startsWith(".")); // Windows のつなぎは、リンクでなく「ほか」
                    return leave ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes is) {
                    ResourceLocation id = is.isRegularFile() ? pageId(folder.relativize(file).toString().replace('\\', '/')) : null;
                    if (id != null) found.add(id);
                    return --left > 0 && found.size() < MOST_LISTED ? FileVisitResult.CONTINUE : FileVisitResult.TERMINATE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) { return FileVisitResult.CONTINUE; }
            });
        } catch (IOException e) {
            EnderFrameLib.LOGGER.warn("[EnderFrameLib] could not list the pages in {}: {}", root, e.toString());
        }
        return List.copyOf(found);
    }

    private @Nullable ResourceLocation pageId(String path) {
        String ending = PAGES.stream().filter(path::endsWith).findFirst().orElse(null);
        if (ending == null || path.startsWith(".") || path.contains("/.")) return null;
        ResourceLocation id = ResourceLocation.tryBuild(NAMESPACE, path.substring(0, path.length() - ending.length()));
        if (id == null) {
            synchronized (told) {
                if (told.size() < MOST_LISTED && told.add(path)) EnderFrameLib.LOGGER.warn(
                        "[EnderFrameLib] {} cannot be opened: use only a-z, 0-9, '_', '-', '.' in the names of pages and folders (logged once)", root.resolve(path));
            }
        }
        return id;
    }

    // ------------------------------------------------------------------ 見張る

    private void noteRead(String path, Stamp stamp) {
        synchronized (read) {
            read.putIfAbsent(path, stamp);
        }
    }

    private static Stamp stamp(@Nullable Path file) {
        if (file == null) return Stamp.NONE;
        try {
            BasicFileAttributes is = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            return new Stamp(is.size(), is.lastModifiedTime().toMillis());
        } catch (IOException e) {
            return Stamp.NONE;
        }
    }

    /** 読んだ（読もうとした）ファイルの道と、初めに見たときの目印のコピー。 */
    Map<String, Stamp> read() {
        synchronized (read) {
            return Map.copyOf(read);
        }
    }

    /** 道 {@code path} の今の目印。 */
    Stamp stamp(String path) { return stamp(file(path)); }

    public FolderWatch watch() { return new FolderWatch(this); }
}
