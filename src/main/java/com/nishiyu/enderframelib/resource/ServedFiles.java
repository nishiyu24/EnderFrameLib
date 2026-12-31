package com.nishiyu.enderframelib.resource;

import com.google.common.hash.Hashing;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.resource.PageFolder.Stamp;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * サーバーのページが使う画像のファイル（EF11-5）: ゲームのフォルダーに置いた物（{@link PageFolder}）と、データパックの {@code enderframe_ui/} の物。読んだ物を
 * 決まった量まで覚え、替わったら答える。名前は、つないでいる人が決める。どのスレッドからでもよい。
 */
public final class ServedFiles {
    /** 中身を覚える量と、名前の数。 */
    static final long MOST_HELD = 32L << 20;
    static final int MOST_NAMES = 4096;
    private static final String FOLDER = "enderframe_ui/";

    /** データパックのファイルの読み方（無ければ null）。 */
    public interface Datapacks {
        @Nullable InputStream open(ResourceLocation file) throws IOException;
    }

    /** 画像の中身と、中身の目印。渡せない物は {@link #NONE}。 */
    public record Image(byte[] bytes, long version) {
        public static final Image NONE = new Image(new byte[0], 0);

        public boolean isNone() { return bytes.length == 0; }
    }

    private static final class Known {
        /** 中身（溢れたら null。もう 1 度読む）。 */
        @Nullable Image image;
        long version;
        Stamp stamp = Stamp.NONE;
    }

    private final PageFolder folder;
    private final int most;
    private final long mostHeld;
    /** 最後に使ったのが古い順。錠は自分。 */
    private final LinkedHashMap<String, Known> known = new LinkedHashMap<>(16, 0.75f, true);
    private long held;

    /** @param most 1 枚の大きさの上限 */
    public ServedFiles(PageFolder folder, int most) { this(folder, most, MOST_HELD); }

    ServedFiles(PageFolder folder, int most, long mostHeld) {
        this.folder = folder;
        this.most = most;
        this.mostHeld = mostHeld;
    }

    /** 覚えている中身（無ければ null。{@link #read} で読む）。 */
    public synchronized @Nullable Image known(String name) {
        Known k = known.get(name);
        return k == null ? null : k.image;
    }

    /** {@code name} を読んで覚える。ファイルを読むので、サーバーのスレッドから呼ばない。 */
    public Image read(String name, Datapacks packs) {
        Stamp before = folder.stampOf(name); // 読む前の目印。読んでいる間に替わったら、次に見たときに気づく
        Image image = load(name, packs);
        remember(name, image, before);
        return image;
    }

    private Image load(String name, Datapacks packs) {
        if (!PageNames.isImage(name)) return Image.NONE;
        try (InputStream in = PageFolder.names(name) ? folder.peek(name) : fromDatapack(name, packs)) {
            byte[] bytes = in == null ? new byte[0] : in.readNBytes(most + 1);
            if (bytes.length > most) {
                EnderFrameLib.LOGGER.warn("[EnderFrameLib] the image {} is not sent to players: it is larger than {} KB", name, most >> 10);
                return Image.NONE;
            }
            return bytes.length == 0 ? Image.NONE : new Image(bytes, Hashing.murmur3_128().hashBytes(bytes).asLong());
        } catch (IOException | RuntimeException e) {
            EnderFrameLib.LOGGER.debug("Could not read {}: {}", name, e.toString()); // 保存の途中か、データパックが替わった
            return Image.NONE;
        }
    }

    /** {@code ns:logo.png} も {@code ns:enderframe_ui/logo.png} も同じファイル（ページと CSS の名前と同じ）。ほかのデータパックのファイルは渡さない。 */
    private static @Nullable InputStream fromDatapack(String name, Datapacks packs) throws IOException {
        ResourceLocation id = ResourceLocation.tryParse(name);
        if (id == null || McResources.sanitizeResourcePath(id.getPath()) == null) return null;
        return packs.open(id.getPath().startsWith(FOLDER) ? id : ResourceLocation.fromNamespaceAndPath(id.getNamespace(), FOLDER + id.getPath()));
    }

    private synchronized void remember(String name, Image image, Stamp stamp) {
        Known k = known.computeIfAbsent(name, n -> new Known());
        held += image.bytes().length - (k.image == null ? 0 : k.image.bytes().length);
        k.image = image;
        k.version = image.version();
        k.stamp = stamp;
        for (var it = known.values().iterator(); it.hasNext() && (held > mostHeld || known.size() > MOST_NAMES); ) {
            Known oldest = it.next();
            if (oldest == k) break;
            if (oldest.image != null) held -= oldest.image.bytes().length;
            oldest.image = null; // 目印は残す（渡した人に、替わったことを知らせる）
            if (known.size() > MOST_NAMES) it.remove();
        }
    }

    private synchronized void forget(String name) {
        Known k = known.remove(name);
        if (k != null && k.image != null) held -= k.image.bytes().length;
    }

    /** まだ何も渡していない。 */
    public synchronized boolean isEmpty() { return known.isEmpty(); }

    /**
     * 前に読んでから替わったか、新しく出来た画像の名前。覚えた中身は捨てる。消えた物と空の物（書いている途中）は、替わっていないとみなす。ファイルを読むので、
     * サーバーのスレッドから呼ばない。
     *
     * @param packs データパックの画像も見るなら、その読み方（読んで比べるので、{@code /reload} の後だけ）
     */
    public Set<String> changed(@Nullable Datapacks packs) {
        Map<String, Known> all;
        synchronized (this) {
            all = Map.copyOf(known);
        }
        Set<String> changed = new HashSet<>();
        all.forEach((name, k) -> {
            if (PageFolder.names(name)) {
                Stamp now = folder.stampOf(name);
                if (now.bytes() > 0 && !now.equals(k.stamp)) changed.add(name);
            } else if (packs != null) {
                Image now = load(name, packs);
                if (!now.isNone() && now.version() != k.version) changed.add(name);
            }
        });
        for (String name : List.copyOf(changed)) forget(name);
        return changed;
    }

    /** 全て忘れる。 */
    public synchronized void clear() {
        known.clear();
        held = 0;
    }

    synchronized long held() { return held; }
}
