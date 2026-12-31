package com.nishiyu.enderframelib.client.media;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.bulixengine.platform.media.UnsupportedVideoException;
import io.github.bulixengine.platform.media.VideoDecoder;
import io.github.bulixengine.platform.media.VideoStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * MOD の動画の復号の口 {@link OsVideoDecoder}（M6f-7G-3・M6f-7H-7B）。
 *
 * <ul>
 *   <li>復号・表示: MOD と資源パックの動画（{@code 名前空間:パス}）は外部メディアの設定に依らず開く（設定の説明どおり、ローカルの資源だけは
 *   既定で動く）。サンプルの動画は MOD の資源 {@code assets/enderframelib/media/} に持ち、旧リポジトリの URL に依らない。</li>
 *   <li>外部 HTTP: {@code http(s)} は外部メディアを許したときだけ開く。</li>
 *   <li>ページはローカルのファイル（{@code file:}）を開けない（サーバーが送るページが利用者の機械のファイルを読まない）。</li>
 * </ul>
 *
 * <p>入れ物の形式が分からない中身は、OS のデコーダを呼ぶ前に {@link UnsupportedVideoException}（取得の失敗と分けた「再生できない」）で
 * 断る（どの OS でも同じ）。</p>
 */
class OsVideoDecoderTest {
    private boolean wasExternal;
    private long wasMax;

    @BeforeEach
    void remember() {
        wasExternal = MediaSettings.allowExternalMedia;
        wasMax = MediaSettings.maxVideoDownloadBytes;
    }

    @AfterEach
    void restore() {
        MediaSettings.allowExternalMedia = wasExternal;
        MediaSettings.maxVideoDownloadBytes = wasMax;
    }

    /** 渡された URL を覚えて何も開かない復号器。 */
    private static final class Recording implements VideoDecoder {
        final List<String> opened = new ArrayList<>();

        @Override
        public VideoStream open(String src) {
            opened.add(src);
            return null;
        }
    }

    /** MOD の資源（試験のクラスパスの {@code assets/<名前空間>/<パス>}）。 */
    private static InputStream classpathResource(String name) {
        int colon = name.indexOf(':');
        return OsVideoDecoderTest.class.getResourceAsStream(
                "/assets/" + name.substring(0, colon) + "/" + name.substring(colon + 1));
    }

    private static byte[] bundled(String name) throws IOException {
        try (InputStream in = classpathResource(name)) {
            assertNotNull(in, name + " が MOD の資源に無い");
            return in.readAllBytes();
        }
    }

    @Test
    void aBundledVideoOpensWhileExternalMediaIsOff(@TempDir Path cache) throws IOException {
        MediaSettings.allowExternalMedia = false;
        Recording inner = new Recording();
        OsVideoDecoder decoder = new OsVideoDecoder(inner, OsVideoDecoderTest::classpathResource, () -> cache);

        decoder.open("enderframelib:media/h264_aac.mp4");

        assertEquals(1, inner.opened.size(), "外部メディアを許さなくても MOD の資源の動画は開く");
        URI uri = URI.create(inner.opened.getFirst());
        assertEquals("file", uri.getScheme(), "資源は OS のデコーダが読めるローカルのファイルとして渡す");
        Path file = Path.of(uri);
        assertTrue(file.startsWith(cache), "取り出したコピーは MOD の置き場所の下: " + file);
        assertArrayEquals(bundled("enderframelib:media/h264_aac.mp4"), Files.readAllBytes(file), "中身は資源のまま");
    }

    /** 名前ごとの中身を返し、開いた回数を数える資源。 */
    private static final class Pack implements Function<String, InputStream> {
        final java.util.Map<String, String> files = new java.util.HashMap<>();
        int reads;

        @Override
        public InputStream apply(String name) {
            reads++;
            return new ByteArrayInputStream(files.get(name).getBytes(StandardCharsets.UTF_8));
        }
    }

