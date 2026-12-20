package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.SessionFrame;
import io.github.bulixengine.common.StandaloneHost;
import io.github.bulixengine.core.dom.node.HtmlNode;
import io.github.bulixengine.core.paint.ExcludedNodes;
import io.github.bulixengine.core.text.model.FontResolver;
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
        assertTrue(SurfaceStyle.hud().withHovered("x").withAudio(SurfaceStyle.Audio.NONE).withLod(0xFF000000, 1.0).hideMounted(),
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
    void mountedElementsAreFoundInTheSceneByTheirMark() {
        try (var backend = new io.github.bulixengine.core.paint.software.SoftwareRenderBackend(200, 100, 1f)) {
            String html = "<div id=a data-mount-entity=1>a</div><div id=b>b</div><div id=c data-mount-entity=2>c</div>";
            try (StandaloneHost v = new StandaloneHost(html, 200, 100, FontResolver.FALLBACK)) {
                v.frame(1000, backend, true);
                var f = v.ui().renderFrame(null, null, 1000);
                int a = ((HtmlNode) v.document().getElementById("a")).nodeId(), c = ((HtmlNode) v.document().getElementById("c")).nodeId();
                ExcludedNodes found = SessionFrame.mountedIn(f, null);
                assertEquals(ExcludedNodes.of(a, c), found);
                var previous = new SessionFrame(f, 200, 100, "", null, false, ExcludedNodes.of(a));
                assertEquals(ExcludedNodes.of(a), SessionFrame.mountedIn(v.ui().renderFrame(null, null, 1016), previous),
                        "同じシーンなら前の値を使い回す（層を見直さない）");
            }
            try (StandaloneHost v = new StandaloneHost("<div>x</div>", 200, 100, FontResolver.FALLBACK)) {
                v.frame(1000, backend, true);
                assertNull(SessionFrame.mountedIn(v.ui().renderFrame(null, null, 1000), null), "印のついた要素が無ければ除かない");
            }
        }
    }
}
