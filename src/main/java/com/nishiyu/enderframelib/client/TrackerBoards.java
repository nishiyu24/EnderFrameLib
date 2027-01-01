package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.dom.DocumentCss;
import com.nishiyu.enderframelib.dom.PagePart;
import io.github.bulixengine.host.FrameSnapshot;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/**
 * 1 つのページの追跡表示の板の全て（EF3-3）。1 つのビューをマス目に分け、エンティティ 1 体に 1 マスを使う。以前は 1 体につきビューを 1 つ作っていて、1 つに
 * 約 18 ms かかるので、大勢が一度に範囲へ入ると秒の単位で止まった。マスを足すのは論理の側の仕事で、描く側を待たせない。
 *
 * <p>近いエンティティから順に、1 フレームに {@link #NEW_PER_FRAME} 枚ずつ中身を作り、できた板から出す。値が変わった板は、違う所だけを書き換える。</p>
 *
 * <p>ビューを作る・大きさを変える・描く・閉じるのは Minecraft の描画スレッド、中身を作るのは論理の側。</p>
 */
public final class TrackerBoards implements AutoCloseable {
    /** 1 マスの大きさ（CSS px）。はみ出した分は描かない。 */
    static final int CELL_W = 512, CELL_H = 256;
    static final int COLUMNS = 4;
    /** 初めの行の数。足りなくなったら倍にする。 */
    private static final int FIRST_ROWS = 4;
    /** 一度に出せる板の数。マス目の画素が 34 MB になる。プレイヤーの設定（{@code trackerLimit}）で減らせる。 */
    public static final int LIMIT = 64;
    static final int NEW_PER_FRAME = 4;

    private static final String PAGE_CSS = "html,body{margin:0;padding:0;background:transparent;overflow:hidden}ef-cell>*{position:absolute;left:0;top:0}";
    /** ページの作者の規則（{@code *} など）が、マスの置き方を変えないようにする。 */
    private static final String CELL_STYLE = "display:block!important;position:absolute!important;overflow:hidden!important;margin:0!important;"
            + "padding:0!important;border:0!important;background:none!important;width:" + CELL_W + "px!important;height:" + CELL_H + "px!important;";

    /** 板を出すエンティティと、コピーする値。 */
    public record Wanted(UUID entity, Map<String, String> values) {}

    /** ビューの中の、板 1 枚の範囲（CSS px）。 */
    public record Board(float x, float y, float width, float height) {}

    /** 描けるフレームと、その中の板。 */
    public record Shown(@Nullable FrameSnapshot frame, Map<UUID, Board> boards) {}

    /** 描く側からの頼み。{@code near} は、いま出さなくてもマスを残しておくエンティティ。 */
    private record Request(List<Wanted> wanted, Set<UUID> near, Map<String, String> variables) {}

    /** 1 マス。実体を入れ替えて使い回す。 */
    private static final class Cell {
        final Element box;
        @Nullable UUID entity;
        Map<String, String> values = Map.of();
        @Nullable PagePart part;

        Cell(Element box) {
            this.box = box;
        }

        void clear() {
            entity = null;
            part = null;
            box.replaceChildren();
        }
    }

    private final View view;
    private final boolean cannotDraw;
    private final SessionLoop loop = new SessionLoop(ClientLogicThreads.executor(), () -> false);
    private final AtomicBoolean busy = new AtomicBoolean();
    private volatile Request request = new Request(List.of(), Set.of(), Map.of());
    /** 全て済ませた頼み。 */
    private volatile @Nullable Request done = request;
    private volatile Shown shown = new Shown(null, Map.of());
    /** マス目の行の数（増やすのは描画スレッド）。 */
    private volatile int rows;

    // 論理の側だけが触る
    private final List<Cell> cells = new ArrayList<>();
    private @Nullable Element template;

    /**
     * ページ {@code session} の追跡表示 {@code entry} の板を作る（描画スレッド）。{@code expected} は、すぐに出しそうな板の数。広げ直すのは作るのと
     * 同じくらい掛かるので、初めからその数のマスで作る。
     */
    public TrackerBoards(SessionContext session, TrackerEntry entry, int expected) {
        rows = rowsFor(expected, FIRST_ROWS);
        view = ClientViews.create(COLUMNS * CELL_W, rows * CELL_H, 1f, session.files().images(session.sessionId()), b -> { });
        cannotDraw = ClientViews.cannotDraw(view);
        load(session, entry);
    }

    /** 板 {@code count} 枚が入る行の数（{@code from} から倍にしていく。{@link #LIMIT} 枚まで）。 */
    private static int rowsFor(int count, int from) {
        int rows = from;
        while (rows * COLUMNS < Math.min(count, LIMIT)) rows *= 2;
        return rows;
    }

    /** 雛形と作者の CSS を、ページ {@code session} の今の文書から読み直す。 */
    public void load(SessionContext session, TrackerEntry entry) {
        session.post(() -> {
            String css = DocumentCss.authorCss(session.dom(), session.files()::style), html = entry.templateNode.getOuterHTML();
            loop.post(() -> open(css, html));
        });
    }

