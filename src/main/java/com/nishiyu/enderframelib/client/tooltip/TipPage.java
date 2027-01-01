package com.nishiyu.enderframelib.client.tooltip;

import com.nishiyu.enderframelib.client.ClientViews;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.PageSize;
import com.nishiyu.enderframelib.client.ReactiveStateStore;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionFrame;
import com.nishiyu.enderframelib.client.renderer.PageCanvas;
import com.nishiyu.enderframelib.client.renderer.SurfaceRenderer;
import com.nishiyu.enderframelib.client.renderer.SurfaceStyle;
import com.nishiyu.enderframelib.client.template.ClientTemplate;
import com.nishiyu.enderframelib.client.tooltip.TipWait.Show;
import com.nishiyu.enderframelib.resource.SourcedText;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.host.FrameSnapshot;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * ツールチップのページの入れ物 1 つ（セッション 1 つ）。作るのは重い（開発機で約 30 ms）ので、アイテムやページの種類が替わっても使い回し、値と文書だけを
 * 替える。替えた後の絵が出来るまでは、前のアイテムの絵を出さない（遅れて出るのはよいが、違うアイテムの所に出さない。EF8-7）。
 *
 * <p>{@link #apply} だけが論理の側で動き、ほかは Minecraft のスレッドで使う。</p>
 */
final class TipPage {
    /** 動くページを描き直す間隔（ミリ秒）。毎フレーム描くのに比べて、描く時間が約 1/4 になる。 */
    private static final int REPAINT_MS = 33;

    /**
     * ツールチップが指している所。
     *
     * @param slot 指している枠（枠の無い一覧なら null）
     * @param item アイテムの種類
     * @param data アイテムごとに違うもの（耐久値など）
     */
    record Target(@Nullable Object slot, Object item, Object data, int mouseX, int mouseY) {
        /** 前の絵を出してよいか: 同じ枠（枠の無い一覧では、動いていないマウスの下か、中身も同じアイテム）の、同じ種類のアイテム。 */
        boolean same(@Nullable Target other) {
            if (other == null || slot != other.slot || item != other.item) return false;
            return slot != null || mouseX == other.mouseX && mouseY == other.mouseY || data.equals(other.data);
        }
    }

    /** ページに入れるもの。 */
    record Content(ClientTemplate template, Map<String, Object> values, List<TipText> lines) {}

    /** @param turn 指す所が替わるたびに進む番号 */
    private record Wanted(Content content, int turn) {}

    /**
     * ページに入れ終えたもの。
     *
     * @param first この番のものを初めて入れたときの、{@link SessionContext#finished}（これより後のフレームは、この番の絵）
     * @param last  今のものを入れたときの、同じ数
     */
    private record Applied(Wanted wanted, Document document, ElementHandle box, long first, long last) {}

    /**
     * 出せる絵。1 フレームの間は、同じフレームで場所を決めて描く。
     *
     * @param content 絵に入っているもの（入れたばかりで、まだ絵に無ければ -1）
     */
    private record Picture(SessionFrame frame, DOMRect box, long content) {
        boolean looksLike(@Nullable Picture other) {
            return other != null && content == other.content && box.getX() == other.box.getX() && box.getY() == other.box.getY()
                    && box.getWidth() == other.box.getWidth() && box.getHeight() == other.box.getHeight();
        }
    }

    private final SessionContext session;
    private TipWait wait = new TipWait();
    private @Nullable Target target;
    private @Nullable Picture picture, painted;
    private volatile @Nullable Wanted wanted;
    private volatile @Nullable Applied applied;
    private final AtomicBoolean queued = new AtomicBoolean();

    /** 読み込んだ HTML と、それを読み込む前の文書（論理の側）。 */
    private @Nullable SourcedText html;
    private @Nullable Document old;
    /** 前に入れた値の鍵（論理の側）。 */
    private Set<String> keys = Set.of();

    TipPage(String sessionId, PageSize size) {
        this.session = ClientWebManager.getOrCreateSession(sessionId, () -> size);
    }

    /** 閉じた（ワールドを離れた）。新しいものを作る。 */
    boolean closed() { return session.view().isClosed(); }

    SessionContext session() { return session; }

    /** {@code at} のために {@code content} を出す。毎フレーム呼ぶ。描けない PC では、いつも Minecraft のツールチップのまま（EF1-19）。 */
    Show look(Content content, Target at, PageSize size, double now) {
        if (ClientViews.cannotDraw(session.view())) return Show.MINECRAFT;
        session.resize(size.width(), size.height(), size.dpr());
        session.stillInUse();
        session.seen();
        long finished = session.finished(); // フレームより先に読む
        SessionFrame frame = session.frame();
        Applied done = applied;
        Wanted before = wanted;
        boolean moved = !at.same(target), same = before != null && before.content.equals(content);
        if (before == null || !before.content.template().html().equals(content.template().html())) wait = new TipWait();
        // 指す所が替わっても、同じ中身がもう絵になっていれば、その絵でよい
        if (!same || moved && !(done != null && done.wanted == before && finished > done.last)) {
            wanted = new Wanted(content, before == null ? 0 : moved ? before.turn + 1 : before.turn);
        }
        target = at;
        picture = done != null && done.wanted.turn == wanted.turn && finished > done.first ? picture(frame, done, size, finished) : null;
        if ((picture == null || done.wanted != wanted) && queued.compareAndSet(false, true)) session.post(this::apply);
        return wait.next(picture != null, now);
    }

    private static @Nullable Picture picture(SessionFrame frame, Applied done, PageSize size, long finished) {
        FrameSnapshot committed = frame.committed();
        if (committed == null || frame.width() != size.width() || frame.height() != size.height()
                || committed.documentGeneration() != done.box.documentGeneration()) return null;
        DOMRect box = committed.bounds(done.box).orElse(null);
        return box == null || box.getWidth() <= 0 || box.getHeight() <= 0 ? null : new Picture(frame, box, finished > done.last ? done.last : -1);
    }

    /** 今、頼まれているものをページに入れる（論理の側）。ページを替えたときは、次のフレームでもう 1 度呼ばれて、行を入れる。 */
    private void apply() {
        queued.set(false);
        Wanted now = wanted;
        ReactiveStateStore store = session.stateStore();
        for (String key : keys) if (!now.content.values().containsKey(key)) store.remove(key);
        now.content.values().forEach((key, value) -> put(store, key, value));
        keys = now.content.values().keySet();
        ClientTemplate template = now.content.template();
        if (!template.page().equals(html)) {
            html = template.page();
            old = session.dom();
            session.loadLocalHtml(html, template.file(), session.width(), session.height());
        }
        Document document = session.dom();
        if (document == null || document == old) return; // 文書は、次の論理のフレームで替わる
        Applied before = applied;
        boolean same = before != null && before.document == document;
        if (!same || !before.wanted.content.lines().equals(now.content.lines())) TipText.fill(document, now.content.lines());
        Element box = tooltip(document);
        if (box == null) return;
        long finished = session.finished();
        applied = new Applied(now, document, session.view().elements().handle(box),
                same && before.wanted.turn == now.turn ? before.first : finished, same && before.wanted == now ? before.last : finished);
    }

    @SuppressWarnings("unchecked") // TipContent#rows が作った一覧
    private static void put(ReactiveStateStore store, String key, Object value) {
        if (value instanceof List<?> rows) store.remove(key).setList(key, (List<Map<String, String>>) rows);
        else store.set(key, value);
    }

    /** ツールチップになる要素: {@code <body>} の、見える初めの子。 */
    private static @Nullable Element tooltip(Document document) {
        if (document.getBody() == null) return null;
        for (Element e = document.getBody().getFirstElementChild(); e != null; e = e.getNextElementSibling()) {
            if (!Set.of("style", "script", "link", "template").contains(e.getLocalName())) return e;
        }
        return null;
    }

    /** ツールチップの大きさ（{@link #look} がページを出すと答えたフレームだけ）。 */
    int width() { return picture == null ? 0 : (int) Math.ceil(picture.box.getWidth()); }

    int height() { return picture == null ? 0 : (int) Math.ceil(picture.box.getHeight()); }

    /** ツールチップの左上を {@code (x, y)} にして描く。 */
    void draw(PageCanvas canvas, double x, double y) {
        if (picture == null) return;
        canvas.push(x - picture.box.getX(), y - picture.box.getY(), 1f);
        // 前に描いた絵を貼るのは、同じ中身・同じ大きさのときだけ
        SurfaceRenderer.drawFrame(session, picture.frame, SurfaceStyle.gui(false).repaintedEvery(picture.looksLike(painted) ? REPAINT_MS : 0), canvas);
        canvas.flush();
        canvas.pop();
        painted = picture;
    }
}
