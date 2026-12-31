package com.nishiyu.enderframelib.client.media;

import io.github.bulixengine.extension.EncodedImage;
import io.github.bulixengine.extension.HostImage;
import java.util.function.Function;
import org.jetbrains.annotations.Nullable;

/** 資源パックの画像（{@code 名前空間:パス}）。全てのビューが 1 つを分け合う（EF4-1。以前はビューごとに復号し、同じページを 20 枚置くと 20 組を持った）。 */
public final class PackImages {
    /** 強く持つ画像の合計。溢れても、資源から読み直せる。 */
    private static final long LIMIT = 32L << 20;
    /** エンジンが描ける画像の上限と同じ。 */
    private static final long MAX_PIXELS = 8192L * 8192;

    private final Function<String, byte[]> reader;
    private final ImageMemory memory = new ImageMemory(LIMIT);

    /** @param reader 名前から中身を読む口（無ければ null。例外は「無い」扱い） */
    public PackImages(Function<String, byte[]> reader) {
        this.reader = reader;
    }

    /** @param from 読むことを知らせる先 */
    @Nullable HostImage load(String name, ImageNames from) {
        HostImage known = memory.get(name);
        if (known != null || memory.failed(name)) return known;
        HostImage read = from.reading(name, () -> read(name));
        memory.arrived(name, read);
        HostImage shared = memory.get(name); // 同時に読んだページとも、同じ配列にする
        return shared != null ? shared : read;
    }

    private @Nullable HostImage read(String name) {
        try {
            byte[] file = reader.apply(name);
            if (file == null || file.length == 0) return null;
            if (WebImages.isSvgName(name)) return file.length <= WebImages.MAX_SVG_BYTES ? new EncodedImage(file) : null;
            return ImageFile.read(file, MAX_PIXELS);
        } catch (RuntimeException e) {
            return null; // 名前として読めない・資源が無い
        }
    }

    /** {@code names} のファイルが替わったか、出来た。 */
    public void forget(java.util.Set<String> names) { memory.forget(names); }

    /** 資源パックを読み直した（同じ名前が別の中身になりうる）。 */
    public void forget() {
        memory.clear();
    }
}
