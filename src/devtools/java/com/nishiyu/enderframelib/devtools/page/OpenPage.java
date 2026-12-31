package com.nishiyu.enderframelib.devtools.page;

import com.nishiyu.enderframelib.client.ClientFrameClock;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.ConsoleElement;
import com.nishiyu.enderframelib.client.ConsoleLevel;
import com.nishiyu.enderframelib.client.PageConsole;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionKind;
import com.nishiyu.enderframelib.devtools.tree.Outline;
import com.nishiyu.enderframelib.loader.Loader;
import com.nishiyu.enderframelib.resource.PageOrigin;
import com.nishiyu.enderframelib.resource.PageProblem;
import com.nishiyu.enderframelib.resource.ProblemKind;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.inspect.Inspector;
import io.github.bulixengine.web.DOMException;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLInputElement;
import io.github.bulixengine.web.HTMLSelectElement;
import io.github.bulixengine.web.HTMLTextAreaElement;
import io.github.bulixengine.web.Node;
import io.github.bulixengine.web.NodeList;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import org.jetbrains.annotations.Nullable;

/**
 * 開いているページ 1 枚。ページの一覧・要素の木・規則とボックス・値を答えるのは、ここだけ: パネル・ページの試験・AI のツールは、別々にページを読まない。どのスレッドから
 * 呼んでもよく、答えは全て値のコピー。木と要素の答えは、先に頼んだ仕事（入力など）をページが済ませた後のもので、答える前にページが閉じたら取り消しになる。
 */
public final class OpenPage {
    /**
     * ページの一覧の 1 行。
     *
     * @param id      セッションの ID
     * @param kind    文書がどこのものか
     * @param origin  ページのファイルがどこから来たか
     * @param width   ページの幅（CSS px）
     * @param height  ページの高さ（CSS px）
     * @param density 1 CSS px を描いた画素の数（まだ描いていなければ 0）
     * @param shown   今、映っているか
     */
    public record Summary(String id, SessionKind kind, PageOrigin origin, int width, int height, float density, boolean shown) {}

    /** 大きさ（CSS px）。 */
    public record Extent(int width, int height) {}

    /** セレクターで探して、並べる数。 */
    private static final int MOST_FOUND = 100;

    private final SessionContext session;
    private final WrittenPage.Reader written;

    public OpenPage(SessionContext session) {
        this.session = session;
        written = new WrittenPage.Reader(session);
    }

    public SessionContext session() { return session; }

    /** 開いている全てのページ（ID の順。ページの試験が、画面に出さずに動かしているページと、ツールが自分のために開いたページを除く）。 */
    public static List<OpenPage> all() {
        return ClientWebManager.sessions().stream().filter(s -> !s.steered() && !s.ofTool()).sorted(Comparator.comparing(SessionContext::sessionId)).map(OpenPage::new).toList();
    }

    public static Optional<OpenPage> find(String id) { return Optional.ofNullable(ClientWebManager.getSession(id)).map(OpenPage::new); }

    public Summary summary() {
        return new Summary(session.sessionId(), session.kind(), session.origin(), session.width(), session.height(), session.stats().density(),
                session.stats().shown(ClientFrameClock.now()));
    }

    /** ページの全体（{@code <html>} から）。 */
    public CompletableFuture<PageNode> tree(PageNode.Limits limits) {
        return session.ask(() -> PageNode.of(session.view(), session.dom().getDocumentElement(), limits));
    }

    /** 要素 {@code from} とその中。もうページに無ければ空。 */
    public CompletableFuture<Optional<PageNode>> tree(ElementHandle from, PageNode.Limits limits) {
        return session.ask(() -> element(from).map(el -> PageNode.of(session.view(), el, limits)));
    }

    /** 開いた枝だけを並べた木（{@code open} が null なら、初めて見せる形。{@code reveal} の行が出るように、外の要素を開く）。 */
    public CompletableFuture<Outline<ElementHandle>> outline(@Nullable Set<ElementHandle> open, @Nullable ElementHandle reveal) {
        return session.ask(() -> PageOutline.of(session.view(), session.dom().getDocumentElement(), open, reveal));
    }

    /** 人に見せる名前: ページの題。無ければファイルの名前、それも無ければ ID（待たない。毎フレーム聞いてよい）。 */
    public String name() {
        String title = session.answerOrLast("devtools:title", () -> session.dom().getTitle());
        if (title != null && !title.isBlank()) return title.strip();
        String file = session.files().at();
        return file == null ? session.sessionId() : file.substring(file.lastIndexOf('/') + 1);
    }

    /** 要素 {@code at} の全て。もうページに無ければ空。 */
    public CompletableFuture<Optional<ElementFacts>> facts(ElementHandle at) {
        return session.ask(() -> element(at).map(el -> ElementFacts.of(session.view(), el, value(el), written.page(false).of(el))));
    }

    /** 要素 {@code at} だけに合う CSS のセレクター。もうページに無ければ空。 */
    public CompletableFuture<Optional<String>> selector(ElementHandle at) { return session.ask(() -> element(at).map(Selectors::of)); }

    /** 要素 {@code at} の HTML: 書いてあるまま。ページが作った要素なら、今の姿。もうページに無ければ空。 */
    public CompletableFuture<Optional<String>> html(ElementHandle at) {
        return session.ask(() -> element(at).map(el -> written.page(false).of(el) instanceof WrittenElement in ? in.html() : el.getOuterHTML()));
    }

    /** 今の、要素の重なり。全ての要素を調べるので、毎フレームは頼まない。 */
    public CompletableFuture<PageLayers> layers() { return session.ask(() -> PageLayers.of(session)); }