    private void open(String css, String html) {
        view.load("<!DOCTYPE html><html><head><style>" + PAGE_CSS + "</style><style>" + css.replace("</", "<\\/") + "</style></head><body></body></html>");
        view.post(w -> {
            Element holder = w.getDocument().createElement("div");
            holder.setInnerHTML(html);
            template = holder.getFirstElementChild();
            // ページの中では隠してある雛形を、板では出す。中の data-show が隠すのは、この後
            if (template != null) template.setAttribute("style", java.util.Objects.requireNonNullElse(template.getAttribute("style"), "") + "; display: flex;");
        });
        cells.clear();
        done = null;
    }

    public View view() {
        return view;
    }

    /** 今描けるもの。 */
    public Shown shown() {
        return shown;
    }

    /**
     * 出す板を決める（描画スレッド）。
     *
     * @param nearestFirst 出す板。近い順に、{@link #LIMIT} まで
     * @param near         板を残してよいエンティティ（{@code nearestFirst} の全てと、範囲の中の画面の外のエンティティ）。今は出さなくても、マスが足りる間は板を残す
     * @param variables    テンプレート変数の値（前の頼みと違うときだけ呼ぶ）
     */
    public void want(List<Wanted> nearestFirst, Set<UUID> near, Supplier<Map<String, String>> variables) {
        Request now = request;
        if (now.wanted.equals(nearestFirst) && now.near.equals(near)) return;
        int needed = rowsFor(nearestFirst.size(), rows);
        if (needed != rows) {
            rows = needed;
            loop.postToGame(() -> view.resize(COLUMNS * CELL_W, needed * CELL_H));
        }
        request = new Request(List.copyOf(nearestFirst), Set.copyOf(near), variables.get());
    }

    /** 1 フレーム進める（描画の合図ごと。待たない）。{@code visible} は、今どれかの板を描いているか。描けない PC では何もしない（板は出ない。EF1-19）。 */
    public void step(double nowMs, boolean visible) {
        if (cannotDraw) return;
        loop.runForGame();
        boolean changed = request != done;
        if (view.isClosed() || !changed && !(visible && loop.answer(view::untilNextFrameMs, () -> 1.0) <= 0)) return; // 列の番を取って聞く（EF2-19）
        if (!busy.compareAndSet(false, true)) return; // 前のフレームの分がまだ済んでいない
        loop.post(() -> {
            try {
                advance(nowMs);
            } finally {
                busy.set(false);
            }
        }, () -> busy.set(false));
    }

    private void advance(double nowMs) {
        if (view.isClosed() || template == null) return;
        Request now = request;
        view.post(w -> {
            if (arrange(w.getDocument(), now)) done = now;
        });
        view.stepLogic(nowMs);
        publish();
    }

    /** マスを頼み {@code now} に合わせる。新しく作る板が残れば false。 */
    private boolean arrange(Document doc, Request now) {
        Map<UUID, Cell> held = new HashMap<>();
        for (Cell cell : cells) {
            if (cell.entity == null) continue;
            if (now.near.contains(cell.entity)) held.put(cell.entity, cell);
            else cell.clear();
        }
        Set<UUID> wanted = new HashSet<>();
        for (Wanted w : now.wanted) wanted.add(w.entity());
        int made = 0;
        for (Wanted w : now.wanted) {
            Cell cell = held.get(w.entity());
            if (cell != null && cell.values.equals(w.values())) continue;
            if (cell == null && made++ >= NEW_PER_FRAME) return false; // 残りは次のフレーム
            Element fresh = (Element) template.cloneNode(true);
            HudLogic.TEMPLATE.apply(fresh, w.values(), now.variables);
            if (cell == null) {
                cell = spare(doc, wanted);
                cell.entity = w.entity();
                cell.part = new PagePart(fresh);
                cell.box.replaceChildren(fresh);
            } else {
                cell.part = cell.part.become(fresh);
            }
            cell.values = w.values();
        }
        return true;
    }

    /** 空いたマス。無ければ新しいマス、マス目が埋まっていれば今は出さないエンティティのマス。 */
    private Cell spare(Document doc, Set<UUID> wanted) {
        for (Cell cell : cells) if (cell.entity == null) return cell;
        int index = cells.size();
        if (index >= rows * COLUMNS) {
            for (Cell cell : cells) if (!wanted.contains(cell.entity)) return cell;
        }
        Element box = doc.createElement("ef-cell");
        box.setAttribute("style", CELL_STYLE + "left:" + index % COLUMNS * CELL_W + "px!important;top:" + index / COLUMNS * CELL_H + "px!important");
        doc.getBody().appendChild(box);
        Cell cell = new Cell(box);
        cells.add(cell);
        return cell;
    }

    private void publish() {
        FrameSnapshot frame = view.frames().committed().orElse(null);
        if (frame == null) return;
        Map<UUID, Board> boards = new HashMap<>();
        for (Cell cell : cells) {
            if (cell.part == null || !(cell.part.live() instanceof Element root)) continue;
            DOMRect r = frame.visibleBounds(view.elements().handle(root)).orElse(null);
            if (r == null || r.getWidth() <= 0 || r.getHeight() <= 0) continue;
            float left = (float) Math.floor(r.getLeft()), top = (float) Math.floor(r.getTop());
            boards.put(cell.entity, new Board(left, top, (float) Math.ceil(r.getRight()) - left, (float) Math.ceil(r.getBottom()) - top));
        }
        shown = new Shown(frame, boards);
    }

    /** 閉じる（待たない。{@link SessionLoop#close}）。 */
    @Override
    public void close() {
        loop.close(view::close);
    }
}
