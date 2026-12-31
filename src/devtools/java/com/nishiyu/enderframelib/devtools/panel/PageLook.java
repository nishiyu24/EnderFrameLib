package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionFrame;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.page.ElementFacts;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageCheck;
import com.nishiyu.enderframelib.devtools.page.PageChanges;
import com.nishiyu.enderframelib.devtools.tree.Branches;
import com.nishiyu.enderframelib.devtools.tree.Outline;
import io.github.bulixengine.host.ElementHandle;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import org.jetbrains.annotations.Nullable;

/** 頁 1 枚を見る（EF13-12）。頁は変わったときだけ、間を空けて読み、読むのは頁の論理の側。 */
final class PageLook implements Look {
    final SessionContext session;
    private final OpenPage page;
    private final PanelProblems problems;
    private final StyleTab styles;
    private final Branches<ElementHandle> tree = new Branches<>();
    private @Nullable PageChanges changes;
    /** 枝がある頁の版。 */
    private int version = -1;
    private boolean asking, stale = true, now = true;
    private long readAt;
    private @Nullable ElementHandle pointed, factsOf;
    private @Nullable ElementFacts facts;
    private @Nullable SessionFrame factsFrame;
    private boolean askingFacts;
    private long factsAt;
    /** 要素のことを読んだときの、ファイルの版（絵の変わらない書き替えもある）。 */
    private int factsVersion;

    PageLook(SessionContext session, PanelProblems problems, StyleTab styles) {
        this.session = session;
        this.problems = problems;
        this.styles = styles;
        page = new OpenPage(session);
    }

    @Override public String id() { return session.sessionId(); }

    @Override public Branches<ElementHandle> tree() { return tree; }

    /** 画面の要素を選んだ。 */
    void show(ElementHandle at) { tree.show(at); }

    @Override
    public void read(long time) {
        readTree(time);
        readFacts(time);
    }

    private void readTree(long time) {
        if (changes == null) changes = new PageChanges(session);
        if (changes.take()) stale = true;
        if (session.documentVersion() != version) { // 頁を初めから読み直した: 前の頁の枝と要素は、もう無い
            version = session.documentVersion();
            tree.forgetOpen();
            stale = true;
        }
        if (tree.takeChange()) stale = now = true;
        if (!stale || asking || !now && time - readAt < EVERY_MS) return;
        stale = now = false;
        asking = true;
        readAt = time;
        ElementHandle to = tree.takeReveal();
        int folds = tree.folds();
        page.outline(tree.open(), to).whenComplete((got, e) -> ClientLogicThreads.toGame(() -> {
            asking = false;
            if (got != null) tree.read(got, folds, to);
            else if (!(e instanceof CancellationException)) DevTools.LOGGER.warn("could not read the elements of {}", id(), e);
        }));
    }

    private void readFacts(long time) {
        ElementHandle of = tree.chosen();
        if (of == null || askingFacts) return;
        SessionFrame frame = session.frame();
        int written = session.files().version();
        if (of.equals(factsOf) && (frame == factsFrame && written == factsVersion || time - factsAt < EVERY_MS)) return;
        factsVersion = written;
        askingFacts = true;
        factsAt = time;
        factsFrame = frame;
        page.facts(of).whenComplete((got, e) -> ClientLogicThreads.toGame(() -> {
            askingFacts = false;
            if (!of.equals(tree.chosen())) return;
            factsOf = of;
            facts = got == null ? null : got.orElse(null);
            if (facts == null) tree.choose(null); // もう頁に無い
        }));
    }

    @Override
    @SuppressWarnings("unchecked") // この木の行は、全てこの頁の要素
    public void press(Outline.Row<?> row, boolean fold) { tree.press((Outline.Row<ElementHandle>) row, fold); }

    @Override public void over(@Nullable Object at) { pointed = (ElementHandle) at; }

    @Override public @Nullable PageMarks.Spot chosen() { return tree.chosen() == null ? null : new PageMarks.OnPage(session, tree.chosen()); }

    @Override public @Nullable PageMarks.Spot pointed() { return pointed == null || pointed.equals(tree.chosen()) ? null : new PageMarks.OnPage(session, pointed); }

    private @Nullable ElementFacts facts() { return tree.chosen() != null && tree.chosen().equals(factsOf) ? facts : null; }

    @Override
    public List<Map<String, String>> details(String part) {
        ElementFacts of = facts();
        if (tree.chosen() == null) return Details.note("enderframelib_devtools.panel.choose");
        if (of == null) return Details.note("enderframelib_devtools.panel.reading");
        if (part.equals("attributes")) return Details.attributes(of);
        if (part.equals("box")) return of.report() == null ? Details.note("enderframelib_devtools.panel.not_shown") : List.of();
        PageCheck check = problems.check(page);
        return styles.rows(session, tree.chosen(), check != null, () -> Details.style(of, check, styles));
    }

    @Override public @Nullable Map<String, String> box() { return facts() == null || facts().report() == null ? null : Details.box(facts().report()); }

    @Override
    public void rest() {
        if (changes != null) changes.close();
        changes = null;
        pointed = null;
    }

    /** 頁の変化を待っているか（試験）。 */
    boolean watches() { return changes != null; }
}
