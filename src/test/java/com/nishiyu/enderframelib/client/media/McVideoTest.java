package com.nishiyu.enderframelib.client.media;

import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.View;
import io.github.bulixengine.platform.media.VideoDecoder;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MOD の動画（M6f-7G-3）: 再生はエンジンの標準の {@code <video>} が受け持ち、MOD は復号の口（{@link OsVideoDecoder}。公開の
 * {@link VideoDecoder}）と音の出口（{@link McAudioOutput}）だけを渡す。外部メディアを許さない間は開かない・音の装置が無ければ出口は開かず
 * エンジンが読み捨てる・画面とスピーカーの結びを確かめる。
 */
class McVideoTest {

    @Test
    void theDecoderOpensNothingWhileExternalMediaIsOffAndThenDrawsNoUnsupportedMark() throws Exception {
        boolean was = MediaSettings.allowExternalMedia;
        MediaSettings.allowExternalMedia = false;
        try {
            OsVideoDecoder d = new OsVideoDecoder();
            assertNull(d.open("https://media.test/clip.mp4"), "外部メディアを許さない間は取得を始めない");
            assertTrue(d.supported(), "許さない間は「再生できない」の画を描かない（何も描かない）");
        } finally {
            MediaSettings.allowExternalMedia = was;
        }
    }

    @Test
    void withoutASoundDeviceTheOutputDeclinesAndTheEngineKeepsReading() {
        McAudioOutput out = new McAudioOutput(() -> new AudioPlace(true, true, null));
        assertFalse(out.open(48000, 2), "OpenAL の文脈が無い（試験・サーバー）なら開かない（エンジンは音を読み捨てる）");
        assertEquals(0, out.available());
        assertEquals(4, out.write(new byte[4], 0, 4), "開いていない出口は受け取って捨てる");
        out.close();
    }

    @Test
    void aSessionViewAsksTheEnginesDecoderForItsVideo() {
        AtomicInteger asked = new AtomicInteger();
        VideoDecoder counting = src -> {
            asked.incrementAndGet();
            return null;
        };
        // MOD のビューと同じ組み立て（画像は MOD の口・動画だけをエンジンが再生）。復号の口が開けなければ何も描かない
        try (BulixEngine engine = BulixEngine.builder().videoDecoder(counting).build();
             View v = engine.createView().size(40, 40).videos(true).images(src -> null)
                     .audio(video -> new McAudioOutput(() -> AudioPlace.NONE))
                     .html("<video src='https://media.test/clip.mp4' style='display:block;width:20px;height:20px'></video>").build()) {
            long end = System.nanoTime() + 10_000_000_000L;
            for (long t = 0; asked.get() == 0; t += 16) {
                assertTrue(System.nanoTime() < end, "復号の口に聞かない");
                v.frame(t, true);
                Thread.onSpinWait();
            }
        }
        assertEquals(1, asked.get(), "1 つの要素の動画は 1 度だけ開く");
    }

    @Test
    void speakerLinksFollowTheScreenAndAreForgotten() {
        BlockPos screen = new BlockPos(1, 2, 3);
        ScreenSpeakers.link(screen, List.of(new BlockPos(4, 5, 6)));
        assertEquals(List.of(new BlockPos(4, 5, 6)), ScreenSpeakers.of(screen));
        ScreenSpeakers.link(screen, List.of());
        assertNull(ScreenSpeakers.of(screen), "空の結びは外す");
        ScreenSpeakers.link(screen, List.of(new BlockPos(7, 8, 9)));
        ScreenSpeakers.clear();
        assertNull(ScreenSpeakers.of(screen), "ワールドを離れたら忘れる");
    }

    /** 以前は、主音量だけが効いた（EF5-2）。 */
    @Test
    void theVolumeFollowsTheSettingAndTheJukeboxSlider() {
        assertEquals(1f, McAudioOutput.volume(100, 1f));
        assertEquals(0.25f, McAudioOutput.volume(50, 0.5f));
        assertEquals(0f, McAudioOutput.volume(0, 1f));
        assertEquals(0f, McAudioOutput.volume(100, 0f));
        assertEquals(1f, McAudioOutput.volume(900, 1f), "設定で大きくはしない");
    }

    /** 文脈を差し込む MOD が無くても、結んだスピーカーから鳴る（以前は結ぶと全ての音源を捨て、どこからも鳴らなかった。7H-7D の V-4）。 */
    @Test
    void linkedSpeakersPlayWithoutAnExternalContext() {
        BlockPos screen = new BlockPos(1, 2, 3), speaker = new BlockPos(4, 5, 6);
        AudioPlace place = new AudioPlace(true, false, screen);
        ScreenSpeakers.clear();
        try {
            assertEquals(List.of(screen), McAudioOutput.positions(place, null), "結んでいなければ画面");
            ScreenSpeakers.link(screen, List.of(speaker, speaker));
            assertEquals(List.of(speaker), McAudioOutput.positions(place, null), "結んだスピーカー（重なりは 1 つ）");
            assertEquals(List.of(), McAudioOutput.positions(AudioPlace.NONE, null));
        } finally {
            ScreenSpeakers.clear();
        }
    }
}
