package com.nishiyu.enderframelib.client.media;

import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import io.github.bulixengine.platform.media.AudioOutput;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.openal.AL10;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 1 本の {@code <video>} の音の OpenAL の出口（公開の {@link AudioOutput}。M6f-7G-3。以前は MOD の {@code WebVideo} が再生ごと持っていた）。
 * エンジンがビューの描画の側（Minecraft の描画のスレッド）で呼ぶので、OpenAL もそのスレッドで呼ぶ。鳴らす場所はセッションが最後に描かれた
 * 所（{@link AudioPlace}）: 画面・手に持ったアイテムは聞き手からの相対の 2D の音、ブロックの画面は結んだスピーカー（無ければ画面）の位置の音で、
 * スピーカーの届く距離で弱める。鳴らさない場所では受け取って捨てる（エンジンが復号を止めないよう、読む量は変えない）。
 *
 * <p>4 つの緩衝を順に使い、同じ緩衝を全ての音源へ積む（音源ごとに同じ音を同じ時刻に鳴らす）。{@code muted}・一時停止・位置の移動・
 * 長く描かれなかった後の扱いはエンジンが決め、{@link #pause}・{@link #flush} で届く。</p>
 *
 * <p>緩衝と音源の番号は、音の装置を開いている間だけのもの。Minecraft が装置を開き直した（F3+T・出力先の切り替え）後に初めて呼ばれたときに、前の
 * 番号を忘れて作り直す。消しはしない: 同じ番号が、もう Minecraft の別の音になっている（EF2-11）。</p>
 */
public final class McAudioOutput implements AudioOutput {
    /** 1 つの緩衝に積む最大のバイト（エンジンが 1 回に渡す量の上限と同じ）。 */
    static final int CHUNK = 16384;
    private static final int BUFFERS = 4;

    /**
     * 聞き手。
     *
     * @param at      立っている所（ワールドに居なければ null）
     * @param records Minecraft の「ジュークボックス/音符ブロック」の音量（0〜1）
     */
    record Ear(@Nullable BlockPos at, float records) {
        static Ear ofThePlayer() {
            Minecraft mc = Minecraft.getInstance();
            return new Ear(mc.player != null ? mc.player.blockPosition() : null, mc.options.getSoundSourceVolume(SoundSource.RECORDS));
        }
    }

    private final Supplier<AudioPlace> place;
    private final AudioDevice device;
    private final Supplier<Ear> ear;
    /** 番号を作ったときの {@link AudioDevice#opened}。 */
    private int madeOn;
    /** 今の装置に緩衝があるか（装置が無くなっている間は無い）。 */
    private boolean usable;
    private final int[] buffers = new int[BUFFERS];
    private final ArrayDeque<Integer> free = new ArrayDeque<>();
    private final List<Integer> sources = new ArrayList<>();
    private final List<BlockPos> speakers = new ArrayList<>();
    private boolean twoD;
    private int format;
    private int rate;
    private boolean paused;
    private boolean opened;
    private ByteBuffer staging;

    /** @param place セッションが最後に描かれた場所（描画のスレッドで読む） */
    public McAudioOutput(Supplier<AudioPlace> place) { this(place, OpenAlDevice.INSTANCE, Ear::ofThePlayer); }

    McAudioOutput(Supplier<AudioPlace> place, AudioDevice device, Supplier<Ear> ear) {
        this.place = place;
        this.device = device;
        this.ear = ear;
    }

    @Override
    public boolean open(int sampleRate, int channels) {
        format = channels == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16;
        rate = sampleRate;
        if (!make()) return false; // 音の装置の無い環境（試験・サーバー）
        staging = ByteBuffer.allocateDirect(CHUNK).order(ByteOrder.nativeOrder());
        opened = true;
        return true;
    }

    /** 今の装置に緩衝を作る。前の番号は忘れる。 */
    private boolean make() {
        madeOn = device.opened();
        sources.clear();
        speakers.clear();
        twoD = false;
        free.clear();
        usable = device.buffers(buffers);
        if (usable) for (int b : buffers) free.add(b);
        return usable;
    }

    /** 番号を使ってよいか。装置が開き直されていれば、先に作り直す。 */
    private boolean ready() {
        if (opened && madeOn != device.opened()) make();
        return opened && usable;
    }

    @Override
    public int available() {
        if (!opened) return 0;
        if (!ready()) return CHUNK * BUFFERS; // 装置が無い: 受け取って捨てる
        follow(place.get());
        if (sources.isEmpty()) return CHUNK * BUFFERS; // 鳴らす先が無い: 受け取って捨てる
        reclaim();
        return free.size() * CHUNK;
    }

    @Override
    public int write(byte[] pcm, int off, int len) {
        if (!ready() || sources.isEmpty() || free.isEmpty()) return len;
        int n = Math.min(len, CHUNK);
        staging.clear();
        staging.put(pcm, off, n).flip();
        int buffer = free.poll();
        device.fill(buffer, format, staging, rate);
        for (int s : sources) device.queue(s, buffer);
        if (!paused) {
            for (int s : sources) if (!device.playing(s)) device.play(s);
        }
        return n;
    }

    @Override
    public void pause(boolean p) {
        paused = p;
        if (!ready()) return;
        for (int s : sources) {
            if (p) device.pause(s);
            else if (device.queued(s) > 0) device.play(s);
        }
    }

    @Override
    public void flush() {
        if (!ready()) return;
        for (int s : sources) device.empty(s);
        free.clear();
        for (int b : buffers) free.add(b);
    }

    @Override
    public void close() {
        if (!opened) return;
        opened = false;
        if (usable && madeOn == device.opened()) {
            deleteSources();
            for (int b : buffers) device.deleteBuffer(b);
        }
        sources.clear();
        free.clear();
    }

    /** 鳴らす場所に合わせて音源を作り直し（場所が変わったときだけ）、位置と音量を今の聞き手に合わせる。 */
    private void follow(AudioPlace where) {
        boolean wants2D = where.play() && where.twoD();
        List<BlockPos> want = positions(where, MediaSettings.externalContext);
        if (wants2D != twoD || !want.equals(speakers)) {
            deleteSources();
            twoD = wants2D;
            speakers.clear();
            speakers.addAll(want);
            int n = (twoD ? 1 : 0) + speakers.size();
            for (int i = 0; i < n; i++) sources.add(device.source());
            free.clear();
            for (int b : buffers) free.add(b);
        }
        place(MediaSettings.externalContext);
    }

    /** 音を鳴らすブロック: 画面に結んだスピーカー、結んでいなければ画面。2D の音と鳴らさない場所は空。 */
    static List<BlockPos> positions(AudioPlace where, @Nullable MediaSettings.ExternalVideoContext ctx) {
        List<BlockPos> out = new ArrayList<>();
        if (!where.play() || where.twoD() || where.pos() == null) return out;
        List<BlockPos> linked = ScreenSpeakers.of(where.pos());
        if (linked == null || linked.isEmpty()) {
            out.add(where.pos());
            return out;
        }
        for (BlockPos sp : linked) if ((ctx == null || ctx.isScreenOrSpeaker(sp)) && !out.contains(sp)) out.add(sp);
        return out;
    }

    /** ブロック {@code speaker} の音の、聞き手 {@code listener} での大きさ（0〜1。届く距離の外は 0）。 */
    static float gain(BlockPos speaker, BlockPos listener, @Nullable MediaSettings.ExternalVideoContext ctx) {
        float max = ctx != null ? ctx.getSpeakerMaxDistance(speaker) : 10f;
        double d = Math.sqrt(listener.distSqr(speaker));
        return max > 0f && d <= max ? 1f - (float) (d / max) : 0f;
    }

    /** ワールドの中の場所 {@code where} の音が、聞き手 {@code listener} に届くか（2D の音と鳴らさない場所は false）。 */
    public static boolean reaches(AudioPlace where, BlockPos listener) {
        MediaSettings.ExternalVideoContext ctx = MediaSettings.externalContext;
        for (BlockPos sp : positions(where, ctx)) if (gain(sp, listener, ctx) > 0f) return true;
        return false;
    }

    /**
     * ページの動画の大きさ（0〜1）: 設定の割合 {@code percent}（0〜100）と、Minecraft の「ジュークボックス/音符ブロック」の音量 {@code records}
     * （0〜1）の積。主音量は、Minecraft が聞き手に掛けている。
     */
    static float volume(int percent, float records) {
        return Mth.clamp(percent / 100f, 0f, 1f) * records;
    }

    private void place(@Nullable MediaSettings.ExternalVideoContext ctx) {
        Ear now = ear.get();
        float volume = volume(EnderFrameBuiltInConfig.CURRENT.mediaVolume, now.records());
        int i = 0;
        if (twoD && i < sources.size()) device.place(sources.get(i++), null, volume);
        for (BlockPos sp : speakers) {
            if (i >= sources.size()) break;
            device.place(sources.get(i++), sp, now.at() != null ? gain(sp, now.at(), ctx) * volume : 0f);
        }
    }

    /** 全ての音源が鳴らし終えた緩衝を空きへ戻す（同じ緩衝を全ての音源へ積むので、最も遅い音源に合わせる）。 */
    private void reclaim() {
        int done = Integer.MAX_VALUE;
        for (int s : sources) done = Math.min(done, device.played(s));
        for (int k = 0; k < done; k++) {
            int b = 0;
            for (int s : sources) b = device.unqueue(s);
            if (b != 0) free.add(b);
        }
    }

    private void deleteSources() {
        for (int s : sources) device.deleteSource(s);
        sources.clear();
    }
}
