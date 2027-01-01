package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.client.gui.EnderScreenDelegate;
import com.nishiyu.enderframelib.client.renderer.SurfaceRenderer;
import com.nishiyu.enderframelib.client.renderer.HudList;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/** セッションの寿命（EF8-1）: 使う側が返したら、種類に応じて閉じる。サーバーには、見なくなったと知らせる（EF2-3）。 */
class SessionLifetimeTest {
    private static final String ID = "lifetime_test:page";

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private final List<String> sent = new ArrayList<>();
    private final HiddenScreens ticks = new HiddenScreens();
    private double now;

    @BeforeEach
    void setUp() {
        ServerLink.use(p -> sent.add(p.type().id().getPath()));
        ClientTemplateManager.registerTemplate("mymod:lifetime", "<p>{{a}}</p>");
    }

    @AfterEach
    void tearDown() {
        ClientWebManager.sessions().forEach(s -> ClientWebManager.clearSession(s.sessionId()));
        PageRequests.clear();
        WebHudRenderer.leaveWorld();
        ServerLink.use(null);
        ClientTemplateManager.clearCache();
    }

    private void open(SessionKind kind) {
        switch (kind) {
            case LOCAL -> ClientWebManager.initOrBindSession(ID, "<p>x</p>", null, 200, 100, false);
            case TEMPLATE -> FromServer.open("mymod:lifetime", ID, new CompoundTag());
            case SERVER -> FromServer.page(ID, "<p>x</p>", 200, 100);
        }
        assertEquals(kind, ClientWebManager.getSession(ID).kind());
    }

    private EnderScreenDelegate screen() {
        EnderScreenDelegate screen = new EnderScreenDelegate(ID);
        screen.bindScreen();
        return screen;
    }

    /** ページを使った時刻は本物の時計なので、いつもそれより後へ進める（読み込みに何秒掛かっても、同じ答えになる）。 */
    private void pass(double ms) {
        now = Math.max(now, ClientFrameClock.now());
        for (double end = now + ms; now < end; ) ticks.tick(null, now += 500);
    }

    private boolean alive() {
        return ClientWebManager.getSession(ID) != null;
    }

    /** 画面だけが使う: 閉じた直後と、しばらく後に残っているか、サーバーへ送ったもの。 */
    @TestFactory
    Stream<DynamicTest> aClosedScreenGivesItsSessionBack() {
        return Stream.of(
                DynamicTest.dynamicTest("LOCAL", () -> closeScreen(SessionKind.LOCAL, false, List.of())),
                DynamicTest.dynamicTest("TEMPLATE", () -> closeScreen(SessionKind.TEMPLATE, false, List.of("stop_viewing"))),
                DynamicTest.dynamicTest("SERVER", () -> closeScreen(SessionKind.SERVER, true, List.of("stop_viewing"))));
    }

    private void closeScreen(SessionKind kind, boolean atOnce, List<String> told) {
        sent.clear();
        open(kind);
        EnderScreenDelegate screen = screen();
        pass(60_000);
        assertEquals(true, alive(), "開いている間");
        screen.closeScreen();
        assertEquals(atOnce, alive(), "閉じた直後");
        pass(SessionUse.GRACE_MS + 1000);
        assertEquals(false, alive(), "しばらく後");
        assertEquals(told, sent);
    }

    /** ほかの使う側がいれば残り、その側も返したら種類に応じて閉じる。 */
    @TestFactory
    Stream<DynamicTest> theLastUserDecides() {
        return Stream.of(SessionKind.values()).map(kind -> DynamicTest.dynamicTest(kind.name(), () -> shareWithHud(kind)));
    }

    private void shareWithHud(SessionKind kind) {
        ClientWebManager.clearSession(ID);
        open(kind);
        HudList.show(ID, HudOptions.DEFAULT);
        screen().closeScreen();
        pass(60_000);
        assertEquals(true, alive(), "HUD がまだ使っている");
        assertEquals(List.of(), sent);
        screen();
        HudList.clearFromServer(ID);
        pass(60_000);
        assertEquals(true, alive(), "画面がまだ使っている");
    }

