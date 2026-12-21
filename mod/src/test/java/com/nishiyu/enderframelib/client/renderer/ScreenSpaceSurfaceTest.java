package com.nishiyu.enderframelib.client.renderer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.renderer.surface.SurfaceGeometry;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 画面の空間の面（GUI の画面・コンテナ画面・HUD）は確定したフレームをビューの CSS px の大きさのまま描く（M6f-7H-7）。ブロック数の口は
 * 大きさを 32 px の倍数に切り上げるので、頁の画像が引き伸ばされ、押下を CSS px へ戻す画面では下と右の要素ほど描いた所とずれた
 * （コンテナの見本の 320×200 の頁が 320×224 に伸び、品物の枠の行が頁の枠から外れた）。
 */
class ScreenSpaceSurfaceTest {
    private static final String ID = "screen_space_surface";

    @Test
    void aScreenSurfaceIsPaintedAtTheViewsOwnSize() {
        try {
            SessionContext s = ClientWebManager.getOrCreateSession(ID);
            assertNull(SurfaceRenderer.viewRequest(s, SurfaceStyle.gui(false), new PoseStack(), null), "確定したフレームの無い間は描かない");
            s.loadLocalHtml("<body style='margin:0'>x</body>", 320, 200);
            SessionTesting.step(s, 1000);
            PaintRequest request = SurfaceRenderer.viewRequest(s, SurfaceStyle.gui(false), new PoseStack(), null);
            assertEquals(List.of(320, 200), List.of(request.width(), request.height()), "頁の CSS px のまま");
            assertTrue(Math.ceil(200 / SurfaceGeometry.RESOLUTION) * SurfaceGeometry.RESOLUTION != 200, "ブロック数で描けば高さが変わる大きさで試す");
        } finally {
            ClientWebManager.clearSession(ID);
        }
    }

    /** 画面の空間の面を描くホストは {@code drawView} を使い、ブロック数に切り上げた大きさを渡さない。 */
    @Test
    void screenSpaceHostsDoNotRoundThePageToBlocks() throws IOException {
        List<String> bad = new ArrayList<>();
        for (String file : List.of("src/main/java/com/nishiyu/enderframelib/client/gui/AbstractEnderScreen.java",
                "src/main/java/com/nishiyu/enderframelib/client/gui/AbstractEnderContainerScreen.java",
                "src/main/java/com/nishiyu/enderframelib/client/renderer/WebHudRenderer.java")) {
            String src = Files.readString(Path.of(file));
            if (!src.contains("SurfaceRenderer.drawView(")) bad.add(file + ": drawView を使わない");
            if (src.contains("SurfaceRenderer.draw(") || src.contains("RESOLUTION")) bad.add(file + ": ブロック数の大きさで描く");
        }
        assertEquals(List.of(), bad);
    }
}
