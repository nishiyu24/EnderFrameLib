package com.nishiyu.enderframelib.client.media;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.network.ImageS2CPacket;
import com.nishiyu.enderframelib.network.RequestImageC2SPacket;
import io.github.bulixengine.extension.EncodedImage;
import io.github.bulixengine.extension.HostImage;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import org.jetbrains.annotations.Nullable;

/**
 * つないでいるサーバーのページが使う、サーバーのファイルの画像（EF11-5）。ページが引いた分だけをサーバーに頼み、届いたら、待っていたページに知らせる。全てのページが 1 つを分け合い、
 * サーバーを離れるときに捨てる（次のサーバーの同じ名前の画像と取り違えない。ディスクにも残さない）。どのスレッドからでもよい。
 */
public final class ServerImages {
    /** 強く持つ画像の合計。溢れた分は、使っているページがある間だけ残る。 */
    private static final long LIMIT = 32L << 20;
    /** 一度に取り寄せる枚数。名前はサーバーのページが決める。 */
    static final int MOST_DOWNLOADS = 256;
    /** 1 tick に頼む切れの数。 */
    static final int ASKS_PER_TICK = 8;
    /** 返事を待つ時間と、頼み直す回数。 */
    static final long LOST_MS = 10_000;
    static final int MOST_TRIES = 3;

    /** 取り寄せている 1 枚。 */
    private static final class Download {
        /** この画像を使うページ。頼むときは、今も見ているページを名乗る。 */
        final Set<String> pages = new LinkedHashSet<>();
        /** 返事を待っている切れの初めのバイト → 頼んだ時刻。 */
        final Map<Integer, Long> asked = new LinkedHashMap<>();
        final BitSet got = new BitSet();
        byte @Nullable [] file;
        long version;
        int tries;
        /** 全て届いて、画素にしている。 */
        boolean reading;

        void restart() {
            got.clear();
            asked.clear();
            file = null;
            reading = false;
        }

        int parts() { return file == null ? 1 : (file.length + ImageS2CPacket.PART_BYTES - 1) / ImageS2CPacket.PART_BYTES; }

        /** 次に頼む切れの初めのバイト（全て頼んだなら -1）。 */
        int next() {
            for (int i = got.nextClearBit(0); i < parts(); i = got.nextClearBit(i + 1)) if (!asked.containsKey(i * ImageS2CPacket.PART_BYTES)) return i * ImageS2CPacket.PART_BYTES;
            return -1;
        }
    }

    private final Executor reader;
    private final ImageMemory memory = new ImageMemory(LIMIT);
    /** 頼んだ順。錠は自分。 */
    private final Map<String, Download> downloads = new LinkedHashMap<>();
    private DownloadPace pace = new DownloadPace();

    public ServerImages() { this(WebImages::inBackground); }

    /** @param reader 届いたファイルを画素にする所 */
    ServerImages(Executor reader) { this.reader = reader; }

    /** 画像を引く。まだ無ければ、頼むことにして null を返し、届くか失敗したら {@code onArrival} を呼ぶ。 */
    synchronized @Nullable HostImage load(String name, String page, Runnable onArrival) {
        Download d = downloads.get(name);
        if (d != null) d.pages.add(page);
        else if (downloads.size() >= MOST_DOWNLOADS) return memory.get(name);
        return memory.get(name, onArrival, () -> downloads.computeIfAbsent(name, n -> new Download()).pages.add(page));
    }

    /** 届くのを待っているか、もう届いた。 */
    boolean awaited(String name) { return memory.expected(name); }

