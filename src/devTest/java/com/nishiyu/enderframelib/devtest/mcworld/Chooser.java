package com.nishiyu.enderframelib.devtest.mcworld;

import com.nishiyu.enderframelib.devtest.mcworld.Tunnel.Pick;
import io.github.bulixengine.host.HostInput;
import io.github.bulixengine.host.MouseButton;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

/**
 * ページの上に出す板 1 枚: 開くワールドの一覧か、開く前の確認（Minecraft のスレッドだけ。{@link Sheet#execute} の中だけは論理の側）。見た目はページの HTML と CSS で、
 * 押す・重ねる・巻くは、マウスをページにそのまま渡して本物の {@code click} などに任せる。言葉は全てサーバーが作り、文字として入れる（HTML として読ませない）。
 */
final class Chooser {
    /** 一覧が届くのを待っている板。 */
    @Nullable
    private static Chooser asking;

    private final Minecraft mc = Minecraft.getInstance();
    private final Sheet sheet;
    private final View of;
    /** 選んだ物を渡す先（一覧のときだけ）。 */
    @Nullable
    private Consumer<Pick> chosen;
    private boolean closed;
    /** 最後にページへ伝えたマウスの場所。 */
    @Nullable
    private Spot last;

    private Chooser(Sheet sheet, View of) {
        this.sheet = sheet;
        this.of = of;
    }

    /** ワールドの一覧をサーバーに聞いて出す。いつもの中のワールドしか無ければ、出さずにそれを選ぶ。 */
    static Chooser list(Sheet sheet, View of, Consumer<Pick> chosen) {
        Chooser c = new Chooser(sheet, of);
        c.chosen = chosen;
        var link = Minecraft.getInstance().getConnection();
        if (link != null && link.hasChannel(Tunnel.Look.TYPE)) {
            asking = c;
            link.send(new Tunnel.Look());
        } else {
            c.choose(Pick.USUAL);
        }
        return c;
    }

    /** 確認を出す。 */
    static Chooser ask(Sheet sheet, View of, String text, Consumer<Boolean> answered) {
        Chooser c = new Chooser(sheet, of);
        c.edit(d -> {
            Element answers = d.createElement("div");
            answers.append(button(d, "yes", "はい", () -> c.once(() -> answered.accept(true))), button(d, "no", "やめる", () -> c.once(() -> answered.accept(false))));
            d.getElementById("ask").replaceChildren(text(d, "p", "", text), answers);
            show(d, "ask");
        });
        return c;
    }

    /** 一覧が届いた。 */
    static void worlds(List<Shelf.Row> rows) {
        Chooser c = asking;
        asking = null;
        if (c == null || c.closed) return;
        if (rows.isEmpty()) c.choose(Pick.USUAL);
        else c.edit(d -> c.fill(d, rows));
    }

    // ------------------------------------------------------------------ 選ぶ

    private void choose(Pick p) { once(() -> chosen.accept(p)); }

    /** 初めの 1 度だけ {@code task} をして、板を消す。 */
    private void once(Runnable task) {
        if (closed) return;
        close();
        task.run();
    }

    void close() {
        if (closed) return;
        closed = true;
        if (asking == this) asking = null;
        edit(d -> { for (String id : new String[] {"choose", "ask"}) d.getElementById(id).getClassList().remove("on"); });
    }

    // ------------------------------------------------------------------ ページ（論理の側）

    private void edit(Consumer<Document> task) { sheet.execute(() -> task.accept(of.window().getDocument())); }

    /** 板を出す。照準は消す（中のワールドの照準は、中の HUD が出す）。 */
    private static void show(Document d, String id) {
        d.getElementById(id).getClassList().add("on");
        d.getElementById("cross").getClassList().add("off");
    }

    private static Element text(Document d, String tag, String type, String text) {
        Element e = d.createElement(tag);
        if (!type.isEmpty()) e.setClassName(type);
        e.setTextContent(text);
        return e;
    }

    private static Element button(Document d, String type, String text, Runnable pressed) {
        Element e = text(d, "button", type, text);
        e.addEventListener("click", ev -> {
            ev.stopPropagation(); // 行の中のボタンは、行を押したことにしない
            Minecraft.getInstance().execute(pressed);
        });
        return e;
    }

    private void fill(Document d, List<Shelf.Row> rows) {
        Element list = d.getElementById("worlds");
        list.replaceChildren(row(d, new Shelf.Row("", "いつもの中のワールド", "このワールドの中にある、もう 1 つのワールド", "", "", false)));
        for (Shelf.Row r : rows) list.append(row(d, r));
        show(d, "choose");
    }

    private Element row(Document d, Shelf.Row r) {
        boolean open = r.refusal().isEmpty();
        Element e = d.createElement("div");
        e.setClassName(open ? "world" : "world shut");
        e.getDataset().put("id", r.id());
        e.append(text(d, "b", "", r.name()), text(d, "span", "", r.about()));
        if (!open) e.append(text(d, "p", "why", r.refusal()));
        if (open && !r.note().isEmpty()) e.append(text(d, "p", "", r.note()));
        if (r.copied()) {
            e.append(text(d, "p", "", open ? "コピーの続きから開きます" : "コピーがあります。元のワールドが開けるようになれば、続きから開けます"));
            if (open) e.append(button(d, "again", "コピーし直す", () -> choose(new Pick(r.id(), true, false))));
        }
        if (open) e.addEventListener("click", ev -> mc.execute(() -> choose(new Pick(r.id(), false, false))));
        return e;
    }

    // ------------------------------------------------------------------ マウス

    /** ページの画素の場所を、ページへ伝える。 */
    private void send(@Nullable Spot at, @Nullable HostInput then) {
        double w = sheet.width(), h = sheet.height();
        sheet.execute(() -> {
            var page = of.window();
            of.input().dispatch(at == null ? HostInput.pointerLeave() : HostInput.pointerMove(at.x() / w * page.getInnerWidth(), at.y() / h * page.getInnerHeight()));
            if (then != null) of.input().dispatch(then);
        });
    }

    void move(@Nullable Spot at) {
        if (closed || Objects.equals(at, last)) return;
        send(last = at, null);
    }

    void button(@Nullable Spot at, int button, boolean down) { if (!closed && button == 0 && at != null) send(last = at, HostInput.pointerButton(MouseButton.LEFT, down)); }

    void wheel(@Nullable Spot at, double dx, double dy) { if (!closed && at != null) send(last = at, HostInput.wheel(dx, dy)); }

    // ------------------------------------------------------------------ 試し

    /** {@code selector} の要素の真ん中の、ページの画素の場所（無いか、見えていなければ null）。 */
    CompletableFuture<Spot> find(String selector) {
        double w = sheet.width(), h = sheet.height();
        var out = new CompletableFuture<Spot>();
        edit(d -> {
            Element e = d.querySelector(selector);
            DOMRect r = e == null ? null : e.getBoundingClientRect();
            var page = of.window();
            out.complete(r == null || r.getWidth() <= 0 ? null : new Spot((r.getLeft() + r.getWidth() / 2) / page.getInnerWidth() * w, (r.getTop() + r.getHeight() / 2) / page.getInnerHeight() * h));
        });
        return out;
    }
}
