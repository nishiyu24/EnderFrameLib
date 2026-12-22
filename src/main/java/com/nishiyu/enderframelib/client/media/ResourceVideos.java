package com.nishiyu.enderframelib.client.media;

import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * MOD と資源パックの動画（{@code 名前空間:パス} → {@code assets/<名前空間>/<パス>}。画像の {@code McImages} と同じ名前の形）を、公式の
 * 復号器が読めるローカルのファイルにする（M6f-7H-7B）。公式の復号器が読めるのは {@code http(s)} と {@code file:} だけなので、資源の中身を
 * MOD の置き場所（{@code <ゲームのディレクトリ>/enderframelib/media-cache}）へ書き出し、その {@code file:} を渡す。
 *
 * <p>写しの名前は中身の SHA-256 なので、同じ中身は 1 つの写しを使い回し、資源パックで中身が替われば別の写しになる（書き換え中の写しを
 * 読みかけの再生と取り合わない）。読む大きさは動画の上限（{@link MediaSettings#maxVideoDownloadBytes}）まで。書きかけは一時の名前で書き、
 * 終えてから名前を付ける。頁が指す {@code file:} はここを通らない（{@link OsVideoDecoder} が断る）。</p>
 */
final class ResourceVideos {
    private final Function<String, InputStream> resources;
    private final Supplier<Path> cacheDir;
    private final LongSupplier maxBytes;

    /**
     * @param resources 名前の資源を開く（無ければ null）
     * @param cacheDir  写しを置くディレクトリ（使うたびに読む）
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

    /** 資源の写しのファイル（資源が無い・上限を越える・名前でなければ null）。 */
    Path file(String name) throws IOException {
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
            if (Files.isRegularFile(target) && Files.size(target) == total) return target; // 同じ中身の写しがある
            try {
                Files.move(part, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(part, target);
            } catch (FileAlreadyExistsException e) {
                // 他の再生が同じ中身を先に書いた（Windows は置き換えを断る）
            }
            return target;
        } finally {
            Files.deleteIfExists(part);
        }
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
