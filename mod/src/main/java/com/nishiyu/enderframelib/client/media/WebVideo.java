package com.nishiyu.enderframelib.client.media;

import com.mojang.blaze3d.systems.RenderSystem;
import com.nishiyu.enderframelib.core.media.MediaControls;
import com.nishiyu.enderframelib.core.media.VideoPlayer;
import com.nishiyu.enderframelib.core.raster.Pixmap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * MOD の 1 本の動画: 再生はエンジンの {@link VideoPlayer}（復号の口 {@link OsVideoDecoder}）に任せ、ここは
 * 音（OpenAL。画面の 2D の音とスピーカーの位置の音）と、再生を続ける文脈（どのセッション・どの位置で描いたか）だけを持つ。
 * M6e で {@code WebMediaManager.VideoTexture} から分けた（GPU のテクスチャへの転送は M3a でやめていたので、テクスチャの登録も消した）。
 *
 * <p>{@link #updateFrame()} はクライアントのスレッド（描画のスレッド）から呼ぶ。OpenAL もそのスレッドで呼ぶ。
 */
public final class WebVideo {

    private static final int AUDIO_CHUNK = 16384;

    public final String url;
    final VideoPlayer player;
    final Map<BlockPos, Long> activeAudioPositions = new ConcurrentHashMap<>();
    final Map<String, Long> active2DAudioIps = new ConcurrentHashMap<>();
    final Set<String> activeIps = ConcurrentHashMap.newKeySet();
    volatile long lastRenderTime;

    private final int[] alBuffers = new int[4];
    private final Queue<Integer> freeBuffers = new ConcurrentLinkedQueue<>();
    private final List<Integer> alSources = new ArrayList<>();
    private final List<BlockPos> customSpeakers = new ArrayList<>();
    private long lastFrameUpdateTime;
    private boolean attributesApplied;
    private boolean is2DEnabled;
    private volatile boolean muted;
    private boolean sizePublished;
    /** OpenAL の緩衝を作り、音の形式を読んだ（音声のある動画が開いた後の最初の {@link #updateFrame}）。 */
    private boolean audioReady;
    /** 位置を動かしたので、OpenAL に積んだ前の位置の音を次の更新で捨てる。 */
    private boolean flushAudio;
    private int alFormat = AL10.AL_FORMAT_MONO16;
    private int audioSampleRate;
    private int audioChannels;
    private ByteBuffer audioReadBuffer;
    /** 直近に取り込んだフレーム（{@link VideoPlayer#update()} が使い回す {@code Pixmap}）。 */
    private volatile Pixmap frame;

    WebVideo(String url, VideoPlayer player, long now) {
        this.url = url;
        this.player = player;
        this.lastRenderTime = now;
    }

    public boolean isInitialized() {
        return player.isInitialized();
    }

    /** 映像の幅（画素。開くまでは 0）。 */
    public int width() {
        return player.width();
    }

    public int height() {
        return player.height();
    }

    boolean isClosed() {
        return player.isClosed();
    }

    boolean isFailed() {
        return player.isFailed();
    }

    /** 取得できたが、この環境では解けない形式（「再生できない」の画を描く。M6i ④）。 */
    public boolean isUnsupported() {
        return player.isUnsupported();
    }

    /** 開いて映像か音声を持つ（閉じるまでの待ちを長くしない）。 */
    boolean isOpen() {
        return player.isOpen();
    }

    /** 直近のフレームの画素（{@link #updateFrame()} が取り込む。最初のフレームが届くまでは null）。 */
    public Pixmap cpuFrame() {
        return frame;
    }

    public void keepAlive(BlockPos audioPos, String contextIp) {
        this.lastRenderTime = System.currentTimeMillis();
        if (audioPos != null) this.activeAudioPositions.put(audioPos, this.lastRenderTime);
        if (contextIp != null && !contextIp.isEmpty()) this.activeIps.add(contextIp);
    }

    public void keepAlive2D(String contextIp) {
        this.lastRenderTime = System.currentTimeMillis();
        if (contextIp != null && !contextIp.isEmpty()) {
            this.activeIps.add(contextIp);
            this.active2DAudioIps.put(contextIp, this.lastRenderTime);
        }
    }

    /**
     * ページの側の再生の操作（{@code Element#play}・{@code #pause}・{@code #setCurrentTime}・{@code #setPlaybackRate}。セッションのビューの表）を
     * 再生へ写す（M6i ⑤）。位置を動かしたら、次の {@link #updateFrame()} で OpenAL に積んだ前の位置の音を捨てる。
     */
    public synchronized void applyControls(MediaControls controls) {
        if (controls != null && controls.sync(url, player)) this.flushAudio = true;
    }

    /** HTML の loop / muted 属性を反映する。毎フレーム呼ばれるので変化したときだけ適用する。 */
    public void applyMediaAttributes(boolean loop, boolean muted) {
        player.applyAttributes(loop);
        if (!attributesApplied || this.muted != muted) {
            this.muted = muted;
            float gain = currentGain();
            RenderSystem.recordRenderCall(() -> {
                for (int src : this.alSources) {
                    if (AL10.alIsSource(src)) AL10.alSourcef(src, AL10.AL_GAIN, gain);
                }
            });
        }
        attributesApplied = true;
    }

    private float currentGain() {
        return this.muted ? 0.0F : 1.0F;
    }

    /** 開いた後の最初の呼び出しで、固有の寸法を知らせ（レイアウトをやり直す）、音の緩衝を作る。 */
    private void onOpened() {
        if (!sizePublished && player.isInitialized()) {
            sizePublished = true;
            // 固有サイズが分かったので、大きさ未指定の <video> をレイアウトし直させる
            WebVideos.publishVideoSize(url, player.width(), player.height());
        }
        if (!audioReady && player.hasAudio()) {
            audioReady = true;
            audioSampleRate = player.audioSampleRate();
            audioChannels = Math.max(1, player.audioChannels());
            alFormat = audioChannels == 1 ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16;
            audioReadBuffer = ByteBuffer.allocateDirect(65536).order(ByteOrder.nativeOrder());
            AL10.alGenBuffers(this.alBuffers);
            for (int b : this.alBuffers) this.freeBuffers.add(b);
        }
    }

    private void updateAudioSourcesIfNeeded() {
        boolean needs2D = !this.active2DAudioIps.isEmpty();
        List<BlockPos> newSpeakers = new ArrayList<>();
        MediaSettings.ExternalVideoContext ctx = MediaSettings.externalContext;

        for (BlockPos pos : this.activeAudioPositions.keySet()) {
            List<BlockPos> linked = WebVideos.speakersOf(pos);
            if (linked != null && !linked.isEmpty()) {
                Minecraft mc = Minecraft.getInstance();
                for (BlockPos sp : linked) {
                    if (mc.level != null && ctx != null && ctx.isScreenOrSpeaker(sp)) {
                        if (!newSpeakers.contains(sp)) newSpeakers.add(sp);
                    }
                }
            } else if (!newSpeakers.contains(pos)) {
                newSpeakers.add(pos);
            }
        }

        if (this.is2DEnabled == needs2D && this.customSpeakers.equals(newSpeakers)) return;
        this.customSpeakers.clear();
        this.customSpeakers.addAll(newSpeakers);
        this.is2DEnabled = needs2D;

        for (int src : this.alSources) {
            if (AL10.alIsSource(src)) {
                AL10.alSourceStop(src);
                AL10.alSourcei(src, AL10.AL_BUFFER, 0);
                AL10.alDeleteSources(src);
            }
        }
        this.alSources.clear();
        int totalSources = (this.is2DEnabled ? 1 : 0) + newSpeakers.size();
        for (int i = 0; i < totalSources; i++) {
            int src = AL10.alGenSources();
            AL10.alSourcef(src, AL10.AL_GAIN, this.currentGain());
            AL10.alSourcef(src, AL10.AL_PITCH, 1.0F);
            this.alSources.add(src);
        }
        this.freeBuffers.clear();
        for (int b : this.alBuffers) this.freeBuffers.add(b);
        this.audioReadBuffer.clear();
    }

    /** 新しいフレームを取り込み、音声を OpenAL へ送る。描画スレッドから呼ぶ。 */
    public synchronized void updateFrame() {
        if (!player.isOpen()) return;
        onOpened();
        if (player.isInitialized()) frame = player.update(); // フレームの取り込み（音声は鳴らすので読み捨てない）
        if (!audioReady) return;

        long currentTime = System.currentTimeMillis();
        // スクロールで画面外に出ている間は updateFrame が呼ばれず、音声だけが溜まって復帰後に遅れて再生されるので、更新の途切れ自体を測る
        long timeSinceLast = this.lastFrameUpdateTime == 0L ? 0L : currentTime - this.lastFrameUpdateTime;
        this.lastFrameUpdateTime = currentTime;

        try {
            updateAudioSourcesIfNeeded();
            boolean flush = this.flushAudio;
            this.flushAudio = false;
            if ((timeSinceLast > 500L || flush) && !this.alSources.isEmpty()) {
                this.audioReadBuffer.clear();
                // 読み出して捨てる方式だと、デコーダが補充し続ける間に新しい音声まで捨ててしまう。位置の移動では管が前の位置の音を
                // 既に捨てているので、ここで捨てると目当ての位置から解いた音まで失う（OpenAL に積んだ分だけを捨てる）
                if (timeSinceLast > 500L) player.clearAudio();
                for (int src : this.alSources) {
                    if (AL10.alIsSource(src)) {
                        AL10.alGetError();
                        AL10.alSourceStop(src);
                        AL10.alSourcei(src, AL10.AL_BUFFER, 0);
                    }
                }
                this.freeBuffers.clear();
                for (int b : this.alBuffers) this.freeBuffers.add(b);
            }
            if (player.isPaused()) {
                // 一時停止: 積んだ音はそこで止め、再開で続きから鳴らす（feedSources が止まった源を鳴らし直す）
                for (int src : this.alSources) {
                    if (AL10.alIsSource(src) && AL10.alGetSourcei(src, AL10.AL_SOURCE_STATE) == AL10.AL_PLAYING) AL10.alSourcePause(src);
                }
                return;
            }
            if (this.alSources.isEmpty()) {
                // 鳴らす先が無い間も、デコーダが音声の空きを待って止まらないよう読み捨てる
                while (true) {
                    this.audioReadBuffer.clear();
                    if (player.readAudio(this.audioReadBuffer, AUDIO_CHUNK) <= 0) break;
                }
            } else {
                feedSources();
            }
        } catch (RuntimeException e) {
            // OpenAL・デコーダの一時的な失敗で描画を止めない（次のフレームでやり直す）
        }
    }

    private void feedSources() {
        AL10.alGetError();
        Minecraft mc = Minecraft.getInstance();
        MediaSettings.ExternalVideoContext ctx = MediaSettings.externalContext;
        int sourceIndex = 0;

        if (this.is2DEnabled && sourceIndex < this.alSources.size()) {
            int src = this.alSources.get(sourceIndex++);
            AL10.alSourcei(src, AL10.AL_SOURCE_RELATIVE, 1);
            AL10.alSource3f(src, AL10.AL_POSITION, 0.0f, 0.0f, 0.0f);
            AL10.alSourcef(src, AL10.AL_GAIN, this.currentGain());
            AL10.alSourcef(src, AL10.AL_ROLLOFF_FACTOR, 2.0F);
            AL10.alSourcei(src, AL11.AL_DISTANCE_MODEL, AL11.AL_LINEAR_DISTANCE_CLAMPED);
        }

        for (int i = 0; i < this.customSpeakers.size() && sourceIndex < this.alSources.size(); i++) {
            int src = this.alSources.get(sourceIndex++);
            BlockPos sp = this.customSpeakers.get(i);
            AL10.alSourcei(src, AL10.AL_SOURCE_RELATIVE, 0);
            float maxDist = (mc.level != null && ctx != null) ? ctx.getSpeakerMaxDistance(sp) : 10.0f;
            AL10.alSource3f(src, AL10.AL_POSITION, sp.getX() + 0.5f, sp.getY() + 0.5f, sp.getZ() + 0.5f);
            float gain = 0.0f;
            if (maxDist > 0.0f && mc.player != null) {
                double distance = Math.sqrt(mc.player.blockPosition().distSqr(sp));
                if (distance <= maxDist) gain = 1.0f - (float) (distance / maxDist);
            }
            AL10.alSourcef(src, AL10.AL_GAIN, gain * this.currentGain());
            AL10.alSourcef(src, AL10.AL_ROLLOFF_FACTOR, 2.0F);
            AL10.alSourcei(src, AL11.AL_DISTANCE_MODEL, AL11.AL_LINEAR_DISTANCE_CLAMPED);
        }

        int minProcessed = Integer.MAX_VALUE;
        for (int src : this.alSources) {
            int processed = AL10.alGetSourcei(src, AL10.AL_BUFFERS_PROCESSED);
            if (processed < minProcessed) minProcessed = processed;
        }
        for (int p = 0; p < minProcessed; p++) {
            int unqueued = 0;
            for (int src : this.alSources) unqueued = AL10.alSourceUnqueueBuffers(src);
            if (unqueued != 0) this.freeBuffers.add(unqueued);
        }

        int frameSize = this.audioChannels * 2;
        while (!this.freeBuffers.isEmpty()) {
            this.audioReadBuffer.clear();
            int readBytes = player.readAudio(this.audioReadBuffer, AUDIO_CHUNK);
            if (readBytes <= 0) break;
            int validBytes = readBytes - readBytes % frameSize;
            if (validBytes > 0) {
                this.audioReadBuffer.limit(validBytes);
                int bufferId = this.freeBuffers.poll();
                AL10.alBufferData(bufferId, this.alFormat, this.audioReadBuffer, this.audioSampleRate);
                for (int src : this.alSources) AL10.alSourceQueueBuffers(src, bufferId);
            }
        }

        for (int src : this.alSources) {
            int state = AL10.alGetSourcei(src, AL10.AL_SOURCE_STATE);
            int queued = AL10.alGetSourcei(src, AL10.AL_BUFFERS_QUEUED);
            if (state != AL10.AL_PLAYING && queued > 0) AL10.alSourcePlay(src);
        }
    }

    /** 再生を止めて、デコーダ（{@link VideoPlayer} が実行器で閉じる）と OpenAL の資源を返す。 */
    public void close() {
        if (player.isClosed()) return;
        player.close();
        List<Integer> srcs;
        int[] bufs;
        boolean buffers;
        synchronized (this) {
            srcs = new ArrayList<>(this.alSources);
            bufs = this.alBuffers.clone();
            buffers = this.audioReady;
            this.alSources.clear();
        }
        RenderSystem.recordRenderCall(() -> {
            for (int src : srcs) {
                if (AL10.alIsSource(src)) {
                    AL10.alSourceStop(src);
                    AL10.alSourcei(src, AL10.AL_BUFFER, 0);
                    AL10.alDeleteSources(src);
                }
            }
            if (buffers) {
                for (int b : bufs) {
                    if (b != 0 && AL10.alIsBuffer(b)) AL10.alDeleteBuffers(b);
                }
            }
        });
    }
}