    /** 2 回目に開くときは、資源もファイルも読み書きしない。資源を読み直したら、同じ名前でも中身を読み直す（EF4-3）。 */
    @Test
    void openingAgainReadsAndWritesNothing(@TempDir Path cache) throws IOException {
        Pack pack = new Pack();
        pack.files.put("efcheck:a.mp4", "first");
        ResourceVideos videos = new ResourceVideos(pack, () -> cache, () -> 1000);
        Path copy = videos.file("efcheck:a.mp4");
        FileTime written = FileTime.fromMillis(1_000_000);
        Files.setLastModifiedTime(copy, written);
        for (int i = 0; i < 5; i++) assertEquals(copy, videos.file("efcheck:a.mp4"));
        assertEquals(1, pack.reads);
        assertEquals(written, Files.getLastModifiedTime(copy));

        Files.delete(copy); // 利用者がフォルダーを空にした
        assertEquals("first", Files.readString(videos.file("efcheck:a.mp4")));

        pack.files.put("efcheck:a.mp4", "second");
        videos.forget();
        assertEquals("second", Files.readString(videos.file("efcheck:a.mp4")));
    }

    /** 消すのは、MOD が付けた名前の古いファイルだけ。この起動で開いたものは残す（EF4-3）。 */
    @Test
    void onlyOldCopiesAreRemoved(@TempDir Path cache) throws IOException {
        Pack pack = new Pack();
        pack.files.put("efcheck:a.mp4", "playing");
        ResourceVideos videos = new ResourceVideos(pack, () -> cache, () -> 1000);
        long now = 100 * ResourceVideos.KEEP_MS, old = now - ResourceVideos.KEEP_MS - 1;
        Path playing = videos.file("efcheck:a.mp4"), sub = Files.createDirectory(cache.resolve("0".repeat(32) + ".dir"));
        Files.setLastModifiedTime(playing, FileTime.fromMillis(old));
        List<Path> kept = new ArrayList<>(List.of(playing, sub, stored(sub, "1".repeat(32) + ".mp4", old), stored(cache, "notes.txt", old),
                stored(cache, "2".repeat(32) + ".mp4", now - ResourceVideos.KEEP_MS), stored(cache, "video12.part", now - 1000)));
        List<Path> gone = List.of(stored(cache, "3".repeat(32) + ".mp4", old), stored(cache, "video34.part", now - ResourceVideos.KEEP_PART_MS - 1));

        videos.dropOld(now);

        for (Path p : kept) assertTrue(Files.exists(p), p + " を消した");
        for (Path p : gone) assertTrue(Files.notExists(p), p + " が残った");
        new ResourceVideos(pack, () -> cache.resolve("none"), () -> 1000).dropOld(now); // フォルダーがまだ無い
    }

    private static Path stored(Path dir, String name, long usedAt) throws IOException {
        Path file = Files.writeString(dir.resolve(name), "x");
        return Files.setLastModifiedTime(file, FileTime.fromMillis(usedAt));
    }

    /** 消せないコピー（Windows でほかのプログラムが開いている）があっても、残りは消す（EF4-3）。 */
    @Test
    void aCopyThatCannotBeRemovedDoesNotStopTheRest(@TempDir Path cache) throws IOException {
        long now = 100 * ResourceVideos.KEEP_MS, old = now - 2 * ResourceVideos.KEEP_MS;
        Path busy = stored(cache, "1".repeat(32) + ".mp4", old + 1000), free = stored(cache, "2".repeat(32) + ".mp4", old);
        try (var held = new java.io.RandomAccessFile(busy.toFile(), "r")) {
            new ResourceVideos(name -> null, () -> cache, () -> 1000).dropOld(now);
        }
        assertTrue(Files.notExists(free));
    }

    /** 合計が上限を超えたら、使ったのが古いものから消す（EF4-3）。 */
    @Test
    void theLeastRecentlyUsedCopiesGoFirst() {
        long half = ResourceVideos.KEEP_BYTES / 2;
        ResourceVideos.Copy a = copy('a', half, 3000), b = copy('b', half, 1000), c = copy('c', half, 2000);
        assertEquals(List.of(), ResourceVideos.old(List.of(a, b), 4000));
        assertEquals(List.of(b), ResourceVideos.old(List.of(a, b, c), 4000));
    }

    private static ResourceVideos.Copy copy(char name, long bytes, long usedAt) {
        return new ResourceVideos.Copy(Path.of(String.valueOf(name).repeat(32) + ".mp4"), bytes, usedAt);
    }

