package com.nishiyu.enderframelib.client.media;

import io.github.bulixengine.platform.media.VideoStream;

import java.nio.ByteBuffer;

/**
 * 映像だけの流れと音だけの流れを 1 本の動画として流す（YouTube は 2 つを別々の URL で出す。7H-7D の V-6）。フレームは映像から、音は音の流れから
 * 読み、ページの操作は両方へ渡す。位置・長さ・終わりは音を基準にする。
 *
 * <p>2 本の時計は別々に始まり、別々に取得を待つので、フレームを読む拍ごとに比べて {@link #DRIFT_MICROS} を越えたら<b>映像だけ</b>を直す（音は
 * 途切れさせない）。遅れた映像は音の先へ移す。移動には取得と復号の時間が掛かるので、前に着いたときの遅れの分だけ先を目当てにする。先へ出た映像は、
 * 音が追いつくまでその絵で待たせる。移した後は、フレームが着いて音が {@link #SETTLE_MICROS} 進むまで移し直さない（遅い回線で、着く前に次の移動を
 * 始めて永久に絵が出ないことを避ける）。時間は音の位置で測るので、時計を読まない。</p>
 *
 * <p>呼び出しはエンジンが直列にする（{@link VideoStream} の約束）。</p>
 */
final class PairedVideoStream implements VideoStream {
    static final long DRIFT_MICROS = 300_000, SETTLE_MICROS = 2_000_000, MAX_LEAD_MICROS = 1_000_000;
    private static final long NEVER = -1;

    private final VideoStream video, audio;
    private boolean loop, paused;
    /** 開いた・位置を移した後に、映像のフレームが着いたか（着くまで比べない）。 */
    private boolean arrived;
    /** 映像が先へ出たので、音を待たせているか。 */
    private boolean waiting;
    /** 映像を移すときに音の位置へ足す分（移してから着くまでの遅れの見込み）。 */
    private long lead;
    /** 映像を最後に移したときの音の位置。 */
    private long movedAt = NEVER;

    PairedVideoStream(VideoStream video, VideoStream audio) {
        this.video = video;
        this.audio = audio;
    }

    @Override public int width() { return video.width(); }
    @Override public int height() { return video.height(); }

    @Override
    public boolean readFrame(int[] argb) {
        boolean fresh = video.readFrame(argb);
        arrived |= fresh;
        if (arrived && !paused) align();
        return fresh;
    }

    /** 映像の位置を音と比べ、離れていれば映像を直す。 */
    private void align() {
        if (video.isEnded() || audio.isEnded()) {
            waitForAudio(false);
            return;
        }
        long v = video.positionMicros(), a = audio.positionMicros();
        if (v < 0 || a < 0) return;
        long ahead = v - a, length = audio.durationMicros();
        if (loop && length > 0) ahead -= Math.round((double) ahead / length) * length; // 片方だけ先に頭へ戻った
        if (waiting) {
            if (ahead <= 0) waitForAudio(false);
        } else if (ahead > DRIFT_MICROS) {
            lead = Math.max(0, lead - ahead);
            waitForAudio(true);
        } else if (ahead < -DRIFT_MICROS && !justMoved(a)) {
            lead = Math.min(MAX_LEAD_MICROS, lead - ahead);
            movedAt = a;
            arrived = false;
            video.seek(a + lead);
        }
    }

    /** 映像を移してから、音がまだ {@link #SETTLE_MICROS} 進んでいないか（音が頭へ戻っていれば進んだとみなす）。 */
    private boolean justMoved(long audioMicros) {
        return movedAt != NEVER && audioMicros >= movedAt && audioMicros - movedAt < SETTLE_MICROS;
    }

    private void waitForAudio(boolean wait) {
        if (waiting == wait) return;
        waiting = wait;
        video.setPaused(paused || wait);
    }

    @Override public boolean hasAudio() { return audio.hasAudio(); }
    @Override public int audioSampleRate() { return audio.audioSampleRate(); }
    @Override public int audioChannels() { return audio.audioChannels(); }
    @Override public int readAudio(ByteBuffer dst, int maxBytes) { return audio.readAudio(dst, maxBytes); }
    @Override public void clearAudio() { audio.clearAudio(); }

    @Override
    public void setLoop(boolean loop) {
        this.loop = loop;
        audio.setLoop(loop);
        video.setLoop(loop);
    }

    @Override
    public void setPaused(boolean paused) {
        this.paused = paused;
        audio.setPaused(paused);
        video.setPaused(paused || waiting);
    }

    @Override
    public void seek(long micros) {
        waitForAudio(false);
        arrived = false;
        movedAt = NEVER;
        audio.seek(micros);
        video.seek(micros);
    }

    @Override
    public void setSpeed(double speed) {
        audio.setSpeed(speed);
        video.setSpeed(speed);
    }

    @Override public long positionMicros() { return audio.positionMicros(); }
    @Override public long durationMicros() { return audio.durationMicros(); }
    @Override public boolean isEnded() { return audio.isEnded(); }

    @Override
    public void close() {
        try {
            video.close();
        } finally {
            audio.close();
        }
    }
}
