package com.nishiyu.enderframelib.client.media;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.network.ImageS2CPacket;
import com.nishiyu.enderframelib.network.RequestImageC2SPacket;
import io.github.bulixengine.extension.EncodedImage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** サーバーの画像を取り寄せる側（EF11-5）。時計と回線を模して、頼む量・待ち・失敗を数で確かめる。 */
class ServerImagesTest {
    private static final int PART = ImageS2CPacket.PART_BYTES;
    private static final String LOGO = "pages:logo.svg";

    /** サーバーと回線: 頼みは {@code latencyMs} の後に着き、返事は回線の速さで順に届く。 */
    private static final class Line {
        final long latencyMs;
        final double bytesPerMs;
        final Map<String, byte[]> files = new HashMap<>();
        final List<RequestImageC2SPacket> asked = new ArrayList<>();
        final ArrayDeque<Map.Entry<Double, ImageS2CPacket>> coming = new ArrayDeque<>();
        final ServerImages images = new ServerImages(Runnable::run);
        double freeAt;
        long now, longestQueue;
        boolean cut;

        Line(long latencyMs, double bytesPerSecond) {
            this.latencyMs = latencyMs;
            this.bytesPerMs = bytesPerSecond / 1000;
        }

        void ask(RequestImageC2SPacket p) {
            asked.add(p);
            if (cut) return;
            byte[] file = p.instanceId().equals("closed") ? null : files.get(p.name());
            ImageS2CPacket answer = file == null ? ImageS2CPacket.none(p.name(), p.from()) : ImageS2CPacket.part(p.name(), file, Arrays.hashCode(file), p.from());
            double arrives = now + latencyMs;
            freeAt = Math.max(freeAt, arrives) + answer.part().length / bytesPerMs;
            longestQueue = Math.max(longestQueue, (long) (freeAt - arrives)); // この後に送られるほかのパケットが、待つ時間
            coming.add(Map.entry(freeAt + latencyMs, answer));
        }

        void tick() {
            now += 50;
            while (!coming.isEmpty() && coming.peek().getKey() <= now) images.received(coming.poll().getValue(), now);
            images.tick(now, this::ask);
        }

        /** 届くまでの時間（ms）。 */
        long untilArrived(String name, long mostMs) {
            for (long start = now; now - start < mostMs; ) {
                tick();
                if (images.load(name, "shop", () -> {}) != null) return now - start;
            }
            throw new AssertionError(name + " が " + mostMs + " ms の間に届かない");
        }
    }

    private static byte[] file(int size) {
        byte[] bytes = new byte[size];
        new Random(size).nextBytes(bytes);
        return bytes;
    }

    private static byte[] shown(Line line, String name) { return assertInstanceOf(EncodedImage.class, line.images.load(name, "shop", () -> {})).data(); }

    @Test
    @DisplayName("ページが引いた画像だけを頼み、切れをつないで、待っていたページに 1 度知らせる。2 度目からは頼まない")
    void anImageArrivesOnce() {
        Line line = new Line(20, 5e6);
        line.files.put(LOGO, file(5 * PART + 123));
        line.files.put("pages:unused.svg", file(10));
        AtomicInteger told = new AtomicInteger();
        assertNull(line.images.load(LOGO, "shop", told::incrementAndGet));
        assertTrue(line.images.awaited(LOGO));
        line.untilArrived(LOGO, 5000);
        assertArrayEquals(line.files.get(LOGO), shown(line, LOGO));
        assertEquals(1, told.get());
        assertEquals(6, line.asked.size());
        for (int i = 0; i < 20; i++) line.tick();
        assertEquals(6, line.asked.size());
    }

    @Test
    @DisplayName("遅い回線（1 Mbps）では一度に頼む量を絞り、ほかのパケットを 0.4 秒より長く待たせない。速い回線（往復 60 ms）では毎秒 1 MB を超える")
    void otherPacketsDoNotWait() {
        Line slow = new Line(40, 125_000);
        slow.files.put(LOGO, file(600_000));
        slow.untilArrived(LOGO, 20_000);
        assertTrue(slow.longestQueue <= 400, "待たせた時間 " + slow.longestQueue + " ms");
        Line fast = new Line(30, 20e6);
        fast.files.put(LOGO, file(ImageS2CPacket.MAX_IMAGE_BYTES));
        long took = fast.untilArrived(LOGO, 20_000);
        assertTrue(took < 2000, "2 MB に " + took + " ms");
    }

    @Test
    @DisplayName("無い画像は、待っていたページに知らせて、すぐには頼み直さない")
    void aMissingImageIsToldAndNotAskedAgain() {
        Line line = new Line(10, 5e6);
        AtomicInteger told = new AtomicInteger();
        line.images.load(LOGO, "shop", told::incrementAndGet);
        for (int i = 0; i < 40; i++) line.tick();
        assertEquals(1, told.get());
        assertFalse(line.images.awaited(LOGO), "待っていると答えると、<img> に error が届かない");
        assertNull(line.images.load(LOGO, "shop", told::incrementAndGet));
        line.tick();
        assertEquals(1, line.asked.size());
    }

