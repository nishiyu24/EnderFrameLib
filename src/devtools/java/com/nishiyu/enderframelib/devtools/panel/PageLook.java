package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionFrame;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.devtools.page.ElementFacts;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import com.nishiyu.enderframelib.devtools.page.PageCheck;
import com.nishiyu.enderframelib.devtools.page.PageLayers;
import com.nishiyu.enderframelib.devtools.page.PageChanges;
import com.nishiyu.enderframelib.devtools.tree.Branches;
import com.nishiyu.enderframelib.devtools.tree.Outline;
import io.github.bulixengine.host.ElementHandle;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import org.jetbrains.annotations.Nullable;

/** ページ 1 枚を見る（EF13-12）。ページは変わったときだけ、間を空けて読み、読むのはページの論理の側。 */
final class PageLook implements Look {
    /** 動き続けるページの重なりを、読み直す間隔。 */
    private static final long LAYERS_EVERY_MS = 1_000;

    final SessionContext session;
    private final OpenPage page;
    private final PanelProblems problems;
    private final StyleTab styles;
    private final HtmlTab html;
    private final Branches<ElementHandle> tree = new Branches<>();
    private @Nullable PageChanges changes;
    /** 枝があるページの版。 */
    private int version = -1;
    private boolean asking, stale = true, now = true;
    private long readAt;
    private @Nullable ElementHandle pointed, factsOf;
    private @Nullable ElementFacts facts;
    private @Nullable SessionFrame factsFrame;
    private boolean askingFacts;
    private long factsAt;
    private @Nullable PageLayers layers;
    private @Nullable SessionFrame layersFrame;
    private boolean askingLayers;
    private long layersAt;
    /** 要素のことを読んだときの、ファイルの版（絵の変わらない書き替えもある）。 */
    private int factsVersion;

    PageLook(SessionContext session, PanelProblems problems, StyleTab styles, HtmlTab html) {
        this.session = session;
        this.problems = problems;
        this.styles = styles;
        this.html = html;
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
        if (session.documentVersion() != version) { // ページを初めから読み直した: 前のページの枝と要素は、もう無い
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
            if (facts == null) tree.choose(null); // もうページに無い
        }));
    }

    /** 要素の重なり（図を出している間、毎フレーム呼ぶ。ページが描き替わったときだけ読み直す。まだ読めていなければ null）。 */
    @Nullable PageLayers layers(long time) {
        SessionFrame frame = session.frame();
        if (askingLayers || frame == layersFrame || layers != null && time - layersAt < LAYERS_EVERY_MS) return layers;
        askingLayers = true;
        layersAt = time;
        layersFrame = frame;
        page.layers().whenComplete((got, e) -> ClientLogicThreads.toGame(() -> {
            askingLayers = false;
            if (got != null) layers = got;
            else if (!(e instanceof CancellationException)) DevTools.LOGGER.warn("could not read the layers of {}", id(), e);
        }));
        return layers;
    }

    @Override
    @SuppressWarnings("unchecked") // この木の行は、全てこのページの要素
    public void press(Outline.Row<?> row, boolean fold) { tree.press((Outline.Row<ElementHandle>) row, fold); }

    @Override public void over(@Nullable Object at) { pointed = (ElementHandle) at; }

    @Override public @Nullable PageMarks.Spot chosen() { return tree.chosen() == null ? null : new PageMarks.OnPage(session, tree.chosen()); }

    @Override public @Nullable PageMarks.Spot pointed() { return pointed == null || pointed.equals(tree.chosen()) ? null : new PageMarks.OnPage(session, pointed); }

    /** 選んだ要素の名前（{@code button#buy}。まだ分からなければ空）。 */
    String chosenName() { return facts() == null ? "" : facts().node().selector(); }

    private @Nullable ElementFacts facts() { return tree.chosen() != null && tree.chosen().equals(factsOf) ? facts : null; }

    @Override
    public List<Map<String, String>> details(String part) {
        ElementFacts of = facts();
        if (tree.chosen() == null) return Details.note("enderframelib_devtools.panel.choose");
        if (of == null) return Details.note("enderframelib_devtools.panel.reading");
        if (part.equals("attributes")) return styles.rows.rows(session, tree.chosen(), part, true, () -> Details.attributes(of, html, styles.rows));
        if (part.equals("box")) return of.report() == null ? Details.note("enderframelib_devtools.panel.not_shown") : List.of();
        PageCheck check = problems.check(page);
        return styles.rows.rows(session, tree.chosen(), part, check != null, () -> Details.style(of, check, styles, html));
    }

    @Override public @Nullable Map<String, String> box() { return facts() == null || facts().report() == null ? null : Details.box(facts().report()); }

    @Override
    public void rest() {
        if (changes != null) changes.close();
        changes = null;
        pointed = null;
    }

    /** ページの変化を待っているか（試験）。 */
    boolean watches() { return changes != null; }
}
