package com.nishiyu.enderframelib.client.script;

import com.nishiyu.enderframelib.client.ClientViews;
import com.nishiyu.enderframelib.client.ConsoleLevel;
import com.nishiyu.enderframelib.client.KeptValues;
import com.nishiyu.enderframelib.client.PageScriptHost;
import com.nishiyu.enderframelib.client.PageScriptRealm;
import com.nishiyu.enderframelib.client.PageStorage;
import com.nishiyu.enderframelib.client.WorkTimes;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.EventInit;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** スクリプトのあるページ 1 つ（試験。どのページで動かすかの判定は通らない）。 */
final class ScriptedPage implements PageScriptHost, AutoCloseable {
    private static final RhinoPages RHINO = new RhinoPages();

    final List<String> log = new ArrayList<>(), places = new ArrayList<>(), failures = new ArrayList<>();
    boolean allowed = true;
    private final KeptValues kept = new PageStorage(Path.of("not-written")).of("test:page.html");
    private final View view;
    private PageScriptRealm realm;
    private double now;
    final WorkTimes work = new WorkTimes();

    ScriptedPage(String html) {
        view = ClientViews.create(300, 200, 1f, name -> name, b -> b.scripts((window, script) -> {
            if (realm == null) realm = RHINO.open(window, this);
            realm.run(script.text(), "page.html", 1);
        }));
        view.load(html);
        frames(1);
    }

    /** {@code code} の値を文字で返す（投げたら {@code !} と訳）。 */
    static String value(String code) {
        try (ScriptedPage page = new ScriptedPage("<p id=x class='a b'>text</p><script>try { console.log(String(" + code + ")); } catch (e) { console.log('! ' + e); }</script>")) {
            return page.failures.isEmpty() ? String.join("\n", page.log) : "failed " + page.failures;
        }
    }

    @Override public boolean allowed() { return allowed; }
    @Override public void failed(String message, String file, int line) { failures.add(file + ":" + line + ": " + message); }
    @Override public void log(ConsoleLevel level, String text, List<Element> elements, String file, int line) {
        log.add(text);
        places.add(file + ":" + line);
    }

    @Override public void clearLog() { log.clear(); }
    @Override public KeptValues storage() { return kept; }
    @Override public WorkTimes work() { return work; }

    /** 開発ツールで {@code code} を打つ（{@code chosen} は、選んでいる要素の id）。答えと出力と失敗の行。 */
    List<String> type(String code, String chosen) {
        log.clear();
        failures.clear();
        view.post(w -> {
            if (realm == null) realm = RHINO.open(w, this);
            realm.type(code, chosen == null ? null : w.getDocument().getElementById(chosen));
        });
        List<String> all = new ArrayList<>(log);
        all.addAll(failures);
        return all;
    }

    /** まだ使われている受け手の数。 */
    int callbacks() { return ((RhinoRealm) realm).callbacks(); }

    void frames(int count) { for (int i = 0; i < count; i++) view.stepLogic(now += 16); }

    <T> T read(Function<Document, T> read) {
        List<T> out = new ArrayList<>();
        view.post(w -> out.add(read.apply(w.getDocument())));
        return out.getFirst();
    }

    String text(String id) { return read(d -> d.getElementById(id).getTextContent()); }

    void click(String id) {
        read(d -> d.getElementById(id).dispatchEvent(d.getDefaultView().newEvent("click", new EventInit().setBubbles(true).setCancelable(true))));
    }

    @Override public void close() { view.close(); }
}