    @Test
    @DisplayName("頼むときに名乗ったページが閉じていたら、同じ画像を待つ、ほかのページを名乗って頼み直す")
    void anotherPageAsksWhenTheFirstIsClosed() {
        Line line = new Line(10, 5e6);
        line.files.put(LOGO, file(100));
        line.images.load(LOGO, "closed", () -> {});
        line.images.load(LOGO, "shop", () -> {});
        line.untilArrived(LOGO, 2000);
        assertEquals("closed", line.asked.getFirst().instanceId());
        assertEquals("shop", line.asked.getLast().instanceId());
    }

    @Test
    @DisplayName("返事が来なければ頼み直し、それでも来なければ諦める")
    void lostAnswersAreAskedAgain() {
        Line line = new Line(10, 5e6);
        line.files.put(LOGO, file(100));
        line.cut = true;
        AtomicInteger told = new AtomicInteger();
        line.images.load(LOGO, "shop", told::incrementAndGet);
        line.tick();
        for (; line.now < ServerImages.LOST_MS + 200; ) line.tick();
        assertEquals(2, line.asked.size());
        for (; line.now < (ServerImages.MOST_TRIES + 2) * (ServerImages.LOST_MS + 100); ) line.tick();
        assertEquals(1, told.get());
        assertFalse(line.images.awaited(LOGO));
        assertEquals(1 + ServerImages.MOST_TRIES, line.asked.size());
    }

    @Test
    @DisplayName("途中で替わった画像は、古い分と混ぜずに取り直す。届いた後で替わった知らせが来たら、引き直せる")
    void aChangedImageIsNotMixed() {
        Line line = new Line(10, 5e6);
        byte[] old = file(40 * PART), now = file(40 * PART - 7);
        line.files.put(LOGO, old);
        line.images.load(LOGO, "shop", () -> {});
        for (int i = 0; i < 6; i++) line.tick();
        assertTrue(line.asked.size() > 3 && line.asked.size() < 30, "途中 " + line.asked.size());
        line.files.put(LOGO, now);
        line.untilArrived(LOGO, 5000);
        assertArrayEquals(now, shown(line, LOGO));
        line.files.put(LOGO, old);
        assertTrue(line.images.received(ImageS2CPacket.changed(LOGO), line.now));
        assertFalse(line.images.received(ImageS2CPacket.changed("pages:other.svg"), line.now), "使っていない画像では、ページを描き直さない");
        line.untilArrived(LOGO, 5000);
        assertArrayEquals(old, shown(line, LOGO));
    }

    @Test
    @DisplayName("サーバーを離れたら捨てる。読んでいる途中だった画像も、次のサーバーの同じ名前の画像にならない")
    void nothingIsKeptForTheNextServer() {
        ArrayDeque<Runnable> reading = new ArrayDeque<>();
        ServerImages images = new ServerImages(reading::add);
        images.load(LOGO, "shop", () -> {});
        List<RequestImageC2SPacket> asked = new ArrayList<>();
        images.tick(0, asked::add);
        images.received(ImageS2CPacket.part(LOGO, file(100), 1, 0), 10);
        images.leaveServer();
        reading.forEach(Runnable::run);
        assertNull(images.load(LOGO, "shop", () -> {}));
        images.tick(50, asked::add);
        assertEquals(2, asked.size());
        images.received(ImageS2CPacket.part(LOGO, file(100), 1, 0), 60);
        reading.forEach(Runnable::run);
        assertNotNull(images.load(LOGO, "shop", () -> {}));
    }

    @Test
    @DisplayName("大きすぎる・はみ出す・長さの合わない切れは、場所を取る前に断る。頼んでいない画像は受けない")
    void brokenPartsAreRefused() {
        for (ImageS2CPacket broken : List.of(new ImageS2CPacket(LOGO, Integer.MAX_VALUE, 1, 0, new byte[PART]), new ImageS2CPacket(LOGO, 100, 1, PART, new byte[4]),
                new ImageS2CPacket(LOGO, 100, 1, 0, new byte[99]), new ImageS2CPacket(LOGO, 100, 1, -PART, new byte[100]), new ImageS2CPacket(LOGO, -7, 1, 0, new byte[0]))) {
            ServerImages images = new ServerImages(Runnable::run);
            AtomicInteger told = new AtomicInteger();
            images.received(broken, 0);
            images.load(LOGO, "shop", told::incrementAndGet);
            images.tick(0, p -> {});
            images.received(broken, 10);
            assertEquals(1, told.get(), broken.toString());
            assertNull(images.load(LOGO, "shop", () -> {}));
        }
    }

    @Test
    @DisplayName("ページがどれだけ多くの名前を書いても、一度に取り寄せる数は決まっている")
    void aPageCannotAskForEverything() {
        ServerImages images = new ServerImages(Runnable::run);
        for (int i = 0; i < 5000; i++) images.load("pages:" + i + ".png", "shop", () -> {});
        assertFalse(images.awaited("pages:4999.png"));
        AtomicInteger asked = new AtomicInteger();
        for (int t = 0; t < 100; t++) images.tick(t * 50, p -> asked.incrementAndGet());
        assertTrue(asked.get() <= DownloadPace.MOST, "返事の無い間に頼んだ数 " + asked.get());
    }
}
