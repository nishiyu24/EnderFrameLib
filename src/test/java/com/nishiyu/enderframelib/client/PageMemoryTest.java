package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.PageMemory.Page;
import com.nishiyu.enderframelib.client.PageMemory.Plan;
import com.nishiyu.enderframelib.client.renderer.SurfaceRenderer;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.client.renderer.TestProjection;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.client.renderer.WorldPagePainter;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceDetail;
import com.nishiyu.enderframelib.server.state.TestBlockEntityHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import io.github.bulixengine.host.View;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 頁の画素の量の上限（EF4-2・EF4-4）。 */
class PageMemoryTest {
    private static final long MB = 1 << 20;
    private static final String ID = "page_memory:screen";
    private final List<String> sent = new ArrayList<>();

    @BeforeEach
    void setUp() { ClientScreenInteractionManager.setServerSender(p -> sent.add(p.type().id().getPath())); }

    @AfterEach
    void tearDown() {
        ClientWebManager.sessions().forEach(s -> ClientWebManager.clearSession(s.sessionId()));
        PageRequests.clear();
        ClientViews.faintest(SurfaceDetail.FAINTEST);
        WebHudRenderer.leaveWorld();
        ClientScreenInteractionManager.setServerSender(null);
    }

    private static Page page(String id, long mb, long spareMb, double unseenMs, double stillMs, boolean closable) {
        return new Page(id, mb * MB, spareMb * MB, unseenMs, stillMs, closable);
    }

    private static Plan plan(long usedMb, long limitMb, double sinceTrimMs, Page... pages) {
        return PageMemory.plan(usedMb * MB, limitMb * MB, sinceTrimMs, List.of(pages));
    }

    private static Plan close(String... ids) { return new Plan(List.of(ids), false); }

    @Test
    @DisplayName("上限までは何もせず、超えたら、見ていない時間の長い頁から、収まるまで閉じる")
    void theLongestUnseenPagesCloseUntilTheRestFits() {
        Page[] pages = {page("shown", 100, 0, 0, 0, true), page("old", 30, 0, 60_000, 60_000, true), page("oldest", 30, 0, 90_000, 90_000, true),
                page("recent", 30, 0, 20_000, 20_000, true)};
        assertEquals(Plan.NOTHING, plan(190, 190, 1e9, pages));
        assertEquals(close("oldest"), plan(190, 160, 1e9, pages));
        assertEquals(close("oldest", "old"), plan(190, 159, 1e9, pages));
        assertEquals(close("oldest", "old", "recent"), plan(190, 10, 1e9, pages), "見えている頁は、上限を超えても残す");
    }

    @Test
    @DisplayName("見えている頁・目を離したばかりの頁・取り直せない頁は閉じない")
    void somePagesNeverClose() {
        assertEquals(Plan.NOTHING, plan(900, 100, 1e9, page("shown", 300, 0, 16, 1e6, true), page("glanced", 300, 0, PageMemory.UNSEEN_MS - 1, 1e6, true),
                page("mine", 300, 0, 1e6, 1e6, false)));
    }

    @Test
    @DisplayName("止まった頁が層を持っていれば、頁を閉じる前に、間を空けて返させる。動いている頁の層は数えない")
    void sparePixelsGoBeforePages() {
        Page still = page("still", 110, 95, 0, 60_000, true), unseen = page("unseen", 110, 95, 60_000, 60_000, true), moving = page("moving", 110, 95, 0, 16, true);
        assertEquals(new Plan(List.of(), true), plan(330, 256, 1e9, still, unseen, moving));
        assertEquals(close("unseen"), plan(330, 256, PageMemory.TRIM_EVERY_MS - 1, still, unseen, moving), "返させたばかり");
        assertEquals(Plan.NOTHING, plan(330, 256, 1e9, moving, moving, moving), "描くたびに要る層は、返させても作り直すだけ");
    }

    @Test
    @DisplayName("1 度に閉じる数を抑える")
    void onlyAFewCloseAtOnce() {
        Page[] pages = new Page[50];
        for (int i = 0; i < pages.length; i++) pages[i] = page("p" + i, 10, 0, 10_000 + i, 1e6, true);
        assertEquals(close("p49", "p48", "p47", "p46"), plan(500, 100, 1e9, pages));
    }

    @Test
    @DisplayName("見えていない頁を閉じても収まらないときだけ、小さく映る画面から消す。空きができたら戻す（EF5-5）")
    void smallScreensFadeWhenTheVisiblePagesDoNotFit() {
        double normal = SurfaceDetail.FAINTEST;
        Page shown = page("shown", 100, 0, 16, 0, true), leaving = page("leaving", 60, 0, 1500, 0, true), mine = page("mine", 60, 0, 1500, 0, false);
        assertEquals(normal * 1.25, PageMemory.faintest(normal, 200 * MB, 190 * MB, List.of(shown)), 1e-9);
        assertEquals(normal, PageMemory.faintest(normal, 200 * MB, 190 * MB, List.of(shown, leaving)), "もう見えていない頁が、じきに閉じる");
        assertEquals(normal * 1.25, PageMemory.faintest(normal, 200 * MB, 190 * MB, List.of(shown, mine)), 1e-9, "閉じられない頁は、当てにしない");
        assertEquals(0.05, PageMemory.faintest(0.05, 150 * MB, 190 * MB, List.of(shown)), "空きが少ないうちは戻さない");
        assertEquals(0.04, PageMemory.faintest(0.05, 130 * MB, 190 * MB, List.of(shown)), 1e-9);
        double up = normal, down = SurfaceDetail.KEPT;
        for (int i = 0; i < 30; i++) {
            up = PageMemory.faintest(up, 900 * MB, 190 * MB, List.of(shown));
            down = PageMemory.faintest(down, 0, 190 * MB, List.of());
        }
        assertEquals(SurfaceDetail.KEPT, up, "大きく映る画面は、上限を超えても消さない");
        assertEquals(normal, down);
    }

