package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.MinecraftTestBootstrap;
import com.nishiyu.enderframelib.resource.ItemChoices;
import io.github.bulixengine.inspect.FrameWork;
import io.github.bulixengine.inspect.Inspector;
import io.github.bulixengine.web.DOMRect;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** 候補の順に替わる絵のあるページ（EF14-1）: 替わるときだけ起き、絵の所だけを描き直す。 */
@ExtendWith(MinecraftTestBootstrap.class)
class TurningItemsTest {
    private static final String ID = "turning_items";
    private static final int FRAME = 10, SECOND = ItemChoices.TURN_MS / FRAME;
    private static final String TEXTS = "<p>Crafting</p><div style='width:180px;height:30px;background:#234'>Text</div>";
    private double now = 5_000_000;
    private int painted;
    private final SessionContext session = ClientWebManager.getOrCreateSession(ID);

    @AfterEach
    void close() { ClientWebManager.clearSession(ID); }

    private void load(String body) {
        session.onLogic(() -> session.loadLocalHtml("<html><body style='margin:0'>" + body + "</body></html>", 200, 200));
        frames(20, true);
        painted = 0;
    }

    /** {@code count} フレーム進め、動いた論理のフレームの数を返す。 */
    private long frames(int count, boolean drawn) {
        long before = session.stats().logicFrames();
        for (int i = 0; i < count; i++) {
            now += FRAME;
            session.beginFrame(now, Map::of);
            if (!drawn) continue;
            session.seenAt(now);
            session.drawn(now, 0);
            if (session.frame().hasScene() && session.view().render(session.frame().committed(), now, List.of())) painted++;
        }
        return session.stats().logicFrames() - before;
    }

    private FrameWork work() { return SessionTesting.read(session, () -> Inspector.of(session.view()).work()); }

    private List<DOMRect> repainted() { return session.view().frames().drawn().orElseThrow().damage(); }

    @Test
    @DisplayName("1 秒に 1 度だけ起きて描き直す。組み直しも置き直しもせず、描き直すのは絵の周りだけ")
    void onlyThePictureIsPaintedAgain() {
        load(TEXTS + "<img id=a style='position:absolute;left:150px;top:150px' src='item:minecraft:coal|minecraft:charcoal'>");
        FrameWork before = work();
        long woken = frames(SECOND * 5, true);
        assertEquals(5, painted, "替わった回数だけ描く");
        assertTrue(woken <= 6, "起きた回数 " + woken);
        assertEquals(before, work(), "スタイルも配置も解き直さず、新しいフレームも組まない");
        for (DOMRect r : repainted()) assertTrue(r.getX() >= 110 && r.getY() >= 110 && r.getWidth() * r.getHeight() <= 60 * 60, "絵のほかまで描いた: " + r.getX() + "," + r.getY() + " " + r.getWidth() + "x" + r.getHeight());
    }

    @Test
    @DisplayName("候補が 1 つのアイテムと、替わる絵が無くなったページは起きない。見えない間も起きない")
    void otherPagesRest() {
        load(TEXTS + "<img id=a src='item:minecraft:coal'>");
        assertEquals(0, frames(SECOND * 3, true));
        session.post(() -> session.element("a").setAttribute("src", "item:#minecraft:planks"));
        frames(5, true);
        painted = 0;
        frames(SECOND * 3, true);
        assertEquals(3, painted, "後から替わる絵になった");
        frames(SECOND * 3, false); // 見えなくなるまで
        assertEquals(0, frames(SECOND * 3, false), "見えないページ");
        frames(SECOND, true);
        session.post(() -> session.element("a").remove());
        frames(5, true);
        assertEquals(0, frames(SECOND * 3, true), "替わる絵が無くなった");
    }

    @Test
    @DisplayName("一覧（data-for）が後から作った絵も替わる")
    void picturesOfAListTurnToo() {
        load(TEXTS + "<div data-for='cell in grid'><img src='item:{{cell.item}}'></div>");
        assertEquals(0, frames(SECOND * 2, true));
        session.post(() -> session.stateStore().setList("grid", List.of(Map.of("item", "minecraft:coal|minecraft:charcoal"), Map.of("item", ""))));
        frames(5, true);
        painted = 0;
        frames(SECOND * 3, true);
        assertEquals(3, painted);
    }
}
