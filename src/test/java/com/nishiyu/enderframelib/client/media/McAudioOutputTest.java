package com.nishiyu.enderframelib.client.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** Minecraft が音の装置を開き直した後の、動画の音（EF2-11）。装置を代わりに置き、番号の使い方を見る。 */
class McAudioOutputTest {
    /** 番号を 1 から付ける装置。開き直すと、番号も 1 から付け直す（実際の OpenAL と同じ）。無い番号を使うと落ちる。 */
    private static final class Device implements AudioDevice {
        private int opened = 1, next;
        private boolean here = true;
        /** 音源の番号 → 積んだ緩衝。 */
        private final Map<Integer, List<Integer>> sources = new TreeMap<>();
        private final List<Integer> buffers = new ArrayList<>(), playing = new ArrayList<>();

        /** 装置を開き直し、Minecraft の音を {@code mine} だけ鳴らす。 */
        void reopen(boolean here, int mine) {
            opened++;
            next = 0;
            this.here = here;
            sources.clear();
            buffers.clear();
            playing.clear();
            for (int i = 0; i < mine; i++) play(source());
        }

        private List<Integer> on(int source) {
            assertTrue(sources.containsKey(source), "無い音源の番号を使った: " + source);
            return sources.get(source);
        }

        @Override public int opened() { return opened; }

        @Override
        public boolean buffers(int[] ids) {
            if (!here) return false;
            for (int i = 0; i < ids.length; i++) buffers.add(ids[i] = ++next);
            return true;
        }

        @Override public void fill(int buffer, int format, ByteBuffer pcm, int rate) { assertTrue(buffers.contains(buffer), "無い緩衝の番号を使った: " + buffer); }

        @Override public void deleteBuffer(int buffer) { assertTrue(buffers.remove((Integer) buffer), "無い緩衝の番号を消した: " + buffer); }

        @Override
        public int source() {
            sources.put(++next, new ArrayList<>());
            return next;
        }

        @Override
        public void deleteSource(int source) {
            on(source);
            sources.remove(source);
            playing.remove((Integer) source);
        }

        @Override public void queue(int source, int buffer) { on(source).add(buffer); }

        @Override public int queued(int source) { return on(source).size(); }

        @Override public int played(int source) { return on(source).size() > 1 ? on(source).size() - 1 : 0; }

        @Override public int unqueue(int source) { return on(source).removeFirst(); }

        @Override public boolean playing(int source) { on(source); return playing.contains(source); }

        @Override public void play(int source) { on(source); playing.add(source); }

        @Override public void pause(int source) { on(source); playing.remove((Integer) source); }

        @Override public void empty(int source) { on(source).clear(); playing.remove((Integer) source); }

        @Override public void place(int source, @Nullable BlockPos at, float gain) { on(source); }
    }

    private final Device device = new Device();
    private final McAudioOutput out = new McAudioOutput(() -> new AudioPlace(true, true, null), device, () -> new McAudioOutput.Ear(null, 1f));

    /** エンジンの 1 フレーム分: 空きを聞いて、その分を渡す。 */
    private int feed() {
        int room = out.available();
        for (int sent = 0; sent < room; sent += McAudioOutput.CHUNK) out.write(new byte[McAudioOutput.CHUNK], 0, McAudioOutput.CHUNK);
        return room;
    }

    @Test
    @DisplayName("装置を開き直すと、前の番号に触らずに作り直し、続きを鳴らす")
    void theSoundComesBackOnTheNewDevice() {
        assertTrue(out.open(48000, 2));
        feed();
        assertEquals(1, device.playing.size());

        device.reopen(true, 3); // 前と同じ番号は、もう Minecraft の音
        feed();
        assertEquals(4, device.playing.size(), "Minecraft の 3 つと、動画の 1 つ");
        assertTrue(device.playing.containsAll(List.of(1, 2, 3)), "Minecraft の音を止めた");
        out.close();
        assertEquals(List.of(1, 2, 3), device.playing);
        assertEquals(List.of(), device.buffers, "作り直した分は、閉じるときに消す");
    }

    @Test
    @DisplayName("開き直した後に、位置を移しても、止めても、閉じても、前の番号に触らない")
    void nothingTouchesTheOldNumbers() {
        assertTrue(out.open(48000, 2));
        feed();
        for (Runnable first : List.<Runnable>of(out::flush, () -> out.pause(true), () -> out.pause(false), out::close)) {
            device.reopen(true, 20);
            first.run();
            assertEquals(20, device.playing.size());
        }
    }

    @Test
    @DisplayName("止めたまま開き直しても、止まったまま。再開すると鳴る")
    void aPausedVideoStaysPaused() {
        assertTrue(out.open(48000, 2));
        feed();
        out.pause(true);
        device.reopen(true, 0);
        feed();
        assertEquals(List.of(), device.playing);
        out.pause(false);
        assertEquals(1, device.playing.size());
    }

    @Test
    @DisplayName("装置が無い間は受け取って捨て（動画は進む）、戻ると鳴る")
    void withoutADeviceTheSoundIsDropped() {
        assertTrue(out.open(48000, 2));
        feed();
        device.reopen(false, 0);
        assertEquals(4 * McAudioOutput.CHUNK, feed());
        assertEquals(4 * McAudioOutput.CHUNK, feed());
        device.reopen(true, 0);
        feed();
        assertEquals(1, device.playing.size());
        assertFalse(device.buffers.isEmpty());
    }
}