    /** 前の起動のコピーをまた使ったら、使った時刻を新しくする（使い続けているコピーを、作った日で消さない。EF4-3）。 */
    @Test
    void usingACopyKeepsItFresh(@TempDir Path cache) throws IOException {
        Pack pack = new Pack();
        pack.files.put("efcheck:a.mp4", "again");
        Path copy = new ResourceVideos(pack, () -> cache, () -> 1000).file("efcheck:a.mp4");
        Files.setLastModifiedTime(copy, FileTime.fromMillis(1_000_000));
        assertEquals(copy, new ResourceVideos(pack, () -> cache, () -> 1000).file("efcheck:a.mp4"));
        assertTrue(Files.getLastModifiedTime(copy).toMillis() > 1_000_000);
    }

    /**
     * 1 つのページに同じ動画を並べると、コピーがまだ無いときに、いくつもの再生が同時にコピーを作って開く。どれも同じコピーを開ける（Windows は、ほかの再生が
     * 開いているコピーへの付け替えを断るので、遅れた再生だけが黒いままになっていた）。
     */
    @Test
    void theSameVideoOpensForEveryPlaybackThatStartsAtOnce(@TempDir Path cache) throws Exception {
        byte[] content = "video".repeat(2000).getBytes(StandardCharsets.UTF_8);
        int playbacks = 6;
        try (ExecutorService threads = Executors.newFixedThreadPool(playbacks)) {
            for (int round = 0; round < 40; round++) {
                Path dir = cache.resolve("round" + round);
                CyclicBarrier together = new CyclicBarrier(playbacks);
                List<FileChannel> held = Collections.synchronizedList(new ArrayList<>());
                VideoDecoder engine = src -> {
                    FileChannel file = FileChannel.open(Path.of(URI.create(src)), StandardOpenOption.READ); // エンジンと同じ開き方で、再生の間は持つ
                    held.add(file);
                    assertEquals(content.length, file.size());
                    return null;
                };
                Function<String, InputStream> resources = name -> new ByteArrayInputStream(content) {
                    @Override
                    public void close() {
                        try {
                            together.await(10, TimeUnit.SECONDS); // 全員が書き終えてから、コピーの名前を付けに行く
                        } catch (Exception e) {
                            throw new IllegalStateException(e);
                        }
                    }
                };
                OsVideoDecoder decoder = new OsVideoDecoder(engine, resources, () -> dir, url -> null);
                List<Future<VideoStream>> opened = new ArrayList<>();
                try {
                    for (int i = 0; i < playbacks; i++) opened.add(threads.submit(() -> decoder.open("efcheck:media/a.mp4")));
                    for (Future<VideoStream> f : opened) f.get(20, TimeUnit.SECONDS);
                    assertEquals(playbacks, held.size());
                } finally {
                    for (FileChannel f : held) f.close();
                }
                try (var files = Files.list(dir)) {
                    assertEquals(1, files.count(), "コピーは 1 つで、書きかけは残らない");
                }
            }
        }
    }

    @Test
    void theSameResourceReusesOneCopyAndDifferentContentGetsItsOwn(@TempDir Path cache) throws IOException {
        Recording inner = new Recording();
        byte[][] content = {"first".getBytes(StandardCharsets.US_ASCII)};
        OsVideoDecoder decoder = new OsVideoDecoder(inner, name -> new ByteArrayInputStream(content[0]), () -> cache);

        decoder.open("efcheck:media/clip.mp4");
        decoder.open("efcheck:media/clip.mp4");
        content[0] = "second".getBytes(StandardCharsets.US_ASCII);
        decoder.resourcesReloaded(); // 資源パックを替えた
        decoder.open("efcheck:media/clip.mp4");

        assertEquals(inner.opened.get(0), inner.opened.get(1), "同じ中身は同じコピーを使う");
        assertTrue(!inner.opened.get(1).equals(inner.opened.get(2)), "中身が替われば別のコピー");
        try (var files = Files.list(cache)) {
            assertEquals(2, files.count(), "書きかけの一時のファイルを残さない");
        }
    }

