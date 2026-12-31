package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceGeometry;
import org.junit.jupiter.api.Test;

/**
 * ワールドの面（ブロック・ホログラム・アイテム）は、ページの大きさが 32 の倍数でなくても、決めた広さにちょうど貼る（EF9-5）。切り上げて貼っていたので、
 * 680×340 のページを 4×2 ブロックに貼ると右と下へ 0.14・0.07 ブロックはみ出し、照準やカーソルの指す所（切り上げない大きさで計算する）ともずれた。
 */
class WorldSurfaceSizeTest {
    private static final String ID = "world_surface_size";

    @Test
    void thePageCoversExactlyItsBlocks() {
        try {
            SessionContext s = ClientWebManager.getOrCreateSession(ID);
            s.loadLocalHtml("<body style='margin:0'>x</body>", 680, 340);
            SessionTesting.step(s, 1000);
            SurfaceGeometry g = SurfaceRenderer.fit(s, 4, 2).content();
            PaintRequest r = SurfaceRenderer.worldRequest(s, s.frame(), g, SurfaceStyle.world(0), PageCanvas.world(new PoseStack(), null));
            assertEquals(4, r.width() * g.scale(), 1e-4, "幅（ブロック）");
            assertEquals(2, r.height() * g.scale(), 1e-4, "高さ（ブロック）");
        } finally {
            ClientWebManager.clearSession(ID);
        }
    }
}
