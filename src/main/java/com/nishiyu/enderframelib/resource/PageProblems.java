package com.nishiyu.enderframelib.resource;

import com.nishiyu.enderframelib.loader.Loader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/**
 * ページ 1 つで起きた、ページを作る人が直せるエラー（EF13-2）。同じものは 1 つにまとめて数える。ページを読み直すと空になる。覚えるだけで、見せるのは
 * DevTools。どのスレッドからでもよい。
 */
public final class PageProblems {
    /** 覚える種類の数の上限。毎回違う文の失敗で、覚える量が増え続けないように。 */
    static final int MOST = 100;
    /** この始まりのクラスは、ページを作る人のものではない。 */
    private static final List<String> NOT_THEIRS = List.of("java.", "javax.", "jdk.", "sun.", "io.github.bulixengine.", "net.minecraft.", "com.mojang.", "com.nishiyu.enderframelib.");

    private record Key(ProblemKind kind, String subject, String detail, @Nullable String file, int line) {}

    private final Map<Key, Integer> found = new LinkedHashMap<>();
    private String lastFailure = "";

    /** エラーを 1 つ数える。初めてのものなら true（呼び手がログに書く）。 */
    public boolean add(ProblemKind kind, String subject, String detail) { return add(kind, subject, detail, null, 0); }

    public synchronized boolean add(ProblemKind kind, String subject, String detail, @Nullable String file, int line) {
        Key key = new Key(kind, subject, detail, file, line);
        Integer before = found.get(key);
        if (before == null && found.size() >= MOST) return false;
        if (before == null || kind != ProblemKind.IMAGE) found.put(key, before == null ? 1 : before + 1); // 無い絵は描くたびに探すので、数えない
        return before == null;
    }

    /** Java のコード {@code subject}（イベントや動作の名前）が失敗した。初めてのものなら true。 */
    public synchronized boolean failed(String subject, Throwable error) {
        StackTraceElement[] trace = error.getStackTrace();
        // 文には URL や入力の値が入りうるので、報告にコピーされる /ef debug には、種類と所だけ
        lastFailure = error.getClass().getSimpleName() + (trace.length == 0 ? "" : " at " + trace[0].getFileName() + ":" + trace[0].getLineNumber());
        StackTraceElement at = theirs(trace);
        return add(ProblemKind.CODE, subject, error.toString(), at == null ? null : at.getFileName(), at == null ? 0 : Math.max(0, at.getLineNumber()));
    }

    /** 作る人が直せる所: 作る人のコードのうち、失敗に最も近い行。無ければ、失敗した所。 */
    private static @Nullable StackTraceElement theirs(StackTraceElement[] trace) {
        for (StackTraceElement each : trace) if (!Loader.isLoaderCode(each.getClassName()) && NOT_THEIRS.stream().noneMatch(each.getClassName()::startsWith)) return each;
        return trace.length == 0 ? null : trace[0];
    }

    /** 見つかった順（コピー）。 */
    public synchronized List<PageProblem> list() {
        List<PageProblem> all = new ArrayList<>();
        found.forEach((key, count) -> all.add(new PageProblem(key.kind, key.subject, key.detail, key.file, key.line, count)));
        return all;
    }

    /** 最後に失敗した Java のコードの、例外の種類と所（無ければ空）。ページを読み直しても残る。 */
    public synchronized String lastFailure() { return lastFailure; }

    /** {@code subject} が使えるようになった（無かったファイルを置いた）。 */
    public synchronized void fixed(ProblemKind kind, String subject) { found.keySet().removeIf(key -> key.kind == kind && key.subject.equals(subject)); }

    /** ページを読み直した。 */
    public synchronized void clear() { found.clear(); }
}
