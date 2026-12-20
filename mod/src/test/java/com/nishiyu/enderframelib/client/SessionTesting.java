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
    public static SessionFrame step(SessionContext session, long nowMs) {
        session.requestTick(nowMs, null);
        return session.frame();
    }

    /** 論理の側で {@code read} を答える（試験では列はいつも空いている）。 */
    public static <T> T read(SessionContext session, java.util.function.Supplier<T> read) {
        return session.answer(read, () -> {
            throw new IllegalStateException("logic side is busy");
        });
    }

    /** セッションの文書の根（試験だけが内部の節として読む。M6f-7E で SessionContext#rootNode を消した）。 */
    public static io.github.bulixengine.core.dom.node.HtmlNode root(SessionContext session) {
        return (io.github.bulixengine.core.dom.node.HtmlNode) session.dom();
    }
}
