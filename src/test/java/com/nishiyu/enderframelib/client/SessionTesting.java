package com.nishiyu.enderframelib.client;

/**
 * 試験からセッションを進める口（M6f-7C）。試験では論理の側が呼び手のスレッドで回るので（{@link ClientLogicThreads} の既定）、頼んだ
 * フレームはこの呼び出しの中で確定する。時刻はセッションの最後の時刻から 16 ms ずつ進める（実時間を読まない）。
 */
public final class SessionTesting {
    private SessionTesting() {}

    /** 論理の 1 フレーム（時計・組み立て・確定）を進め、確定したフレームを返す。 */
    public static SessionFrame step(SessionContext session) {
        return step(session, session.nowMs() + 16);
    }

    /** 時刻 {@code nowMs} の論理の 1 フレームを進める。 */
    public static SessionFrame step(SessionContext session, double nowMs) {
        session.requestTick(nowMs, null);
        return session.frame();
    }

    /** Minecraft の描画の合図 1 回。{@link #step} と違い、動かす用の無いページは休んだまま。 */
    public static void gameFrame(SessionContext session, double nowMs) {
        session.seenAt(nowMs);
        session.beginFrame(nowMs, java.util.Map::of);
    }

    /** 読めなかったテンプレート（読めていれば null）。 */
    public static String missingTemplate(SessionContext session) { return session.missingTemplate(); }

    /** 修飾キー（{@code KeyMods}）を押したままにする（0 で離す）。 */
    public static void hold(SessionContext session, int modifiers) { session.input().modifiers = () -> modifiers; }

    /** 論理の側で {@code read} を答える（試験では列はいつも空いている）。 */
    public static <T> T read(SessionContext session, java.util.function.Supplier<T> read) {
        return session.answer(read, () -> {
            throw new IllegalStateException("logic side is busy");
        });
    }

    /** これから開くページのスクリプトを、入っている実行系で動かす（{@code folder} は、残した値を置く所。null なら動かさない）。 */
    public static void scripts(java.nio.file.Path folder) {
        PageScripting.use(folder == null ? null : new PageScripting(PageScriptRuntime.find(), new PageStorage(folder)));
    }

    /**
     * これから作るページを、Minecraft の窓の上に描こうとする（ゲームの中の形）。{@code window} が例外を投げれば、描く準備の失敗になる（描画の入れ物を作れない PC）。
     *
     * @param clock 今の時刻（ミリ秒）
     */
    public static void hostWindow(java.util.function.LongSupplier window, java.util.function.DoubleSupplier clock) { ClientViews.useHost(new ClientViews.Host(window, clock)); }

    /** 描く準備ができない PC にする。 */
    public static void breakTheGpu() { hostWindow(() -> { throw new IllegalStateException("no OpenGL context"); }, () -> 0); }

    /** 窓の無い試験の形に戻す（ページは CPU で描く）。 */
    public static void noHostWindow() { ClientViews.useHost(null); }

    /** ページ {@code session} から見て、サーバーがこのゲームの中で動いている（1 人のワールド）ことにする。 */
    public static void serverIsHere(SessionContext session) {
        try {
            java.lang.reflect.Field here = PageFiles.class.getDeclaredField("serverIsHere");
            here.setAccessible(true);
            here.set(session.files(), (java.util.function.BooleanSupplier) () -> true);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 公開 API のバブリング・取消可能な合成イベントを作る。 */
    public static io.github.bulixengine.web.Event event(io.github.bulixengine.web.Document doc, String type) {
        return doc.getDefaultView().newEvent(type, new io.github.bulixengine.web.EventInit().setBubbles(true).setCancelable(true));
    }

    /** 公開 API のクリック相当（バブリング・取消可能）の合成イベントを作る。 */
    public static io.github.bulixengine.web.Event clickEvent(io.github.bulixengine.web.Document doc) {
        return event(doc, "click");
    }
}
