package com.nishiyu.enderframelib.devtools.panel;

import com.nishiyu.enderframelib.client.ClientLogicThreads;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.OwnPage;
import com.nishiyu.enderframelib.devtools.page.ElementFacts;
import com.nishiyu.enderframelib.devtools.page.HiddenElements;
import com.nishiyu.enderframelib.devtools.page.HtmlEdits;
import com.nishiyu.enderframelib.devtools.page.OpenPage;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.web.HTMLTextAreaElement;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 「属性」のタブで、選んだ要素の HTML を書き替える（EF13-9）: 属性と文字の行、要素のボタン、HTML をまとめて書く欄。Minecraft のスレッドだけ。
 */
final class HtmlTab {
    /** HTML をまとめて書く欄の、要素の ID。 */
    private static final String AREA = "html";

    /** 書いている HTML。 */
    private static final class Writing {
        final ElementHandle at;
        final String before;
        /** 要素の中に足すか（でなければ、要素の全体を替える）。 */
        final boolean inside;
        @Nullable String typed;
        boolean entered;

        Writing(ElementHandle at, String before, boolean inside) {
            this.at = at;
            this.before = before;
            this.inside = inside;
        }
    }

    private final EditRows rows;
    private final OwnPage panel;
    private final PanelWindow window;
    /** 書き替えた後に、選ぶ要素を渡す所。 */
    private final Consumer<ElementHandle> selects;
    private @Nullable SessionContext target;
    private @Nullable ElementHandle element;
    private @Nullable Writing writing;
    private @Nullable HiddenElements hidden;

    HtmlTab(EditRows rows, OwnPage panel, PanelWindow window, Consumer<ElementHandle> selects) {
        this.rows = rows;
        this.panel = panel;
        this.window = window;
        this.selects = selects;
    }

    // ------------------------------------------------------------------ 行（Details が作る間）

    String attributeKey(ElementFacts facts, String name) {
        HtmlEdits edits = rows.edits().html();
        ElementHandle at = rows.element();
        return rows.key("attribute " + name, new EditRows.Row(facts.written().attributes().get(name), EditRows.How.ONCE, (typed, field) -> then(edits.attribute(at, name, typed)), () -> then(edits.removeAttribute(at, name))));
    }

    /** 属性を足す行。 */
    String moreKey() {
        HtmlEdits edits = rows.edits().html();
        ElementHandle at = rows.element();
        return rows.key("attributes", new EditRows.Row("", EditRows.How.ADDS, (typed, field) -> then(edits.attributes(at, typed)), null));
    }

    String textKey(ElementFacts facts) {
        HtmlEdits edits = rows.edits().html();
        ElementHandle at = rows.element();
        return rows.key("text", new EditRows.Row(facts.written().text(), EditRows.How.LIVE, (typed, field) -> then(edits.text(at, typed, field)), null));
    }

    /** {@code style="…"} の無い要素に、初めの宣言を書く行。 */
    String styleKey() {
        HtmlEdits edits = rows.edits().html();
        ElementHandle at = rows.element();
        return rows.key("style", new EditRows.Row("", EditRows.How.ONCE, (typed, field) -> then(edits.style(at, typed)), null));
    }

    /** できたら、書き替えた後の要素を選ぶ（作り直された要素は、前とは別の要素）。 */
    private CompletableFuture<@Nullable String> then(CompletableFuture<HtmlEdits.Done> answer) {
        SessionContext of = target;
        return answer.thenApply(done -> {
            if (done.selected() != null) ClientLogicThreads.toGame(() -> {
                if (of != target || done.selected().equals(element)) return;
                element = done.selected(); // 次に並べ直す前に押されても、新しい要素に効く
                selects.accept(element);
            });
            return done.refused();
        });
    }

    // ------------------------------------------------------------------ 値

    /**
     * @param of   見ているページと、選んだ要素（無ければ null）
     * @param name その要素の名前（{@code button#buy}）
     * @param on   「属性」を出しているか
     */
    void show(BiConsumer<String, Object> put, @Nullable SessionContext page, @Nullable ElementHandle of, String name, boolean on) {
        if (page != target) {
            rest();
            target = page;
        }
        element = of;
        if (writing != null && (!on || !writing.at.equals(of))) writing = null;
        put.accept("acts", on && of != null && writing == null);
        put.accept("act_hidden", of != null && hidden != null && hidden.has(of));
        put.accept("html_on", writing != null);
        put.accept("html_title", writing == null ? "" : Component.translatable(writing.inside ? "enderframelib_devtools.panel.html.inside" : "enderframelib_devtools.panel.html.edit", name).getString()); // 名前は、選んだ少し後に分かる
    }

    /** 見るのをやめる: 隠した要素を戻す。 */
    void rest() {
        if (hidden != null) hidden.showAll();
        hidden = null;
        writing = null;
    }

    /** 1 フレームごと: 出たばかりの欄に、書いてある HTML を入れる。 */
    void frame() {
        SessionContext shown = panel.session();
        Writing now = writing;
        if (now == null || now.entered || shown == null) return;
        shown.onLogic(() -> {
            if (!(shown.element(AREA) instanceof HTMLTextAreaElement area) || area.getOffsetHeight() == 0) return; // まだ出ていない
            area.setValue(now.before);
            area.focus();
            ClientLogicThreads.toGame(() -> now.entered = true);
        });
    }

    // ------------------------------------------------------------------ 押された・打った

    void press(String button) {
        if (target == null || element == null) return;
        ElementHandle at = element;
        HtmlEdits edits = rows.edits().html();
        rows.leave();
        switch (button) {
            case "edit" -> new OpenPage(target).html(at).thenAccept(html -> ClientLogicThreads.toGame(() -> write(at, html, false)));
            case "inside" -> write(at, Optional.of(""), true);
            case "twice" -> rows.tell(then(edits.twice(at)));
            case "remove" -> rows.tell(then(edits.remove(at)));
            case "hide" -> {
                if (hidden == null) hidden = new HiddenElements(target);
                if (hidden.has(at)) hidden.show(at);
                else hidden.hide(at);
            }
            case "copy" -> new OpenPage(target).html(at).thenAccept(this::copy);
            case "selector" -> new OpenPage(target).selector(at).thenAccept(this::copy);
            case "apply" -> apply();
            case "cancel" -> writing = null;
            default -> { }
        }
    }

    private void write(ElementHandle at, Optional<String> html, boolean inside) {
        if (html.isEmpty() || !at.equals(element)) return;
        writing = new Writing(at, html.get(), inside);
    }

    private void copy(Optional<String> text) { text.ifPresent(each -> ClientLogicThreads.toGame(() -> window.copy(each))); }

    private void apply() {
        Writing now = writing;
        writing = null;
        if (now == null || now.typed == null || now.typed.equals(now.before)) return;
        HtmlEdits edits = rows.edits().html();
        rows.tell(then(now.inside ? edits.inside(now.at, now.typed) : edits.outer(now.at, now.typed)));
    }

    /** 欄に打った。 */
    void typed(String text) { if (writing != null) writing.typed = text; }

    /** HTML をまとめて書く欄を出しているか。 */
    boolean writes() { return writing != null; }

    /** 欄を出している間のキー（Ctrl+Enter で決め、Esc でやめる）。使ったら true。 */
    boolean key(int code, int modifiers) {
        if (writing == null) return false;
        boolean enter = code == GLFW.GLFW_KEY_ENTER || code == GLFW.GLFW_KEY_KP_ENTER;
        if (enter && (modifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) != 0) apply();
        else if (code == GLFW.GLFW_KEY_ESCAPE) writing = null;
        else return false;
        return true;
    }
}
