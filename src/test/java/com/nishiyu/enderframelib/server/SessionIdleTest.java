package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.network.WireLimit;
import com.nishiyu.enderframelib.server.HologramRegistry.ServerHologram;
import com.nishiyu.enderframelib.server.state.TestServerPlayerHelper;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 放置で片付けたセッションと、その handle（EF2-8）。 */
class SessionIdleTest {
    private static final String ID = "idle:1";
    private static final long LATER = 11 * 60 * 1000L;

    private final ServerPlayer alice = TestServerPlayerHelper.createMockPlayer("Alice");

    @BeforeEach
    @AfterEach
    void clear() {
        EnderFrameServerState.clearAll();
    }

    private static void idle() {
        WebSessionManager.evictIdleSessions(System.currentTimeMillis() + LATER);
    }

    @Test
    @DisplayName("片付けた後の古い handle の更新が、同じ ID で作り直したセッションの閲覧者へ届かない")
    void aPatchFromAnEvictedHandleReachesNobodyElse() {
        WebSession old = WebSessionManager.getOrCreateStandaloneSession(ID, 100, 100);
        old.loadHtml("<p id='p'>old</p>");
        idle();
        WebSession fresh = WebSessionManager.getOrCreateStandaloneSession(ID, 100, 100);
        fresh.loadHtml("<p id='p'>new</p>");
        fresh.addViewer(alice);
        // 送れない大きさの差分は、届けようとした相手を記録する（単体試験の仮のプレイヤーには接続が無く、パケットは見えない）
        old.patchText("p", "x".repeat(WireLimit.TO_CLIENT.bytes() + 1));
        assertTrue(fresh.toldTooLarge().isEmpty(), "ほかのセッションの差分が届いた");
        assertTrue(old.isClosed());
        old.loadHtml("<p id='p'>late</p>");
        assertNull(old.getDocument(), "閉じた handle は文書を持たない");
        assertEquals("new", text(fresh));
    }

    @Test
    @DisplayName("元から読み直せる頁は、登録も handle も残り、次に要るときに今の中身を読む")
    void aPageWithASourceIsReadAgain() {
        int[] reads = {0};
        WebSession page = WebSessionManager.getOrCreateStandaloneSession(ID, 100, 100);
        page.loadFrom(() -> "<p id='p'>" + ++reads[0] + "</p><button onclick='server:go'>go</button>");
        idle();
        assertEquals(1, reads[0], "見る人がいない間は読まない");
        assertSame(page, WebSessionManager.findStandaloneSession(ID));
        assertFalse(page.isClosed());
        assertEquals("2", text(page));
        assertTrue(page.declaresAction("go"), "読み直した文書の動作を受け付ける");
    }

    @Test
    @DisplayName("固定した頁・見ている人がいる頁・更新が続く頁は、放置で片付けない")
    void pagesInUseAreKept() {
        WebSession pinned = page("idle:pinned");
        pinned.setPinned(true);
        WebSession watched = page("idle:watched");
        watched.addViewer(alice);
        WebSession unused = page("idle:unused");
        idle();
        assertEquals("x", text(pinned));
        assertEquals("x", text(watched));
        assertTrue(unused.isClosed());

        WebSession updated = page("idle:updated");
        long before = updated.lastAccessMillis();
        while (System.currentTimeMillis() == before) Thread.onSpinWait();
        updated.patchText("p", "y");
        assertTrue(updated.lastAccessMillis() > before, "更新も使っているうちに入る");
    }

    private static WebSession page(String id) {
        WebSession page = WebSessionManager.getOrCreateStandaloneSession(id, 100, 100);
        page.loadHtml("<p id='p'>x</p>");
        return page;
    }

    private static String text(WebSession page) {
        return page.getDocument().getElementById("p").getTextContent();
    }

    @Test
    @DisplayName("コマンドで出した頁とホログラムは、ワールドの保存を往復する。読めない記録は捨てる")
    void displaysSurviveSaving() {
        SavedDisplays saved = new SavedDisplays();
        ResourceLocation ui = ResourceLocation.parse("mymod:board"), overworld = ResourceLocation.parse("minecraft:overworld");
        ServerHologram hologram = new ServerHologram("h", overworld, "holo_h", 1.5, -2, 3, 2f, 1f, 90f, false, 32, true);
        saved.putPage("holo_h", new SavedDisplays.Page(ui, 320, 200));
        saved.putHologram(hologram);
        CompoundTag tag = saved.save(new CompoundTag(), null);
        CompoundTag broken = new CompoundTag();
        broken.putString("Session", "no such/ <id>");
        tag.getList("Pages", Tag.TAG_COMPOUND).add(broken);
        tag.getList("Holograms", Tag.TAG_COMPOUND).add(new CompoundTag());

        SavedDisplays read = SavedDisplays.read(tag, null);
        assertEquals(new SavedDisplays.Page(ui, 320, 200), read.page("holo_h"));
        read.registerHolograms();
        assertEquals(List.of(hologram), List.copyOf(HologramRegistry.all()));
        read.removePage("holo_h");
        read.removeHologram("h");
        assertTrue(read.isDirty());
        SavedDisplays empty = SavedDisplays.read(read.save(new CompoundTag(), null), null);
        assertNull(empty.page("holo_h"));
    }
}
