package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.client.renderer.HostGraphics;
import com.nishiyu.enderframelib.client.renderer.SurfaceRetry;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceDetail;
import com.nishiyu.enderframelib.dom.McHostElements;
import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.View;
import io.github.bulixengine.inspect.Inspector;
import io.github.bulixengine.platform.GpuApi;
import io.github.bulixengine.platform.HostGpu;

import java.util.Objects;
import java.util.function.DoubleSupplier;
import java.util.function.LongSupplier;

/**
 * MOD の画面のセッションのビューを作るエンジン（エンジンの計画書 §2.5 の M6f-7C）。MOD に 1 つの {@link BulixEngine} を持ち、セッションごとに公開の
 * {@link View} を作る。ゲームの中では Minecraft の GL の文脈と共有して描き（{@link #useHostWindow}）、試験とゲームの外は CPU で描く。
 *
 * <p>ビューは時刻を MOD が渡す（{@code manualTime}）。論理の側は呼び手の方式で、MOD のセッションごとの直列の列（{@link SessionLoop}）から
 * 動かす。GPU のビューは Minecraft の描画スレッドで作り、描き、閉じる（{@code HostGpu} の約束）。</p>
 *
 * <p>Minecraft の上に描く準備ができない PC でも、例外は投げない（EF1-19）: ページを動かすだけのビューを作り、描く所には理由を出す
 * （{@link #cannotDraw}）。26.2 からの Minecraft で Vulkan を選んだときと同じ形。</p>
 */
public final class ClientViews {
    private static final Object LOCK = new Object();
    /** エンジンと、それに渡した動画の口。 */
    /** @param faintest これより小さく映るワールドの画面は描かない（{@link PageMemory} が、画素のメモリの空きで決める） */
    private record Running(BulixEngine engine, com.nishiyu.enderframelib.client.media.OsVideoDecoder videos, double faintest) {}

    /** MOD のエンジン（最初のビューを作るときに作る）。 */
    private static Running running;
    /** 閉じ始めて閉じ終えていないエンジン（閉じる待ちが割り込まれた。次の {@link #shutdown} が続きを閉じる。{@link #LOCK} で守る。M6f-7H-7B）。 */
    private static final java.util.List<BulixEngine> CLOSING = new java.util.ArrayList<>();
    /** 作業スレッドの数（null ならエンジンの既定。起動引数 {@code -Denderframe.threads=N} をクライアントの起動が渡す）。 */
    private static volatile Integer workerThreads;
    /**
     * 作ったビューとその画像の口（閉じたものは読むときに外す。計測器が全てのビューの段を集める。M6f-7F。資源パックの再読込を画像の口へ
     * 知らせる。M6f-7G-1）。
     */
    private static final java.util.Map<View, Live> LIVE = new java.util.WeakHashMap<>();

    /** @param cannotDraw 描く準備に失敗したので、動かすだけのビューか */
    private record Live(com.nishiyu.enderframelib.client.media.McImages images, boolean cannotDraw) {}

    /** 全てのページが分け合う画像: 資源パックの物と、サーバーに頼んだ物。 */
    private record SharedImages(com.nishiyu.enderframelib.client.media.PackImages pack, com.nishiyu.enderframelib.client.media.ServerImages server) {}
    private static final SharedImages IMAGES = new SharedImages(new com.nishiyu.enderframelib.client.media.PackImages(ClientViews::resourceBytes), new com.nishiyu.enderframelib.client.media.ServerImages());
    /** ビューを共有して描く Minecraft の窓（null なら CPU で描く）。 */
    private static volatile @org.jetbrains.annotations.Nullable Host host;

    /** Minecraft の窓と、その上に描く準備に失敗したか（ビューを作る Minecraft のスレッドだけが使う）。 */
    static final class Host {
        /** GLFW の窓の値を返す。 */
        private final LongSupplier window;
        private final DoubleSupplier clock;
        /** 失敗したら、間を空けて試し直す。GPU のメモリの不足のように、後で直る失敗もある。 */
        private SurfaceRetry retry = new SurfaceRetry();

        Host(LongSupplier window, DoubleSupplier clock) {
            this.window = Objects.requireNonNull(window, "window");
            this.clock = clock;
        }
    }

    private ClientViews() {}

    /** ゲームの中: これから作るビューを Minecraft の窓の GL の文脈と共有して描く（クライアントの起動のとき）。 */
    public static void useHostWindow(LongSupplier window) { useHost(new Host(window, ClientFrameClock::now)); }

