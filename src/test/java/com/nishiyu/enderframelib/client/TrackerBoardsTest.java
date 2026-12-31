package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.TrackerBoards.Board;
import com.nishiyu.enderframelib.client.TrackerBoards.Wanted;
import io.github.bulixengine.web.Element;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 追跡表示の板（EF3-3）: 1 つのビューのマス目に、近いエンティティから順に出す。 */
class TrackerBoardsTest {
    private static final String PAGE = "<style>.tag{width:100px;height:20px}</style>"
            + "<div data-tracker style='display:none'><div class='tag'><b>{{name}}</b><i>{{hp}}</i></div></div>";

    private TrackerBoards boards;
    private double now = 1000;

    @AfterEach
    void close() {
        if (boards != null) boards.close();
        ClientWebManager.clearSession("trackers");
    }

    private void open(String html) {
        open(html, 0);
    }

    private void open(String html, int expected) {
        ClientWebManager.initOrBindSession("trackers", html, null, 640, 360, false);
        SessionContext session = ClientWebManager.getSession("trackers");
        SessionTesting.step(session);
        assertNotNull(session.hud().tracker());
        boards = new TrackerBoards(session, session.hud().tracker(), expected);
    }

    private static UUID id(int i) {
        return new UUID(0, i);
    }

    private static Map<String, String> cow(int i, int hp) {
        return Map.of("name", "cow" + i, "hp", String.valueOf(hp));
    }

    /** 番号 {@code from}〜{@code to - 1} の牛を、番号の順に近いものとして出す。 */
    private static List<Wanted> cows(int from, int to) {
        List<Wanted> out = new ArrayList<>();
        for (int i = from; i < to; i++) out.add(new Wanted(id(i), cow(i, 10)));
        return out;
    }

    private void want(List<Wanted> wanted, UUID... alsoNear) {
        Set<UUID> near = new HashSet<>(List.of(alsoNear));
        wanted.forEach(w -> near.add(w.entity()));
        boards.want(wanted, near, Map::of);
    }

    private Map<UUID, Board> step() {
        boards.step(now += 16, true);
        return boards.shown().boards();
    }

    private Map<UUID, Board> finish() {
        for (int i = 0; i < 40; i++) step();
        return boards.shown().boards();
    }

    /** 板 {@code entity} の場所に写っている文字。 */
    private String text(UUID entity) {
        Board board = boards.shown().boards().get(entity);
        for (Element box : boxes()) {
            var at = box.getBoundingClientRect();
            if (at.getLeft() <= board.x() && board.x() < at.getRight() && at.getTop() <= board.y() && board.y() < at.getBottom()) return box.getTextContent();
        }
        return null;
    }

    private List<Element> boxes() {
        var found = boards.view().window().getDocument().querySelectorAll("ef-cell");
        List<Element> out = new ArrayList<>();
        for (int i = 0; i < found.getLength(); i++) out.add((Element) found.item(i));
        return out;
    }

    @Test
    @DisplayName("近い方から 1 フレームに 4 枚ずつ出し、ビューは何体いても 1 つ")
    void theNearestComeFirst() {
        int views = ClientViews.live().size();
        open(PAGE);
        views = ClientViews.live().size() - views;
        want(cows(0, 10));
        assertEquals(Set.of(id(0), id(1), id(2), id(3)), step().keySet());
        assertEquals(8, step().size());
        assertEquals(10, step().size());
        assertEquals(2, views, "ページのビューと、板のビュー");
        for (int i = 0; i < 10; i++) {
            assertEquals("cow" + i + "10", text(id(i)));
            Board board = boards.shown().boards().get(id(i));
            assertEquals(100, board.width());
            assertEquals(20, board.height());
        }
    }

    @Test
    @DisplayName("値が変わった板は、変わった所だけを書き換える。ほかの板には触らない")
    void aChangedValueKeepsTheElements() {
        open(PAGE);
        want(cows(0, 2));
        finish();
        Element tag = boxes().getFirst().querySelector(".tag"), hp = boxes().getFirst().querySelector("i"), other = boxes().get(1).querySelector("i");
        want(List.of(new Wanted(id(0), cow(0, 3)), new Wanted(id(1), cow(1, 10))));
        step();
        assertEquals("cow03", text(id(0)));
        assertSame(tag, boxes().getFirst().querySelector(".tag"));
        assertSame(hp, boxes().getFirst().querySelector("i"), "作り直すと、補間が初めからになる");
        assertSame(other, boxes().get(1).querySelector("i"));

        var frame = boards.shown().frame();
        want(List.of(new Wanted(id(1), cow(1, 10)), new Wanted(id(0), cow(0, 3)))); // 近い順だけが替わった
        step();
        assertSame(frame, boards.shown().frame(), "見た目が同じなら描き直さない");
    }

