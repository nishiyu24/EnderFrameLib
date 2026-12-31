package com.nishiyu.enderframelib.kubejs;

import dev.latvian.mods.kubejs.error.KubeRuntimeException;
import dev.latvian.mods.kubejs.event.EventExit;
import dev.latvian.mods.kubejs.script.KubeJSContext;
import dev.latvian.mods.kubejs.script.SourceLine;
import dev.latvian.mods.rhino.WrappedException;

import java.util.function.Supplier;

/**
 * スクリプトが渡した関数を呼ぶ。失敗は、スクリプトのファイル名と行つきで KubeJS の記録（{@code logs/kubejs/server.log} と {@code /kubejs errors}）へ出し、
 * サーバーの処理は続ける。
 */
final class ScriptCall {
    private final KubeJSContext cx;
    private final String what;
    private final boolean once;
    /** 関数を渡した行。関数の中でなく、答えが違うときに知らせる。 */
    private final SourceLine from;
    private boolean told;

    /**
     * @param what 失敗を知らせるときの、関数の名前
     * @param once tick ごとに呼ぶ関数で、知らせるのは 1 度だけか
     */
    ScriptCall(KubeJSContext cx, String what, boolean once) {
        this.cx = cx;
        this.what = what;
        this.once = once;
        from = SourceLine.of(cx);
    }

    /**
     * スクリプトが呼んだ口の中身。書き間違い（{@link IllegalArgumentException} など）は、呼んだ行つきで投げ直す（そのままでは、KubeJS が行を落とす）。
     */
    static <T> T checked(KubeJSContext cx, Supplier<T> call) {
        try {
            return call.get();
        } catch (IllegalArgumentException | IllegalStateException e) {
            throw new KubeRuntimeException(e.getMessage()).source(SourceLine.of(cx));
        }
    }

    /** スクリプトへの注意。行を渡さない口は、KubeJS が推し量るので、出たり出なかったりする。 */
    static void warn(KubeJSContext cx, String message) { cx.getConsole().warn(message, SourceLine.of(cx), null, null); }

    void run(Runnable function) {
        ask(() -> {
            function.run();
            return true;
        }, false);
    }

    /** 関数の答え。失敗したら {@code otherwise}。 */
    <T> T ask(Supplier<T> function, T otherwise) {
        try {
            return function.get();
        } catch (RuntimeException e) {
            Throwable cause = e;
            while (cause instanceof WrappedException wrapped) cause = wrapped.getWrappedException();
            if (cause instanceof EventExit) return otherwise;
            boolean wrongAnswer = e instanceof IllegalArgumentException;
            if (!(once && told)) cx.getConsole().error("Error in " + what, wrongAnswer ? new KubeRuntimeException(e.getMessage()).source(from) : e);
            told = true;
            return otherwise;
        }
    }
}
