package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.resource.PageNames;
import com.nishiyu.enderframelib.resource.PageOrigin;
import com.nishiyu.enderframelib.resource.PageProblems;
import com.nishiyu.enderframelib.resource.ProblemKind;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.host.ScriptHost;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Window;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/**
 * 1 つのセッションのページの {@code <script>}（EF12-3。論理の側だけ）。動かすのは、手元のファイルから読んだページ（{@link PageOrigin#OWN}）に、初めから
 * 書いてあったものだけ。サーバーが送ったページ・Java が渡した HTML・後から入れた要素・{@code {{…}}} に入った値は動かさない。
 */
final class PageScripts implements ScriptHost {
    /** 1 つの文書で記録する、違う失敗の数（毎フレーム失敗する受け手が、ログを埋めない）。 */
    private static final int MAX_FAILURES = 20;
    static final String NOT_OWN = "A page has a <script> that does not run. Scripts run only in pages that this game reads by name from the player's own files (a mod, a resource pack "
            + "or the pages folder), not in HTML from a server (/ef open, Ui.datapack, Ui.html) and not in HTML that Java code passes as text";

    private static final String NO_RHINO = "Nothing here can run its scripts. Pages run JavaScript only when the mod Rhino is installed (KubeJS brings it)";
    private static final String NOT_WRITTEN = "a <script> is not the one written in the file, so it does not run. {{…}} cannot be used in it";

    private final PageScripting game;
    private final PageFiles files;
    private final PageProblems problems;
    private final WorkTimes work;
    /** 今の文書にした（これから解析する）本文と、その中で次のスクリプトを探し始める所。 */
    private SourcedText page = SourcedText.NONE;
    private String source = "";
    private int next;
    private @Nullable Running running;
    private volatile boolean keepsNothing;
    private final PageConsole console = new PageConsole(this);

    PageScripts(PageScripting game, PageFiles files, PageProblems problems, WorkTimes work) {
        this.game = game;
        this.files = files;
        this.problems = problems;
        this.work = work;
    }

    /** セッションのページのスクリプト。ゲームの用意が無ければ（試験など）null。 */
    static @Nullable PageScripts of(PageFiles files, PageProblems problems, WorkTimes work) {
        PageScripting game = PageScripting.current();
        return game == null ? null : new PageScripts(game, files, problems, work);
    }

    PageConsole console() { return console; }

    boolean hasRuntime() { return game.runtime != null; }

    boolean canType() { return hasRuntime() && files.origin() == PageOrigin.OWN; }

    /** 開発ツールで打ったコード（{@link #canType} のときだけ）。スクリプトの無いページなら、ここで実行の場を作る。 */
    void type(Window window, String code, @Nullable Element chosen) { realm(window).type(code, chosen); }

    /** このページのスクリプトが残す値は、ページを閉じたら忘れる。前に残した値も見せない（{@link SessionContext#steer}）。 */
    void keepNothing() { keepsNothing = true; }

    /** 実行系があるときだけ、エンジンにスクリプトを渡させる（渡させると、解析がスクリプトごとに止まる）。 */
    void into(View.Builder view) { if (game.runtime != null) view.scripts(this); }

    /** これから {@code page} を解析する（{@link PageFiles#opened} の後）。 */
    void opened(SourcedText page) {
        this.page = page;
        source = page.text().replace("\r\n", "\n"); // 解析器も、改行を揃えてから読む
        next = 0;
        console.opened(String.valueOf(page.at()));
        if (game.runtime == null && page.origin() == PageOrigin.OWN && source.contains("<script")) {
            problems.add(ProblemKind.SCRIPT, "", NO_RHINO, page.at(), 0);
            game.tellOnce("The page " + page.at() + " has a <script>. " + NO_RHINO);
        }
    }

    /** サーバーが送ったページを映した。その中のスクリプトは、エンジンが渡してこない（解析は別の文書でする）。 */
    void served(String html) { if (html.contains("<script")) notOwn(); }

    private void notOwn() {
        problems.add(ProblemKind.SCRIPT, "", NOT_OWN);
        game.tellOnce(NOT_OWN);
    }

    /** 文書が外れた（次の文書の前と、閉じるとき）: 残っている受け手とタイマーも、もう動かない。 */
    void closed() {
        if (running != null) running.open = false;
        running = null;
    }

    @Override
    public void runScript(Window window, Script script) {
        if (files.origin() != PageOrigin.OWN) {
            notOwn();
            return;
        }
        String at = String.valueOf(page.at());
        boolean file = script.src() != null;
        int line = file ? source.contains(script.src()) ? 1 : 0 : lineOf(script.text());
        if (line == 0) {
            problems.add(ProblemKind.SCRIPT, "", NOT_WRITTEN, at, 0);
            EnderFrameLib.LOGGER.error("[EnderFrameLib] {}: {}", at, NOT_WRITTEN);
            return;
        }
        if (file) files.script(script.src());
        realm(window).run(script.text(), file ? PageNames.from(page.at(), script.src()) : at, line);
    }

    private PageScriptRealm realm(Window window) {
        if (running == null) running = new Running();
        if (running.realm == null) running.realm = work.timed(WorkPart.SCRIPT, "Rhino", () -> game.runtime.open(window, running)); // 初めの 1 度は、クラスを読むので長い
        return running.realm;
    }

    /** ページに書いてあるスクリプト {@code text} の 1 行目が、ページの何行目か（1 から。ページに無ければ 0）。 */
    private int lineOf(String text) {
        for (int at = next; (at = source.indexOf(text, at)) >= 0; at++) {
            int end = at + text.length();
            if (at == 0 || source.charAt(at - 1) != '>' || !source.regionMatches(true, end, "</script", 0, 8)) continue;
            next = end;
            return 1 + (int) source.substring(0, at).chars().filter(c -> c == '\n').count();
        }
        return 0;
    }

    /** 文書 1 つの実行の場と、それに答える側。 */
    private final class Running implements PageScriptHost {
        private final Set<String> failures = new HashSet<>();
        private @Nullable PageScriptRealm realm;
        private boolean open = true;

        /** 途中でサーバーの扱いになったページ（{@link PageFiles#servedByServer}・サーバーのパックの CSS）でも、受け手とタイマーを止める。 */
        @Override
        public boolean allowed() { return open && files.origin() == PageOrigin.OWN; }

        @Override
        public void failed(String message, String file, int line) {
            String place = place(file, line), text = place + ": " + message;
            console.add(ConsoleLevel.ERROR, message, place, List.of());
            if (file.equals(TYPED)) return; // 打った人が、答えとして見る
            problems.add(ProblemKind.SCRIPT, "", message, file, line);
            if (failures.size() < MAX_FAILURES && failures.add(text)) EnderFrameLib.LOGGER.error("[EnderFrameLib] a page script failed: {}", text);
        }

        @Override
        public void log(ConsoleLevel level, String text, List<Element> elements, String file, int line) {
            console.add(level, text, place(file, line), elements);
            if (level != ConsoleLevel.ANSWER) EnderFrameLib.LOGGER.info("[{}] {}", page.at(), text.length() > PageConsole.LONGEST ? text.substring(0, PageConsole.LONGEST) + "…" : text);
        }

        private static String place(String file, int line) { return file.equals(TYPED) ? "" : file + (line > 0 ? ":" + line : ""); }

        @Override public void clearLog() { console.clear(); }

        @Override public WorkTimes work() { return work; }

        @Override
        public KeptValues storage() { return game.storage.of(keepsNothing ? null : page.at()); }
    }
}