    @Test
    @DisplayName("すぐ開き直した画面は、届いているサーバーのページを使う")
    void reopeningSoonKeepsTheServerDocument() {
        open(SessionKind.SERVER);
        screen().closeScreen();
        pass(SessionUse.GRACE_MS / 2);
        SessionContext before = ClientWebManager.getSession(ID);
        EnderScreenDelegate again = screen();
        pass(60_000);
        assertEquals(before, ClientWebManager.getSession(ID));
        assertEquals(List.of(), sent);
        again.closeScreen();
        pass(60_000);
        assertEquals(List.of("stop_viewing"), sent);
    }

    @Test
    @DisplayName("ワールドの面は、目を離しただけでは閉じず、見えなくなって長く経つと閉じる。また見えたら取り直す")
    void aSurfaceIsGivenBackWhenItIsNoLongerDrawn() {
        open(SessionKind.SERVER);
        SurfaceRenderer.open(ID);
        pass(SessionUse.SURFACE_IDLE_MS / 2);
        assertEquals(true, alive(), "目を離しただけ");
        pass(SessionUse.SURFACE_IDLE_MS / 2 + SessionUse.GRACE_MS + 1000);
        assertEquals(false, alive());
        assertEquals(List.of("stop_viewing"), sent);

        SurfaceRenderer.open(ID);
        assertEquals(List.of("stop_viewing", "request_ui"), sent);
        open(SessionKind.SERVER);
        assertEquals(ClientWebManager.getSession(ID), SurfaceRenderer.open(ID));
    }

    @Test
    @DisplayName("見えている画面をサーバーが閉じても、空のページを作り直さない。ページは、届いたときにだけ作る（EF2-18）")
    void aClosedPageIsNotReplacedByAnEmptyOne() {
        open(SessionKind.SERVER);
        SurfaceRenderer.open(ID);
        FromServer.close(ID);
        // 壊したブロックが消える知らせは後の tick に届くので、それまでは面が描かれ続ける
        for (int frame = 0; frame < 5; frame++) SurfaceRenderer.open(ID);
        assertEquals(false, alive());
        assertEquals(List.of("request_ui"), sent, "まだ在る面かもしれないので、1 度だけ頼む");

        open(SessionKind.SERVER);
        assertEquals(ClientWebManager.getSession(ID), SurfaceRenderer.open(ID), "在る面なら、答えのページで続ける");
        FromServer.close(ID);
        SurfaceRenderer.open(ID);
        assertEquals(List.of("request_ui", "request_ui"), sent, "答えが来た後は、待たずに頼み直せる");
    }

    @Test
    @DisplayName("面として開いたテンプレートは、描かれなくても残る（捨てさせるのはサーバー）")
    void aTemplateSurfaceStaysUntilTheServerDropsIt() {
        FromServer.openSurface("mymod:lifetime", ID, new CompoundTag(), 200, 100);
        SurfaceRenderer.open(ID);
        screen().closeScreen();
        pass(SessionUse.SURFACE_IDLE_MS * 2);
        assertEquals(true, alive());
        assertEquals(List.of(), sent);
        FromServer.close(ID);
        assertEquals(false, alive());
    }

    @Test
    @DisplayName("本物の画面を開いて閉じると、サーバーの閲覧も終わる（EF2-3）")
    void aRealScreenOfAServerPageStopsViewing() {
        open(SessionKind.SERVER);
        class Page extends AbstractEnderScreen {
            Page() { super(Component.literal("page"), ID, 200, 100); }
            void show() { init(); }
        }
        Page page = new Page();
        page.show();
        try {
            page.onClose();
        } catch (NullPointerException ignored) {
            // 上位のクラスは Minecraft のエンティティを見る
        }
        pass(SessionUse.GRACE_MS + 1000);
        assertEquals(false, alive());
        assertEquals(List.of("stop_viewing"), sent);
    }
}