    /** 1 tick の分を頼む。 */
    public void tick(long nowMs, Consumer<RequestImageC2SPacket> server) {
        List<RequestImageC2SPacket> asks = new ArrayList<>();
        List<Runnable> waiters = new ArrayList<>();
        synchronized (this) {
            if (downloads.isEmpty()) return;
            int waiting = 0;
            for (Map.Entry<String, Download> e : List.copyOf(downloads.entrySet())) {
                Download d = e.getValue();
                if (d.asked.values().removeIf(at -> nowMs - at > LOST_MS)) {
                    pace.lost();
                    if (++d.tries > MOST_TRIES) waiters.addAll(finish(e.getKey(), d, null));
                }
                waiting += d.asked.size();
            }
            for (Map.Entry<String, Download> e : downloads.entrySet()) {
                Download d = e.getValue();
                for (int from; !d.reading && asks.size() < ASKS_PER_TICK && waiting < pace.window() && (from = d.next()) >= 0; waiting++) {
                    d.asked.put(from, nowMs);
                    asks.add(new RequestImageC2SPacket(d.pages.iterator().next(), e.getKey(), from));
                }
            }
        }
        waiters.forEach(Runnable::run);
        asks.forEach(server);
    }

    /** サーバーから届いた。前に渡された画像が替わったのなら true（呼び手が、ページに引き直させる）。 */
    public boolean received(ImageS2CPacket packet, long nowMs) {
        Collection<Runnable> waiters = List.of();
        synchronized (this) {
            String name = packet.name();
            Download d = downloads.get(name);
            if (packet.isChanged()) {
                if (d != null) d.restart();
                boolean known = memory.has(name);
                memory.forget(Set.of(name));
                return known;
            }
            if (d == null || d.reading) return false; // もう要らない
            if (packet.isNone()) {
                if (!d.asked.containsKey(packet.from())) return false; // 頼み直す前の頼みへの返事
                d.pages.remove(d.pages.iterator().next()); // 名乗ったページを、もう見ていないのかもしれない
                d.restart();
                if (d.pages.isEmpty()) {
                    EnderFrameLib.LOGGER.warn("[EnderFrameLib] the server did not send the image {}: it is missing or too large (see the log of the server)", name);
                    waiters = finish(name, d, null);
                }
            } else if (!take(d, packet, nowMs)) {
                EnderFrameLib.LOGGER.warn("[EnderFrameLib] the server sent a broken image {}", name);
                waiters = finish(name, d, null);
            } else if (d.got.cardinality() == d.parts()) {
                d.reading = true;
                byte[] file = d.file;
                reader.execute(() -> read(name, d, file));
            }
        }
        waiters.forEach(Runnable::run);
        return false;
    }

    /** 1 切れを入れる。形がおかしければ false。 */
    private boolean take(Download d, ImageS2CPacket p, long nowMs) {
        int size = ImageS2CPacket.PART_BYTES;
        if (p.total() < 0 || p.total() > ImageS2CPacket.MAX_IMAGE_BYTES || p.from() < 0 || p.from() % size != 0 || p.from() >= p.total()
                || p.part().length != Math.min(size, p.total() - p.from())) return false;
        Long at = d.asked.remove(p.from());
        if (at != null) pace.answered(nowMs - at);
        d.tries = 0;
        if (d.file == null || d.file.length != p.total() || d.version != p.version()) { // 初めの 1 切れか、途中で替わった
            d.got.clear();
            d.file = new byte[p.total()];
            d.version = p.version();
        }
        System.arraycopy(p.part(), 0, d.file, p.from(), p.part().length);
        d.got.set(p.from() / size);
        return true;
    }

    private void read(String name, Download d, byte[] file) {
        HostImage image = WebImages.isSvgName(name) ? new EncodedImage(file) : ImageFile.read(file, WebImages.MAX_PIXELS);
        if (image == null) EnderFrameLib.LOGGER.warn("[EnderFrameLib] {} is not an image that can be shown, or has more than {} pixels", name, WebImages.MAX_PIXELS);
        Collection<Runnable> waiters;
        synchronized (this) {
            if (downloads.get(name) != d || d.file != file) return; // サーバーを離れたか、読んでいる間に替わった
            waiters = finish(name, d, image);
        }
        waiters.forEach(Runnable::run);
    }

    private Collection<Runnable> finish(String name, Download d, @Nullable HostImage image) {
        downloads.remove(name, d);
        return memory.arrived(name, image);
    }

    /** サーバーを離れた。 */
    public synchronized void leaveServer() {
        downloads.keySet().forEach(name -> memory.arrived(name, null));
        downloads.clear();
        memory.clear();
        pace = new DownloadPace();
    }
}
