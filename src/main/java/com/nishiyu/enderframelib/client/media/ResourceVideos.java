package com.nishiyu.enderframelib.client.media;

import com.nishiyu.enderframelib.resource.McResourceText;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * MOD と資源パックの動画（{@code 名前空間:パス} → {@code assets/<名前空間>/<パス>}。画像の {@code McImages} と同じ名前の形）を、公式の
 * 復号器が読めるローカルのファイルにする（M6f-7H-7B）。公式の復号器が読めるのは {@code http(s)} と {@code file:} だけなので、資源の中身を
 * MOD の置き場所（{@code <ゲームのディレクトリ>/enderframelib/media-cache}）へ書き出し、その {@code file:} を渡す。
 *
 * <p>コピーの名前は中身の SHA-256 なので、同じ中身は 1 つのコピーを使い回し、資源パックで中身が替われば別のコピーになる（書き換え中のコピーを
 * 読みかけの再生と取り合わない）。読む大きさは動画の上限（{@link MediaSettings#maxVideoDownloadBytes}）まで。書きかけは一時の名前で書き、
 * 終えてから名前を付ける。名前とコピーの対応は資源を読み直すまで覚え、2 回目からは何も読み書きしない（EF4-3）。ページが指す {@code file:} はここを通らない（{@link OsVideoDecoder} が断る）。</p>
 */
final class ResourceVideos {
    private final Function<String, InputStream> resources;
    private final Supplier<Path> cacheDir;
    private final LongSupplier maxBytes;

    /** 使わなかったコピーを残す時間と、残す合計のバイト数。書きかけは、書いている途中のものでないと分かるまで待つ。 */
    static final long KEEP_MS = 30L * 24 * 60 * 60 * 1000, KEEP_PART_MS = 24L * 60 * 60 * 1000, KEEP_BYTES = 1L << 30;
    /** この MOD が付けた名前（ほかの名前のファイルには触らない）。 */
    private static final Pattern COPY = Pattern.compile("[0-9a-f]{32}\\.[a-z0-9]{1,5}"), PART = Pattern.compile("video\\d+\\.part");

    /** コピー 1 つ（{@code usedAt} は最後に使った時刻。ファイルの更新の時刻に書く）。 */
    record Copy(Path file, long bytes, long usedAt) {
        String name() { return file.getFileName().toString(); }
    }

    /** 名前 → コピー。資源を読み直したら入れ物ごと替える（読み直す前にコピーし始めたものが、後から入らない）。 */
    private volatile Map<String, Copy> copies = new ConcurrentHashMap<>();
    /** この起動で開いたコピー（再生中かもしれないので消さない）。錠は this。 */
    private final Set<Path> opened = new HashSet<>();

    /**
     * @param resources 名前の資源を開く（無ければ null）
     * @param cacheDir  コピーを置くディレクトリ（使うたびに読む）
     * @param maxBytes  1 本で読む大きさの上限（使うたびに読む）
     */
    ResourceVideos(Function<String, InputStream> resources, Supplier<Path> cacheDir, LongSupplier maxBytes) {
        this.resources = Objects.requireNonNull(resources, "resources");
        this.cacheDir = Objects.requireNonNull(cacheDir, "cacheDir");
        this.maxBytes = Objects.requireNonNull(maxBytes, "maxBytes");
    }

    /** ゲームの資源（資源パックを含む）を読む既定の形。 */
    static ResourceVideos game() {
        return new ResourceVideos(ResourceVideos::openGameResource,
                () -> MediaSettings.dataDirectory().toPath().resolve("media-cache"), () -> MediaSettings.maxVideoDownloadBytes);
    }

    /** {@code src} が資源の名前（{@code 名前空間:パス}。URL の {@code ://} や {@code file:}・{@code data:} を含まない）か。 */
    static boolean isResourceName(String src) {
        int colon = src.indexOf(':');
        return colon > 0 && !src.contains("://") && ResourceLocation.tryParse(src) != null;
    }

    /** 資源のコピーのファイル（資源が無い・上限を越える・名前でなければ null）。 */
    Path file(String name) throws IOException {
        Map<String, Copy> known = copies;
        Copy before = known.get(name);
        if (before != null && before.bytes <= maxBytes.getAsLong() && intact(before.file, before.bytes)) return before.file;
        InputStream in = resources.apply(name);
        if (in == null) return null;
        Path dir = cacheDir.get();
        Files.createDirectories(dir);
        long limit = maxBytes.getAsLong();
        Path part = Files.createTempFile(dir, "video", ".part");
        try {
            MessageDigest sha = sha256();
            long total = 0;
            try (in; OutputStream out = Files.newOutputStream(part)) {
                byte[] buf = new byte[64 * 1024];
                for (int n; (n = in.read(buf)) > 0; ) {
                    total += n;
                    if (total > limit) return null;
                    sha.update(buf, 0, n);
                    out.write(buf, 0, n);
                }
            }
            Path target = dir.resolve(HexFormat.of().formatHex(sha.digest(), 0, 16) + extension(name));
            synchronized (this) { // 1 つのページの同じ動画は、同時に開かれる。名前を付けるのは初めの 1 つだけ
                if (intact(target, total)) used(target); // 同じ中身のコピーがある
                else try {
                    Files.move(part, target, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(part, target);
                }
                opened.add(target);
            }
            known.put(name, new Copy(target, total, 0));
            return target;
        } finally {
            Files.deleteIfExists(part);
        }
    }

    private static boolean intact(Path file, long bytes) throws IOException { return Files.isRegularFile(file) && Files.size(file) == bytes; }

    private static void used(Path file) {
        try {
            Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis()));
        } catch (IOException ignored) {
            // 時刻を書けなくても再生はできる（早めに消えて、次にコピーし直すだけ）
        }
    }

    /** 資源を読み直した: 同じ名前の中身が替わったかもしれない。 */
    void forget() { copies = new ConcurrentHashMap<>(); }

    /** 使わなくなったコピーを消す（この MOD が付けた名前のものだけ。下のフォルダーは見ない）。 */
    void dropOld(long now) throws IOException {
        Path dir = cacheDir.get();
        if (!Files.isDirectory(dir)) return;
        List<Copy> found = new ArrayList<>();
        try (DirectoryStream<Path> all = Files.newDirectoryStream(dir)) {
            for (Path file : all) {
                String name = file.getFileName().toString();
                if (!COPY.matcher(name).matches() && !PART.matcher(name).matches()) continue;
                try {
                    var is = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    if (is.isRegularFile()) found.add(new Copy(file, is.size(), is.lastModifiedTime().toMillis()));
                } catch (NoSuchFileException ignored) {
                    // 書きかけが、今名前を替えた
                }
            }
        } catch (DirectoryIteratorException e) {
            throw e.getCause();
        }
        for (Copy old : old(found, now)) {
            synchronized (this) {
                if (opened.contains(old.file)) continue;
                try {
                    Files.deleteIfExists(old.file);
                } catch (IOException ignored) {
                    // ほかのプログラムが開いている。次の起動で消す
                }
            }
        }
    }

    /** 消すコピー: 長く使っていないものと、新しい順に足して合計の上限を超えた残り。 */
    static List<Copy> old(List<Copy> found, long now) {
        List<Copy> out = new ArrayList<>();
        long total = 0;
        for (Copy c : found.stream().sorted(Comparator.comparingLong(Copy::usedAt).reversed()).toList()) {
            boolean part = PART.matcher(c.name()).matches();
            if (!part) total += c.bytes;
            if (now - c.usedAt > (part ? KEEP_PART_MS : KEEP_MS) || !part && total > KEEP_BYTES) out.add(c);
        }
        return out;
    }

    /** 名前の拡張子（英数字 1〜5 字。無ければ {@code .bin}。形式は中身の先頭で見分けるので、名前は読み手のためだけ）。 */
    private static String extension(String name) {
        int dot = name.lastIndexOf('.');
        String ext = dot < 0 ? "" : name.substring(dot + 1).toLowerCase(Locale.ROOT);
        return ext.matches("[a-z0-9]{1,5}") ? "." + ext : ".bin";
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static InputStream openGameResource(String name) {
        try {
            InputStream placed = McResourceText.folder().open(name);
            if (placed != null) return placed;
        } catch (IOException e) {
            return null;
        }
        ResourceLocation loc = ResourceLocation.tryParse(name);
        Minecraft mc = Minecraft.getInstance();
        if (loc == null || mc == null) return null;
        var res = mc.getResourceManager().getResource(loc);
        if (res.isEmpty()) return null;
        try {
            return res.get().open();
        } catch (IOException e) {
            return null;
        }
    }
}
