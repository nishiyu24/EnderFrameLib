package com.nishiyu.enderframelib.client;

import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.View;
import io.github.bulixengine.platform.GpuApi;
import io.github.bulixengine.platform.HostGpu;

import java.util.Objects;
import java.util.function.LongSupplier;

/**
 * MOD の画面のセッションのビューを作るエンジン（PUBLIC_API_DESIGN の M6f-7C）。MOD に 1 つの {@link BulixEngine} を持ち、セッションごとに公開の
 * {@link View} を作る。ゲームの中では Minecraft の GL の文脈と共有して描き（{@link #useHostWindow}）、試験とゲームの外は CPU で描く。
 *
 * <p>ビューは時刻を MOD が渡す（{@code manualTime}）。論理の側は呼び手の方式で、MOD のセッションごとの直列の列（{@link SessionLoop}）から
 * 動かす。GPU のビューは Minecraft の描画スレッドで作り、描き、閉じる（{@code HostGpu} の約束）。</p>
 */
public final class ClientViews {
    private static final Object LOCK = new Object();
    /** MOD のエンジン（最初のビューを作るときに作る）。 */
    private static BulixEngine engine;
    /** Minecraft の窓（GLFW の窓の値を返す。null なら CPU で描く）。 */
    private static volatile LongSupplier hostWindow;

    private ClientViews() {}

    /** ゲームの中: これから作るビューを Minecraft の窓の GL の文脈と共有して描く（クライアントの起動のとき）。 */
    public static void useHostWindow(LongSupplier window) {
        hostWindow = Objects.requireNonNull(window, "window");
    }

    /** これから作るビューを GPU で描くか（Minecraft の窓を受けた）。 */
    public static boolean gpu() {
        return hostWindow != null;
    }

    private static BulixEngine engine() {
        synchronized (LOCK) {
            if (engine == null || engine.isClosed()) engine = BulixEngine.builder().build();
            return engine;
        }
    }

    /**
     * 大きさ {@code width × height}（CSS px）・細かさ {@code dpr} の空のビューを作る。{@code configure} で拡張を足す。GPU のビューは
     * Minecraft の描画スレッドから呼ぶ。
     */
    public static View create(int width, int height, float dpr, java.util.function.Consumer<View.Builder> configure) {
        View.Builder b = engine().createView().size(Math.max(1, width), Math.max(1, height)).devicePixelRatio(dpr).manualTime();
        LongSupplier window = hostWindow;
        if (window != null) b.target(BulixEngine.Target.GPU).gpu(GpuApi.GL).hostDevice(HostGpu.openGl(window.getAsLong()));
        configure.accept(b);
        return b.build();
    }

    /** エンジンを閉じる（全てのビューも閉じる。ゲームを終えるとき・試験の後）。 */
    public static void shutdown() {
        synchronized (LOCK) {
            if (engine != null) engine.close();
            engine = null;
        }
    }
}