    @Test
    void aMissingOrOversizedResourceIsNotOpened(@TempDir Path cache) throws IOException {
        Recording inner = new Recording();
        Function<String, InputStream> resources = name -> name.endsWith("big.mp4") ? new ByteArrayInputStream(new byte[64]) : null;
        OsVideoDecoder decoder = new OsVideoDecoder(inner, resources, () -> cache);
        MediaSettings.maxVideoDownloadBytes = 32;

        assertNull(decoder.open("efcheck:media/missing.mp4"));
        assertNull(decoder.open("efcheck:media/big.mp4"), "上限（maxVideoDownloadBytes）を越える資源は読まない");
        assertEquals(List.of(), inner.opened);
        try (var files = Files.list(cache)) {
            assertEquals(0, files.count(), "上限を越えた書きかけを消す");
        }
    }

    @Test
    void externalUrlsStillNeedPermission(@TempDir Path cache) throws IOException {
        Recording inner = new Recording();
        OsVideoDecoder decoder = new OsVideoDecoder(inner, OsVideoDecoderTest::classpathResource, () -> cache);

        MediaSettings.allowExternalMedia = false;
        assertNull(decoder.open("https://media.test/clip.mp4"));
        assertEquals(List.of(), inner.opened, "許さない間は取得を始めない");

        MediaSettings.allowExternalMedia = true;
        decoder.open("https://media.test/clip.mp4");
        assertEquals(List.of("https://media.test/clip.mp4"), inner.opened, "許せば URL のまま公式の復号器へ渡す");
    }

    private static final String YOUTUBE = "https://www.youtube.com/watch?v=x", PICTURE = "https://cdn.test/v.mp4", SOUND = "https://cdn.test/a.m4a";

    /** YouTube の URL が {@code streams} に解ける復号の口。公式の復号器は {@code opens} の答え（無ければ失敗）を返し、開いた順を {@code opened} に覚える。 */
    private static OsVideoDecoder youtube(YtDlpResolver.Streams streams, java.util.Map<String, VideoStream> opens, List<String> opened, Path cache) {
        MediaSettings.allowExternalMedia = true;
        return new OsVideoDecoder(src -> {
            opened.add(src);
            if (!opens.containsKey(src)) throw new IOException("HTTP 403");
            return opens.get(src);
        }, OsVideoDecoderTest::classpathResource, () -> cache, src -> YOUTUBE.equals(src) ? streams : null);
    }

    @Test
    void aYouTubeVideoWithSeparateSoundOpensBothAndPairsThem(@TempDir Path cache) throws IOException {
        PairedVideoStreamTest.Fake video = new PairedVideoStreamTest.Fake(false), audio = new PairedVideoStreamTest.Fake(true);
        List<String> opened = new ArrayList<>();
        VideoStream s = youtube(new YtDlpResolver.Streams(PICTURE, SOUND), java.util.Map.of(PICTURE, video, SOUND, audio), opened, cache).open(YOUTUBE);

        assertEquals(List.of(PICTURE, SOUND), opened);
        assertNotNull(s);
        assertEquals(160, s.width());
        assertTrue(s.hasAudio(), "映像の流れに無い音は、音の流れから出る");
        s.close();
        assertTrue(video.closed && audio.closed);
    }

    @Test
    void aYouTubeVideoStillPlaysWhenItsSoundCannotBeOpened(@TempDir Path cache) throws IOException {
        PairedVideoStreamTest.Fake video = new PairedVideoStreamTest.Fake(false);
        assertSame(video, youtube(new YtDlpResolver.Streams(PICTURE, SOUND), java.util.Map.of(PICTURE, video), new ArrayList<>(), cache).open(YOUTUBE));

        PairedVideoStreamTest.Fake mute = new PairedVideoStreamTest.Fake(false); // 開けたが音の無い流れ
        assertSame(video, youtube(new YtDlpResolver.Streams(PICTURE, SOUND), java.util.Map.of(PICTURE, video, SOUND, mute), new ArrayList<>(), cache).open(YOUTUBE));
        assertTrue(mute.closed, "使わない流れを開いたままにしない");
        assertTrue(!video.closed);
    }

