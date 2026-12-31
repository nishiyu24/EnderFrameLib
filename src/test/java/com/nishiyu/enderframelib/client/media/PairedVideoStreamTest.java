package com.nishiyu.enderframelib.client.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.bulixengine.platform.media.VideoStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 映像と音の 2 本を 1 本の動画として流す {@link PairedVideoStream}（7H-7D の V-6）。位置・長さ・終わりは音を基準にし、映像だけを寄せる。
 */
class PairedVideoStreamTest {
    private static final long SECOND = 1_000_000L;

    /** 位置を試験が動かす流れ。受けた操作を順に覚える。 */
    static final class Fake implements VideoStream {
        final List<String> calls = new ArrayList<>();
        final boolean sound;
        long position, duration = 100 * SECOND;
        boolean ended, frame = true, closed, failClose;

        Fake(boolean sound) {
            this.sound = sound;
        }

        List<String> take() {
            List<String> out = List.copyOf(calls);
            calls.clear();
            return out;
        }

        @Override public int width() { return sound ? 0 : 160; }
        @Override public int height() { return sound ? 0 : 90; }

        @Override
        public boolean readFrame(int[] argb) {
            if (sound) throw new AssertionError("音の流れからフレームを読まない");
            if (frame) argb[0] = 0xFF123456;
            return frame;
        }

        @Override public boolean hasAudio() { return sound; }
        @Override public int audioSampleRate() { return sound ? 44_100 : 0; }
        @Override public int audioChannels() { return sound ? 2 : 0; }

        @Override
        public int readAudio(ByteBuffer dst, int maxBytes) {
            calls.add("readAudio");
            return 8;
        }

        @Override public void clearAudio() { calls.add("clearAudio"); }
        @Override public void setLoop(boolean loop) { calls.add("loop " + loop); }
        @Override public void setPaused(boolean paused) { calls.add("paused " + paused); }

        @Override
        public void seek(long micros) {
            calls.add("seek " + micros);
            position = micros;
        }

        @Override public void setSpeed(double speed) { calls.add("speed " + speed); }
        @Override public long positionMicros() { return position; }
        @Override public long durationMicros() { return duration; }
        @Override public boolean isEnded() { return ended; }

        @Override
        public void close() {
            closed = true;
            if (failClose) throw new IllegalStateException("close");
        }
    }

    private final Fake video = new Fake(false), audio = new Fake(true);
    private final PairedVideoStream pair = new PairedVideoStream(video, audio);
    private final int[] pixels = new int[160 * 90];

    private void at(long videoMicros, long audioMicros) {
        video.position = videoMicros;
        audio.position = audioMicros;
        pair.readFrame(pixels);
    }

    @Test
    void picturesComeFromTheVideoAndSoundFromTheAudio() {
        assertEquals(160, pair.width());
        assertEquals(90, pair.height());
        assertTrue(pair.readFrame(pixels));
        assertEquals(0xFF123456, pixels[0]);
        assertTrue(pair.hasAudio());
        assertEquals(44_100, pair.audioSampleRate());
        assertEquals(2, pair.audioChannels());
        assertEquals(8, pair.readAudio(ByteBuffer.allocate(8), 8));
        pair.clearAudio();
        assertEquals(List.of("readAudio", "clearAudio"), audio.take());
        assertEquals(List.of(), video.take(), "映像の流れの音には触れない");
    }

    @Test
    void controlsReachBothStreams() {
        pair.setLoop(true);
        pair.setPaused(true);
        pair.setPaused(false);
        pair.setSpeed(1.5);
        pair.seek(7 * SECOND);
        List<String> want = List.of("loop true", "paused true", "paused false", "speed 1.5", "seek 7000000");
        assertEquals(want, audio.take());
        assertEquals(want, video.take());
    }

    @Test
    void theAudioTellsPositionLengthAndEnd() {
        video.position = 3 * SECOND;
        video.duration = 90 * SECOND;
        video.ended = true;
        audio.position = 4 * SECOND;
        assertEquals(4 * SECOND, pair.positionMicros());
        assertEquals(100 * SECOND, pair.durationMicros());
        assertFalse(pair.isEnded(), "映像が先に尽きても音が続く間は終わりでない");
        audio.ended = true;
        assertTrue(pair.isEnded());
    }

    @Test
    void aSmallDriftIsLeftAlone() {
        at(10 * SECOND - 300_000, 10 * SECOND);
        at(10 * SECOND + 300_000, 10 * SECOND);
        assertEquals(List.of(), video.take());
    }