    static void useHost(@org.jetbrains.annotations.Nullable Host host) { ClientViews.host = host; }

    /** 次に作るエンジンの作業スレッドの数（クライアントの起動のとき。以前はプロセスの既定の池の設定を書き換えていた。M6f-7E）。 */
    public static void workerThreads(int threads) {
        if (threads < 1) throw new IllegalArgumentException("threads < 1: " + threads);
        workerThreads = threads;
    }

    /** これから作るビューを GPU で描くか（Minecraft の窓を受け、Minecraft が OpenGL で描いている）。 */
    public static boolean gpu() {
        return host != null && HostGraphics.openGl();
    }

    /** {@code view} は、描く準備に失敗したので、動くだけで描けないか（描く側は、代わりに理由を出す。EF1-19）。 */
    public static boolean cannotDraw(View view) {
        synchronized (LOCK) {
            Live live = LIVE.get(view);
            return live != null && live.cannotDraw;
        }
    }

    private static BulixEngine engine() {
        synchronized (LOCK) {
            if (running == null || running.engine.isClosed()) {
                var videos = new com.nishiyu.enderframelib.client.media.OsVideoDecoder();
                // MOD の独自要素（mc-*）は全てのビューの既定の拡張（M6f-7E。以前はビューごとに足し、ビューの外の文書のために global へも入れた）
                // Minecraft だけが描く中身（書体・アイテム・エンティティ）は全てのビューの既定。セッションのビューは場面を引くセッションを持つ拡張に替える（M6f-7F）
                BulixEngine.Builder b = BulixEngine.builder().videoDecoder(videos).extension(() -> new McHostElements(new com.nishiyu.enderframelib.client.renderer.McContent(null)));
                Integer threads = workerThreads;
                if (threads != null) b.workerThreads(threads);
                running = new Running(b.build(), videos, SurfaceDetail.FAINTEST);
                videos.dropOldCopies();
            }
            return running.engine;
        }
    }

    /**
     * 大きさ {@code width × height}（CSS px）・細かさ {@code dpr} の空のビューを作る。{@code configure} で拡張を足す（描く準備に失敗したら、もう 1 度
     * 呼ぶ）。GPU のビューは Minecraft の描画スレッドから呼ぶ。
     *
     * @param names ページに書いてある画像の名前の読み方（{@link PageFiles#images}）
     */
    public static View create(int width, int height, float dpr, com.nishiyu.enderframelib.client.media.ImageNames names, java.util.function.Consumer<View.Builder> configure) {
        Host on = gpu() ? host : null;
        if (on == null) return open(width, height, dpr, names, configure, null, false);
        double now = on.clock.getAsDouble();
        if (!on.retry.due(on, now)) return open(width, height, dpr, names, configure, null, true);
        try {
            View view = open(width, height, dpr, names, configure, on.window, false);
            on.retry = new SurfaceRetry();
            return view;
        } catch (RuntimeException | LinkageError e) {
            View view;
            try {
                view = open(width, height, dpr, names, configure, null, true);
            } catch (RuntimeException | LinkageError again) { // 描く準備のせいではなかった
                if (again != e) e.addSuppressed(again);
                throw e;
            }
            if (on.retry.failed(on, now, e)) {
                EnderFrameLib.LOGGER.error("[EnderFrameLib] could not prepare drawing on Minecraft's OpenGL; pages work but cannot be shown until it succeeds", e);
            }
            return view;
        }
    }

    /**
     * @param window     この窓の上に描く（null なら CPU で描く）
     * @param cannotDraw {@link #cannotDraw}
     */
    private static View open(int width, int height, float dpr, com.nishiyu.enderframelib.client.media.ImageNames names, java.util.function.Consumer<View.Builder> configure,
                             @org.jetbrains.annotations.Nullable LongSupplier window, boolean cannotDraw) {
        // HTTP と資源パックの画像はビューごとの画像の口（M6f-7G-1。以前は global の文脈の固有サイズの解決と SVG の取得元）
        com.nishiyu.enderframelib.client.media.McImages images = new com.nishiyu.enderframelib.client.media.McImages(IMAGES.pack, IMAGES.server, names);
        View view;
        for (int attempt = 0; ; attempt++) {
            BulixEngine e = engine();
            try {
                view = build(e, width, height, dpr, images, configure, window);
                break;
            } catch (IllegalStateException ex) {
                // 組み立てている間に終了がこのエンジンを閉じた（M6f-7H-7B）: 閉じたエンジンの上には作らず、新しいエンジンで作り直す
                if (!e.isClosed() || attempt > 0) throw ex;
            }
        }
        images.attach(view);
        synchronized (LOCK) {
            LIVE.put(view, new Live(images, cannotDraw));
        }
        if (HostStageTimes.GAME.enabled()) Inspector.of(view).profile(true); // 計測の途中で作ったビューも測る
        return view;
    }

