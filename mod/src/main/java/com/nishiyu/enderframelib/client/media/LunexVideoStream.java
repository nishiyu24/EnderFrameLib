package com.nishiyu.enderframelib.client.media;

import com.nishiyu.enderframelib.api.spi.VideoStream;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * {@code lunex_video.dll} の 1 本の動画（{@link LunexVideoDecoder#open} が開く）。呼び出しはエンジンの {@code VideoPlayer} が
 * 1 つのロックで直列にする。閉じるとデコーダのハンドルとループバックの中継を返す。
 */
final class LunexVideoStream implements VideoStream {

    private final LunexVideoApi api;
    private final long handle;
    private final VideoStreamServer.Handle relay;
    private final int width;
    private final int height;
    private final boolean audio;
    /** デコーダが RGBA のバイト列を書く先（映像があるときだけ）。 */
    private final ByteBuffer pixels;
    private boolean closed;

    LunexVideoStream(LunexVideoApi api, long handle, VideoStreamServer.Handle relay) {
        this.api = api;
        this.handle = handle;
        this.relay = relay;
        int w = api.getVideoWidth(handle), h = api.getVideoHeight(handle);
        boolean video = w > 0 && h > 0 && (long) w * h <= Integer.MAX_VALUE / 4;
        this.width = video ? w : 0;
        this.height = video ? h : 0;
        this.audio = api.hasAudio(handle) == 1;
        this.pixels = video ? ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder()) : null;
    }

    @Override
    public int width() {
        return width;
    }

    @Override
    public int height() {
        return height;
    }

    @Override
    public boolean readFrame(int[] argb) {
        if (pixels == null) return false;
        pixels.clear();
        // 「新しいフレームがあるか」とコピーを 1 回の呼び出しにまとめ、フレームごとの JNA の呼び出しを減らす
        if (api.copyNewVideoFrame(handle, pixels) != 1) return false;
        toOpaqueArgb(pixels, argb, width * height);
        return true;
    }

    /** RGBA のバイト列 → 不透明の ARGB（動画は不透明）。 */
    static void toOpaqueArgb(ByteBuffer rgba, int[] argb, int count) {
        for (int i = 0; i < count; i++) {
            int o = i * 4;
            argb[i] = 0xFF000000 | ((rgba.get(o) & 0xFF) << 16) | ((rgba.get(o + 1) & 0xFF) << 8) | (rgba.get(o + 2) & 0xFF);
        }
    }

    @Override
    public boolean hasAudio() {
        return audio;
    }

    @Override
    public int audioSampleRate() {
        return audio ? api.getAudioSampleRate(handle) : 0;
    }

    @Override
    public int audioChannels() {
        return audio ? api.getAudioChannels(handle) : 0;
    }

    @Override
    public int readAudio(ByteBuffer dst, int maxBytes) {
        return audio ? api.fetchAudioData(handle, dst, maxBytes) : 0;
    }

    @Override
    public void clearAudio() {
        if (audio) api.clearAudioBuffer(handle);
    }

    @Override
    public void setLoop(boolean loop) {
        api.setVideoLoop(handle, loop ? 1 : 0);
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        try {
            api.closeVideo(handle);
        } finally {
            relay.close();
        }
    }
}
