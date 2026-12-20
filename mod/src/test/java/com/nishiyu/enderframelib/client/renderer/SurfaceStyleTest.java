package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
