package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.config.WorldRepaints;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

/**
 * 面の描き方の除く節（M3b-4c-2b-1。M6f-7B で節の番号の集まりにした）: HUD はエンティティの上に描く要素（{@code data-mount-entity}）を描かない
 * （列を絞らずフレームの値で省く）。ほかの面は何も除かず、1 項目ずつ変えても除くかどうかは変わらない。
 */
class SurfaceStyleTest {

    @Test
    void hudHidesElementsMountedToEntities() {
        assertTrue(SurfaceStyle.hud().hideMounted());
        assertTrue(SurfaceStyle.hud().withAudio(SurfaceStyle.Audio.NONE).withLod(0xFF000000, 1.0).hideMounted(),
                "1 項目ずつ変えても除くかどうかは保つ");
    }

    @Test
    void otherSurfacesHideNothing() {
        for (SurfaceStyle s : new SurfaceStyle[]{SurfaceStyle.gui(true), SurfaceStyle.billboard(), SurfaceStyle.world(0),
                SurfaceStyle.item(0), SurfaceStyle.overlay(0), SurfaceStyle.world(0).withAudio(SurfaceStyle.Audio.at(BlockPos.ZERO))}) {
            assertFalse(s.hideMounted(), s.toString());
        }
    }

    /** EF9-5: 動く頁の描き直しの間隔は、面ごとに決められる。決めなければ、世界の面は今までどおり 33 ms、画面の面は毎フレーム。 */
    @Test
    void eachSurfaceHasItsOwnRepaintInterval() {
        for (SurfaceStyle s : new SurfaceStyle[]{SurfaceStyle.world(0), SurfaceStyle.item(0), SurfaceStyle.overlay(0)}) assertEquals(33, s.frameMs(), s.toString());
        for (SurfaceStyle s : new SurfaceStyle[]{SurfaceStyle.gui(true), SurfaceStyle.hud(), SurfaceStyle.billboard()}) assertEquals(0, s.frameMs(), s.toString());
        SurfaceStyle fast = SurfaceStyle.world(5).withFrameInterval(16);
        assertEquals(16, fast.frameMs());
        assertEquals(16, fast.withAudio(SurfaceStyle.Audio.SCREEN).withLod(0xFF000000, 1.0).frameMs(), "ほかの項目を変えても間隔は保つ");
        assertEquals(new SurfaceStyle(5, SurfaceStyle.Audio.NONE, false, 0, false, false, 16), fast, "間隔だけが変わる");
        assertEquals(33, SurfaceStyle.world(0).withFrameInterval(0).frameMs(), "0 は面の既定のまま");
    }

    /** EF9-5: ブロックの面は、ブロックエンティティが答えた間隔で描き直す。 */
    @Test
    void aBlockScreenChoosesItsInterval() {
        assertEquals(33, WorldPagePainter.style(screen(0), BlockPos.ZERO, 7, 1.0).frameMs());
        SurfaceStyle s = WorldPagePainter.style(screen(16), new BlockPos(1, 2, 3), 7, 1.0);
        assertEquals(16, s.frameMs());
        assertEquals(7, s.light());
        assertEquals(SurfaceStyle.Audio.at(new BlockPos(1, 2, 3)), s.audio());
        assertFalse(s.lodActive());
        assertTrue(WorldPagePainter.style(screen(16), BlockPos.ZERO, 7, 65 * 65).lodActive());
    }

    /** EF5-2: 世界の面は、遊ぶ人の設定に従う。画面に平行な面（GUI・HUD）には効かない。 */
    @Test
    void worldSurfacesFollowThePlayersSettings() {
        EnderFrameBuiltInConfig config = EnderFrameBuiltInConfig.CURRENT;
        assertFalse(WorldPagePainter.style(screen(16), BlockPos.ZERO, 7, 40 * 40).lodActive());
        config.worldRepaints = WorldRepaints.FPS_5;
        config.worldDistance = 32;
        try {
            for (SurfaceStyle s : new SurfaceStyle[]{SurfaceStyle.world(0), SurfaceStyle.item(0), SurfaceStyle.overlay(0)}) assertEquals(200, s.frameMs(), s.toString());
            for (SurfaceStyle s : new SurfaceStyle[]{SurfaceStyle.gui(true), SurfaceStyle.hud(), SurfaceStyle.billboard()}) assertEquals(0, s.frameMs(), s.toString());
            assertEquals(200, WorldPagePainter.style(screen(16), BlockPos.ZERO, 7, 1.0).frameMs());
            assertEquals(1000, WorldPagePainter.style(screen(1000), BlockPos.ZERO, 7, 1.0).frameMs());
            assertTrue(WorldPagePainter.style(screen(16), BlockPos.ZERO, 7, 40 * 40).lodActive(), "頁の代わりに、遠くの色だけを塗る");
            assertFalse(WorldPagePainter.style(screen(16), BlockPos.ZERO, 7, 31 * 31).lodActive());
        } finally {
            config.worldRepaints = WorldRepaints.AUTO;
            config.worldDistance = 64;
        }
    }

    private static com.nishiyu.enderframelib.api.WebScreenBlockEntity screen(int interval) {
        return new com.nishiyu.enderframelib.api.WebScreenBlockEntity() {
            @Override public boolean isMaster() { return true; }
            @Override public BlockPos getScreenMasterPos() { return BlockPos.ZERO; }
            @Override public net.minecraft.core.Direction getFacing() { return net.minecraft.core.Direction.NORTH; }
            @Override public int getScreenWidth() { return 1; }
            @Override public int getScreenHeight() { return 1; }
            @Override public String getSessionId() { return "none"; }
            @Override public int getFrameIntervalMs() { return interval > 0 ? interval : com.nishiyu.enderframelib.api.WebScreenBlockEntity.super.getFrameIntervalMs(); }
        };
    }

    @Test
    void mountedElementsAreFoundByTheirMark() {
        // M6f-7C: 印のついた要素（data-mount-entity）は、要素が出入りしたときだけ論理の側で集めてハンドルにする（描くときは引くだけ）
        String id = "surface_style_mounts";
        try {
            com.nishiyu.enderframelib.client.SessionContext s = com.nishiyu.enderframelib.client.ClientWebManager.getOrCreateSession(id);
            s.loadLocalHtml("<div id=a data-mount-entity=1>a</div><div id=b>b</div><div id=c data-mount-entity=2>c</div>", 200, 100);
            var f = com.nishiyu.enderframelib.client.SessionTesting.step(s);
            var a = s.answer(() -> s.view().elements().handle(s.element("a")), () -> null);
            var c = s.answer(() -> s.view().elements().handle(s.element("c")), () -> null);
            assertEquals(java.util.List.of(a, c), f.mounted());
            var again = com.nishiyu.enderframelib.client.SessionTesting.step(s);
            assertSame(f.mounted(), again.mounted(), "出入りが無ければ前の値を使い回す");
            s.onLogic(() -> s.element("c").remove());
            assertEquals(java.util.List.of(a), com.nishiyu.enderframelib.client.SessionTesting.step(s).mounted(), "外した要素は除かない");
        } finally {
            com.nishiyu.enderframelib.client.ClientWebManager.clearSession(id);
        }
    }
}