    /** ページのファイルを読み、エラーを調べる。ファイルを読み直すので、{@link #version} が替わったときだけ頼む。 */
    public CompletableFuture<PageCheck> check() { return session.ask(() -> new PageCheck(session)); }

    /** ページか CSS を読み直すたびに替わる数。 */
    public int version() { return session.files().version(); }

    /** 今のページで起きたエラー（見つかった順。同じ PC で動くサーバーの側の分も。捨てられた CSS は {@link #check} で分かる）。 */
    public List<PageProblem> happened() {
        List<PageProblem> all = new ArrayList<>(session.problems().list());
        String missing = session.missingTemplate();
        if (missing != null) all.add(new PageProblem(ProblemKind.PAGE, missing, "", null, 0, 1));
        UIStateImpl server = Loader.server() == null ? null : UIStateManager.find(session.sessionId());
        if (server != null) all.addAll(server.problems().list());
        return all;
    }

    /**
     * セレクター {@code selector} に合い、すぐ中の文字に {@code text}（大文字と小文字は区別しない）を含む要素（文書の順に {@code most} 個まで）。セレクターが
     * 読めなければ {@link PageHands.Missed}。
     */
    public CompletableFuture<List<PageNode>> find(String selector, String text, int most) {
        return session.ask(() -> {
            List<PageNode> found = new ArrayList<>();
            try {
                for (Node node : session.dom().querySelectorAll(selector)) {
                    if (found.size() == most) break;
                    if (!(node instanceof Element el)) continue;
                    PageNode copy = PageNode.of(session.view(), el, PageNode.Limits.ONE);
                    if (copy.text().toLowerCase(Locale.ROOT).contains(text.toLowerCase(Locale.ROOT))) found.add(copy);
                }
            } catch (DOMException e) {
                throw new PageHands.Missed("not a selector: " + selector);
            }
            return found;
        });
    }

    /**
     * ページのコンソールに打った。スクリプトの動くページなら JavaScript として動かし、でなければ、CSS のセレクターとして要素を探す。答えは {@link PageConsole} の行。
     *
     * @param chosen 選んでいる要素（{@code $0}）
     */
    public void type(String typed, @Nullable ElementHandle chosen) {
        PageConsole console = PageConsole.of(session);
        if (console == null) return;
        session.onLogic(() -> {
            Element at = chosen == null ? null : element(chosen).orElse(null);
            if (console.canType()) console.type(session.dom().getDefaultView(), typed, at);
            else search(console, typed);
        });
    }

    private void search(PageConsole console, String selector) {
        console.add(ConsoleLevel.TYPED, selector, List.of());
        List<Element> found = new ArrayList<>();
        try {
            NodeList all = session.dom().querySelectorAll(selector);
            for (Node each : all) if (each instanceof Element el && found.size() < MOST_FOUND) found.add(el);
            console.add(ConsoleLevel.ANSWER, "(" + all.getLength() + ") [" + found.stream().map(ConsoleElement::nameOf).collect(Collectors.joining(", ")) + (all.getLength() > found.size() ? ", …" : "") + "]", found);
        } catch (DOMException e) {
            console.add(ConsoleLevel.ERROR, "not a selector: " + selector, List.of());
        }
    }

    /** ページに渡っている値（{@code data-bind} などの鍵 → 文字。一覧は入らない）。パスワードの欄の値は、字の数だけの {@code •}。 */
    public CompletableFuture<Map<String, String>> values() {
        return session.ask(() -> {
            Map<String, String> values = new TreeMap<>(session.stateStore().values());
            for (Node node : session.dom().querySelectorAll("input[data-model]")) {
                if (node instanceof Element el) values.computeIfPresent(el.getAttribute("data-model"), (key, value) -> PageNode.shown(el, value));
            }
            return values;
        });
    }

    /** ページの HTML が読むのに、まだ渡っていない値（一覧なら、行の項目の名前つき）。 */
    public CompletableFuture<Map<String, Set<String>>> unset() {
        return session.ask(() -> {
            Map<String, Set<String>> needs = PageNeeds.of(session.files().used().getFirst().file().text());
            needs.keySet().removeAll(session.stateStore().keys());
            needs.keySet().removeIf(name -> !session.stateStore().get(name).isEmpty()); // 欄の初めの値
            return needs;
        });
    }

    /** 中身の大きさ（CSS px）。ページより大きければ、はみ出している。 */
    public CompletableFuture<Extent> content() {
        return session.ask(() -> new Extent(session.dom().getDocumentElement().getScrollWidth(), session.dom().getDocumentElement().getScrollHeight()));
    }

    /** 毎フレーム聞くときの、要素 {@code at} の名前と属性（待たない。まだ答えが無いか、もうページに無ければ null）。 */
    public @Nullable PageNode lately(ElementHandle at) {
        return session.answerOrLast(List.of("devtools", at), () -> element(at).map(el -> PageNode.of(session.view(), el, PageNode.Limits.ONE)).orElse(null));
    }

    /** 毎フレーム聞くときの、要素 {@code at} の余白・枠・内側（待たない。まだ答えが無いか、箱が無いか、変形していれば null）。 */
    public @Nullable PageBox latelyBox(ElementHandle at) {
        return session.answerOrLast(List.of("devtools box", at), () -> Inspector.of(session.view()).element(at).filter(of -> !of.layer().transformed())
                .map(of -> new PageBox(of.margin(), of.border(), of.padding())).orElse(null));
    }

    private Optional<Element> element(ElementHandle at) { return session.view().elements().resolve(at); }

    private static @Nullable String value(Element el) {
        return switch (el) {
            case HTMLInputElement in -> PageNode.shown(in, in.getValue());
            case HTMLTextAreaElement area -> area.getValue();
            case HTMLSelectElement select -> select.getValue();
            default -> null;
        };
    }
}