    @Test
    @DisplayName("マスは足りなくなったら増やし、上限の後は出さないエンティティのマスを使い回す。前の実体の中身を別のエンティティの板として出さない")
    void cellsAreReused() {
        open(PAGE);
        want(cows(0, 20));
        assertEquals(20, finish().size());
        assertEquals(8 * TrackerBoards.CELL_H, boards.view().height());
        want(cows(0, TrackerBoards.LIMIT));
        assertEquals(TrackerBoards.LIMIT, finish().size());
        assertEquals(TrackerBoards.LIMIT, new HashSet<>(boards.shown().boards().values()).size(), "別のマスに入る");

        want(cows(10, 10 + TrackerBoards.LIMIT), id(0), id(1), id(2), id(3), id(4), id(5), id(6), id(7), id(8), id(9));
        while (boards.shown().boards().size() < TrackerBoards.LIMIT || !boards.shown().boards().containsKey(id(9 + TrackerBoards.LIMIT))) {
            for (UUID entity : step().keySet()) assertEquals("cow" + entity.getLeastSignificantBits() + "10", text(entity));
            assertTrue(now < 5000, "そろわない");
        }
        assertEquals(TrackerBoards.LIMIT, boxes().size(), "マスは上限より増えない");
    }

    @Test
    @DisplayName("初めから大勢いると分かっていれば、その数のマスで作る。作った同じフレームで広げ直さない")
    void theGridStartsLargeEnough() {
        open(PAGE, 20);
        assertEquals(8 * TrackerBoards.CELL_H, boards.view().height());
        boards.close();
        open(PAGE, 500);
        assertEquals(TrackerBoards.LIMIT / TrackerBoards.COLUMNS * TrackerBoards.CELL_H, boards.view().height(), "上限より大きくは作らない");
    }

    @Test
    @DisplayName("今は出さないエンティティの板は残し、範囲を出たエンティティの板は消す")
    void boardsStayWhileTheEntityIsNear() {
        open(PAGE);
        want(cows(0, 2));
        finish();
        want(cows(1, 2), id(0)); // 背を向けた
        assertEquals(Set.of(id(0), id(1)), step().keySet());
        want(cows(1, 2));
        assertEquals(Set.of(id(1)), step().keySet());
        assertEquals("", boxes().getFirst().getTextContent());
    }

    @Test
    @DisplayName("雛形の一番外の data-show で、出すエンティティを選べる")
    void theTemplateMayHideItself() {
        open("<div data-tracker data-show='hp < 10' style='display:none'><p>{{name}}</p></div>");
        want(List.of(new Wanted(id(0), cow(0, 10)), new Wanted(id(1), cow(1, 9))));
        assertEquals(Set.of(id(1)), finish().keySet());
        want(List.of(new Wanted(id(0), cow(0, 4)), new Wanted(id(1), cow(1, 9))));
        assertEquals(Set.of(id(0), id(1)), finish().keySet());
    }

    @Test
    @DisplayName("ページの規則は板の中に効くが、マスの置き方は変えない。マスからはみ出す板はマスで切る")
    void theRulesOfThePageDoNotMoveTheCells() {
        open("<style>*{margin:9px;padding:0} body>*{position:static;left:77px;display:inline} p{width:900px;height:900px;color:red}</style>"
                + "<div data-tracker style='display:none;margin:0'><p style='margin:0'>{{name}}</p></div>");
        want(cows(0, 6));
        Map<UUID, Board> shown = finish();
        for (int i = 0; i < 6; i++) {
            assertEquals(new Board(i % 4 * TrackerBoards.CELL_W, i / 4 * TrackerBoards.CELL_H, TrackerBoards.CELL_W, TrackerBoards.CELL_H), shown.get(id(i)));
        }
    }

    @Test
    @DisplayName("効果の一覧の行と、テンプレート変数をコピーする")
    void listsAndVariablesAreFilledIn() {
        open("<div data-tracker style='display:none'><ul data-list='{{active_effects}}'><template><li>{{id}}:{{duration}}</li></template></ul>{{@rank}}</div>");
        TemplateUse use = ClientWebManager.getSession("trackers").hud().tracker().config.use;
        assertEquals(new TemplateUse(true, true, true), use);
        Map<String, String> values = new HashMap<>(cow(0, 10));
        values.put("active_effects", "[{\"id\":\"minecraft:poison\",\"duration\":7}]");
        boards.want(List.of(new Wanted(id(0), values)), Set.of(id(0)), () -> Map.of("@rank", "gold"));
        finish();
        assertEquals("minecraft:poison:7gold", text(id(0)));

        open(PAGE);
        assertEquals(new TemplateUse(false, false, false), ClientWebManager.getSession("trackers").hud().tracker().config.use);
    }

    @Test
    @DisplayName("ページを読み直すと、同じビューのまま新しい雛形で出し直す")
    void aReloadedPageUsesTheNewTemplate() {
        open(PAGE);
        want(cows(0, 6));
        finish();
        SessionContext session = ClientWebManager.getSession("trackers");
        session.loadLocalHtml("<div data-tracker style='display:none'>new {{name}}</div>", 640, 360);
        SessionTesting.step(session);
        var view = boards.view();
        boards.load(session, session.hud().tracker());
        assertEquals(4, step().size(), "近い方から出し直す");
        assertEquals(6, finish().size());
        assertEquals("new cow5", text(id(5)));
        assertSame(view, boards.view());
        boards.close();
        assertTrue(view.isClosed());
        boards.step(now, true);
        assertFalse(boards.shown().boards().isEmpty());
    }
}