    private static View build(BulixEngine e, int width, int height, float dpr, com.nishiyu.enderframelib.client.media.McImages images,
                              java.util.function.Consumer<View.Builder> configure, @org.jetbrains.annotations.Nullable LongSupplier window) {
        View.Builder b = e.createView().size(Math.max(1, width), Math.max(1, height)).devicePixelRatio(dpr).manualTime()
                .images(images)
                .videos(true) // <video> はエンジンの標準の再生（復号は MOD の口。M6f-7G-3）。HTTP の画像は MOD の画像の口が引く
                .resources(ClientViews::resourceText)
                .i18n(ClientLocalEnvProvider::translateKey); // {{i18n:…}} はゲームの言語で訳す（M6f-7F。以前は global の文脈の欄）
        if (window != null) {
            long shared = window.getAsLong();
            b.target(BulixEngine.Target.GPU).gpu(GpuApi.GL).hostDevice(HostGpu.openGl(shared));
        }
        configure.accept(b);
        return b.build();
    }

    /** 今開いている MOD のビュー（コピー）。 */
    public static java.util.List<View> live() {
        synchronized (LOCK) {
            LIVE.keySet().removeIf(View::isClosed);
            return java.util.List.copyOf(LIVE.keySet());
        }
    }

    /** ビューの画像の口（閉じて忘れていれば null）。 */
    static com.nishiyu.enderframelib.client.media.@org.jetbrains.annotations.Nullable McImages images(View view) {
        synchronized (LOCK) {
            Live live = LIVE.get(view);
            return live == null ? null : live.images;
        }
    }

    /** 開いている全てのビューの画像の口（コピー）。 */
    private static java.util.List<com.nishiyu.enderframelib.client.media.McImages> openImages() {
        synchronized (LOCK) {
            LIVE.keySet().removeIf(View::isClosed);
            return LIVE.values().stream().map(Live::images).toList();
        }
    }

    /** エンジンが持つ画素の量の合計（分け合う画像を含む。まだエンジンが無ければ null）。 */
    public static io.github.bulixengine.host.@org.jetbrains.annotations.Nullable ResourceUsage usage() {
        Running r = current();
        return r == null ? null : r.engine.budget().usage();
    }

    /** ワールドの画面を描かなくなる大きさ（窓の高さに対する、長い辺の割合）。 */
    public static double faintest() {
        Running r = current();
        return r == null ? SurfaceDetail.FAINTEST : r.faintest;
    }

    static void faintest(double share) {
        synchronized (LOCK) {
            if (running != null) running = new Running(running.engine, running.videos, share);
        }
    }

    /** 描き直すときだけ要る層と、使っていない書体のファイルを返させる（{@link PageMemory#trim}）。まだエンジンが無ければ何もせず false。 */
    static boolean trim() {
        Running r = current();
        if (r != null) r.engine.budget().trim();
        return r != null;
    }

    private static @org.jetbrains.annotations.Nullable Running current() {
        synchronized (LOCK) {
            return running == null || running.engine.isClosed() ? null : running;
        }
    }

    /**
     * 資源パックを読み直した: 画像の覚えを捨て、開いている全てのビューの画像の要素を組み直す（以前は global の画像の橋の覚えを
     * 捨てていた。M6f-7G-1）。
     */
    public static void resourcesReloaded() {
        java.util.List<com.nishiyu.enderframelib.client.media.McImages> open = openImages();
        IMAGES.pack.forget();
        Running r = current();
        if (r != null) r.videos.resourcesReloaded();
        com.nishiyu.enderframelib.client.media.WebImages.forget();
        for (var images : open) images.resourcesReloaded();
        // 保つ層と使っていない書体のファイルを返す（次に描く・使うときに作り直す。以前は内部の LoadedFace#releaseIdle を直に呼んだ。M6f-7G-4）
        PageMemory.trim();
    }