    @Test
    void aPictureThatFallsBehindIsMovedAheadByTheLagAndTheSoundIsNotTouched() {
        at(9 * SECOND, 9 * SECOND + 500_000);
        assertEquals(List.of("seek 10000000"), video.take(), "音の位置に、着くまでに遅れる分（今の遅れ）を足した先へ移す");
        assertEquals(List.of(), audio.take(), "音は途切れさせない");
    }

    @Test
    void theMoveAheadIsLimitedSoAStallDoesNotSkipFarPastTheSound() {
        at(0, 20 * SECOND);
        assertEquals(List.of("seek " + (21 * SECOND)), video.take());
    }

    @Test
    void afterAMoveItWaitsForAPictureAndForTheSoundToAdvance() {
        at(9 * SECOND, 9 * SECOND + 500_000);
        video.take();
        video.frame = false; // 移動の最中: フレームが来ない
        at(10 * SECOND, 14 * SECOND);
        assertEquals(List.of(), video.take(), "着く前に移し直さない（遅い回線で永久に着かなくなる）");
        video.frame = true;
        at(10 * SECOND, 11 * SECOND);
        assertEquals(List.of(), video.take(), "移した直後はしばらく直さない");
        at(10 * SECOND, 11 * SECOND + 500_000);
        assertEquals(1, video.take().size(), "音が 2 秒進んでもずれていれば移し直す");
    }

    @Test
    void aPictureThatRunsAheadWaitsForTheSound() {
        at(11 * SECOND, 10 * SECOND);
        assertEquals(List.of("paused true"), video.take(), "取り直さずに、その絵のまま音を待つ");
        video.frame = false; // 止めた流れは新しいフレームを出さない
        at(11 * SECOND, 10 * SECOND + 900_000);
        assertEquals(List.of(), video.take());
        at(11 * SECOND, 11 * SECOND);
        assertEquals(List.of("paused false"), video.take(), "音が追いついたら続ける");
        assertEquals(List.of(), audio.take());
    }

    @Test
    void waitingForTheSoundDoesNotUndoThePagePause() {
        at(11 * SECOND, 10 * SECOND);
        pair.setPaused(true);
        video.take();
        audio.take();
        at(11 * SECOND, 11 * SECOND);
        assertFalse(video.take().contains("paused false"), "ページが止めている間は映像を動かさない");
        pair.setPaused(false);
        assertEquals(List.of("paused false"), audio.take());
        at(11 * SECOND, 11 * SECOND);
        assertTrue(video.take().contains("paused false"), "ページが続ければ、音に追いつかれた映像も続く");
    }

    @Test
    void resumingThePageKeepsAWaitingPictureWaiting() {
        at(11 * SECOND, 10 * SECOND);
        pair.setPaused(true);
        video.take();
        pair.setPaused(false);
        assertFalse(video.take().contains("paused false"), "まだ音より先にいる");
        at(11 * SECOND, 11 * SECOND);
        assertEquals(List.of("paused false"), video.take());
    }

    @Test
    void aPageMoveEndsTheWaitAndIsCheckedAgainOnceAPictureArrives() {
        at(11 * SECOND, 10 * SECOND);
        video.take();
        pair.seek(40 * SECOND);
        assertEquals(List.of("paused false", "seek 40000000"), video.take());
        video.frame = false;
        at(40 * SECOND, 41 * SECOND);
        assertEquals(List.of(), video.take(), "移動の途中は比べない");
        video.frame = true;
        at(40 * SECOND, 41 * SECOND);
        assertEquals(List.of("seek 42000000"), video.take());
    }

    @Test
    void aPausedPageDoesNotMoveThePicture() {
        pair.setPaused(true);
        video.take();
        at(9 * SECOND, 10 * SECOND);
        assertEquals(List.of(), video.take());
    }

    @Test
    void theSeamOfALoopIsNotADrift() {
        pair.setLoop(true);
        video.take();
        at(100 * SECOND - 50_000, 20_000);
        at(20_000, 100 * SECOND - 50_000);
        assertEquals(List.of(), video.take(), "片方だけ先に頭へ戻っても 70 ms の差");
    }

    @Test
    void nothingIsMovedOnceEitherStreamEndsOrWhenAPositionIsUnknown() {
        video.ended = true;
        at(5 * SECOND, 10 * SECOND);
        video.ended = false;
        audio.ended = true;
        at(5 * SECOND, 10 * SECOND);
        audio.ended = false;
        at(-1, 10 * SECOND);
        at(5 * SECOND, -1);
        assertEquals(List.of(), video.take());
    }

    @Test
    void closingClosesBothEvenIfOneFails() {
        video.failClose = true;
        assertThrows(IllegalStateException.class, pair::close);
        assertTrue(video.closed);
        assertTrue(audio.closed);
    }
}