    @Test
    @DisplayName("画素のメモリが足りない間だけ、描かなくなる大きさが上がる")
    void theThresholdFollowsTheMemory() {
        PageMemory memory = new PageMemory();
        surface();
        double now = ClientFrameClock.now();
        assertEquals(SurfaceDetail.FAINTEST, ClientViews.faintest());
        memory.tick(now + 1000, 0); // 描いたばかりの頁 1 枚が、上限を超えている
        assertEquals(SurfaceDetail.FAINTEST, ClientViews.faintest(), "目を離した頁は、じきに閉じる");
        memory.tick(now, 0);
        assertEquals(SurfaceDetail.FAINTEST, ClientViews.faintest(), "続けては見ない");
        PageMemory other = new PageMemory();
        other.tick(now, 0);
        assertEquals(SurfaceDetail.FAINTEST * PageMemory.STEP, ClientViews.faintest(), 1e-9);
        assertFalse(seen(60), "上がった分だけ、早く消える");
        other.tick(now + 1000, 1L << 40);
        assertEquals(SurfaceDetail.FAINTEST, ClientViews.faintest(), 1e-9);
        assertTrue(seen(60));
    }

    /** {@code distance} ブロック先の 1×1 の画面を、普通の視野で描くか。 */
    private static boolean seen(double distance) {
        BlockPos pos = new BlockPos(0, 64, 0);
        WebScreenBlockEntity screen = (WebScreenBlockEntity) TestBlockEntityHelper.createMockScreen(pos, "none");
        return TestProjection.with(70, () -> WorldPagePainter.isSeen(screen, pos, new Vec3(0.5, 64.5, 1 + distance)));
    }

    /** 世界の画面としてサーバーの頁を開き、今の時刻に描く。 */
    private SessionContext surface() {
        FromServer.page(ID, "<p>x</p>", 200, 100);
        SessionContext s = SurfaceRenderer.open(ID);
        SessionTesting.step(s);
        s.view().render(s.frame().committed(), s.nowMs());
        return s;
    }

    @Test
    @DisplayName("上限を超えると、見えていない世界の画面を 120 秒待たずに閉じてサーバーに知らせ、また見えたら頼み直す")
    void anUnseenWorldScreenGivesItsMemoryBack() {
        PageMemory memory = new PageMemory();
        double now = ClientFrameClock.now();
        View view = surface().view();
        assertTrue(view.resourceUsage().cpuBytes() > 0);
        memory.tick(now + 1000, 0);
        assertFalse(view.isClosed(), "目を離したばかり");
        memory.tick(now + 6000, 1L << 40);
        assertFalse(view.isClosed(), "上限に収まっている");
        sent.clear();
        memory.tick(now + 7000, 0);
        assertTrue(view.isClosed());
        assertEquals(List.of("stop_viewing"), sent);
        assertEquals(null, SurfaceRenderer.open(ID));
        assertEquals(List.of("stop_viewing", "request_ui"), sent);
    }

    @Test
    @DisplayName("画面か HUD が使っている頁と、見えなくても動かす頁は、上限を超えても閉じない")
    void aPageInUseStaysOpen() {
        PageMemory memory = new PageMemory();
        double now = ClientFrameClock.now();
        SessionContext s = surface();
        s.runsWhenHidden(true);
        memory.tick(now + 60_000, 0);
        assertFalse(s.view().isClosed(), "見えなくても動かす");
        s.runsWhenHidden(false);
        s.use().take(SessionUser.HUD);
        memory.tick(now + 70_000, 0);
        assertFalse(s.view().isClosed(), "使う側がいる");
        s.use().giveBack(SessionUser.HUD);
        memory.tick(now + 80_000, 0);
        assertTrue(s.view().isClosed());
    }

    @Test
    @DisplayName("層を返させても絵は同じで、止まった頁は休んだまま")
    void trimmingChangesNoPicture() {
        ClientWebManager.initOrBindSession(ID, "<div style='width:80px;height:40px;opacity:.5;will-change:transform;background:#c00'>x</div>", null, 200, 100, false);
        SessionContext s = ClientWebManager.getSession(ID);
        double[] now = {1_000_000};
        Runnable frame = () -> {
            s.beginFrame(now[0] += 16, Map::of);
            if (s.frame().hasScene()) s.view().render(s.frame().committed(), now[0]);
        };
        for (int i = 0; i < 10; i++) frame.run();
        int[] before = s.view().pixels().clone();
        PageMemory.trim();
        long frames = s.stats().logicFrames();
        for (int i = 0; i < 100; i++) s.beginFrame(now[0] += 16, Map::of); // 描かれない間
        assertTrue(s.stats().logicFrames() - frames <= 2, "動き続けた: " + (s.stats().logicFrames() - frames));
        frame.run();
        assertArrayEquals(before, s.view().pixels());
    }
}