    @Test
    void aYouTubeVideoWhosePictureFailsDoesNotPlayTheSoundAlone(@TempDir Path cache) {
        List<String> opened = new ArrayList<>();
        OsVideoDecoder decoder = youtube(new YtDlpResolver.Streams(PICTURE, SOUND), java.util.Map.of(SOUND, new PairedVideoStreamTest.Fake(true)), opened, cache);
        assertThrows(IOException.class, () -> decoder.open(YOUTUBE));
        assertEquals(List.of(PICTURE), opened, "映像を開けなければ音は取りに行かない");
    }

    @Test
    void aYouTubeVideoInOnePieceOpensOnce(@TempDir Path cache) throws IOException {
        PairedVideoStreamTest.Fake whole = new PairedVideoStreamTest.Fake(false);
        List<String> opened = new ArrayList<>();
        assertSame(whole, youtube(new YtDlpResolver.Streams(PICTURE, null), java.util.Map.of(PICTURE, whole), opened, cache).open(YOUTUBE));
        assertEquals(List.of(PICTURE), opened);
        assertNull(youtube(null, java.util.Map.of(), opened, cache).open(YOUTUBE), "解けなければ何も開かない");
    }

    @Test
    void pagesCannotOpenLocalFiles(@TempDir Path dir) throws IOException {
        Path secret = Files.writeString(dir.resolve("secret.mp4"), "local", StandardCharsets.US_ASCII);
        Recording inner = new Recording();
        OsVideoDecoder decoder = new OsVideoDecoder(inner, OsVideoDecoderTest::classpathResource, () -> dir.resolve("cache"));
        MediaSettings.allowExternalMedia = true;

        assertNull(decoder.open(secret.toUri().toString()));
        assertNull(decoder.open("FILE:///" + secret.toAbsolutePath().toString().replace('\\', '/')));
        assertNull(decoder.open("data:video/mp4;base64,AAAA"), "名前でも HTTP でもない形は開かない");
        assertEquals(List.of(), inner.opened, "サーバーが送るページは利用者の機械のファイルを読まない");
    }

    @Test
    void anUnknownContainerIsUnsupportedNotAFetchFailure(@TempDir Path cache) {
        OsVideoDecoder decoder = new OsVideoDecoder(OsVideoDecoder.officialDecoder(),
                name -> new ByteArrayInputStream("this is not a video container".getBytes(StandardCharsets.US_ASCII)), () -> cache);
        assertThrows(UnsupportedVideoException.class, () -> decoder.open("efcheck:media/note.mp4"));
    }

    @Test
    void theBundledSamplesDecodeWithTheOfficialDecoder(@TempDir Path cache) throws IOException {
        VideoDecoder official = OsVideoDecoder.officialDecoder();
        assumeTrue(official.supported(), "この OS にデコーダが無い（macOS ほか）");
        MediaSettings.allowExternalMedia = false;
        OsVideoDecoder decoder = new OsVideoDecoder(official, OsVideoDecoderTest::classpathResource, () -> cache);
        boolean windows = System.getProperty("os.name").startsWith("Windows");
        int played = 0;
        for (String name : List.of("enderframelib:media/h264_aac.mp4", "enderframelib:media/vp9_opus.webm",
                "enderframelib:media/vp8_vorbis.webm")) {
            VideoStream s;
            try {
                s = decoder.open(name);
            } catch (UnsupportedVideoException e) {
                if (windows && name.endsWith(".mp4")) throw e; // H.264 と AAC は Windows に入っている（N エディションを除く）
                continue; // 形式ごとのデコーダの有無は OS の側（Linux は入れたライブラリに依る。GitHub の Ubuntu には H.264 も無い）
            }
            assertNotNull(s, name);
            try (s) {
                // 音か映像の片方だけを解ける環境（GitHub の Ubuntu は基本のプラグインだけで、VP8・VP9 は無く Opus・Vorbis はある）では片方で流れる
                if (!windows && (s.width() == 0 || !s.hasAudio())) continue;
                assertEquals(160, s.width(), name);
                assertEquals(90, s.height(), name);
                assertTrue(s.hasAudio(), name + " は音を持つ");
            }
            played++;
        }
        assumeTrue(played > 0, "この環境にサンプルの形式のデコーダが無い");
    }
}