    /** 覚えている資源パックの画像を忘れる: 次に引くページが、ファイルから読み直す。 */
    public static void forgetPackImages() { IMAGES.pack.forget(); }

    /** ゲームのフォルダーに置いたファイル {@code names} が替わったか、出来た: 使っているページに引き直させる（EF11-1）。 */
    public static void filesChanged(java.util.Set<String> names) {
        IMAGES.pack.forget(names);
        Running r = current();
        if (r != null) r.videos.resourcesReloaded();
        for (View view : live()) view.invalidate().images();
    }

    /** サーバーに頼んだ画像（EF11-5）。 */
    public static com.nishiyu.enderframelib.client.media.ServerImages serverImages() { return IMAGES.server; }

    /** 前に渡された画像が、サーバーで替わった: 使っているページに引き直させる。 */
    public static void serverImageChanged() { for (View view : live()) view.invalidate().images(); }

    /** 外部のメディアの許可が変わった: 開いているページで出なかった画像と動画を、引き直す（EF5-3）。 */
    public static void mediaAllowanceChanged() {
        java.util.List<com.nishiyu.enderframelib.client.media.McImages> open = openImages();
        com.nishiyu.enderframelib.client.media.WebImages.forgetFailures();
        for (var images : open) images.allowanceChanged();
    }

    /** {@code <link href>}・{@code @import} の本文（MOD の資源の名前。無ければ null でエンジンの既定の解決へ回す）。ページのビューは {@link PageFiles#style} に替える。 */
    private static String resourceText(String name) {
        String text = com.nishiyu.enderframelib.resource.McResourceText.read(name).text();
        return text.isEmpty() ? null : text;
    }

    /**
     * 画像の資源（{@code 名前空間:パス}）の中身。ゲームのフォルダーに置いた物か、Minecraft の資源パックから読む（無い・読めない・ゲームの外なら null）。
     */
    private static byte[] resourceBytes(String name) {
        byte[] placed = com.nishiyu.enderframelib.resource.McResourceText.folder().bytes(name, io.github.bulixengine.extension.EncodedImage.MAX_BYTES);
        if (placed != null) return placed;
        net.minecraft.resources.ResourceLocation loc = net.minecraft.resources.ResourceLocation.tryParse(name);
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        if (loc == null || mc == null) return null;
        var res = mc.getResourceManager().getResource(loc);
        if (res.isEmpty()) return null;
        try (java.io.InputStream in = res.get().open()) {
            byte[] bytes = in.readNBytes(io.github.bulixengine.extension.EncodedImage.MAX_BYTES + 1);
            return bytes.length > io.github.bulixengine.extension.EncodedImage.MAX_BYTES ? null : bytes;
        } catch (java.io.IOException e) {
            return null;
        }
    }

    /**
     * エンジンを閉じる（全てのビューも閉じる。ゲームを終えるとき〈GL の文脈が有効な描画スレッドから〉・試験の後）。
     *
     * <p>閉じる相手は錠の中で決め、錠の外で閉じる（M6f-7H-7B）。ビューを閉じる側はそのビューの論理の側の仕事が終わるのを待つので、
     * 錠を持ったまま待つと、論理の側の仕事（ワーカーのスレッドの上のセッションの仕事・寿命の知らせ）が {@link #live}・{@link #create} で錠を
     * 待って互いに止まった。閉じている間に頼まれた {@link #create} は新しいエンジンで作る。閉じる待ちが割り込まれたら
     * {@link IllegalStateException} を投げ（ビューは閉じた印のまま）、次の呼び出しが続きを閉じる。</p>
     */
    public static void shutdown() {
        java.util.List<BulixEngine> targets;
        synchronized (LOCK) {
            if (running != null) {
                CLOSING.add(running.engine);
                running = null;
            }
            targets = java.util.List.copyOf(CLOSING);
        }
        RuntimeException failure = null;
        for (BulixEngine target : targets) {
            try {
                target.close(); // 割り込まれたら投げ、CLOSING に残す
                synchronized (LOCK) {
                    CLOSING.remove(target);
                }
            } catch (RuntimeException e) {
                if (failure == null) failure = e;
                else failure.addSuppressed(e);
            }
        }
        synchronized (LOCK) {
            LIVE.keySet().removeIf(View::isClosed);
        }
        if (failure != null) throw failure;
    }
}
