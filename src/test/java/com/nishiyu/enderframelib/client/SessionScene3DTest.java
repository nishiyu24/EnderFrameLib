package com.nishiyu.enderframelib.client;

import io.github.bulixengine.extension.scene3d.Scene3D;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * セッションのビューがエンジンの公式の 3D 拡張（{@code OfficialExtensions#scene3d}）を持ち、頁に書いた {@code <scene-3d>} を描く。
 */
class SessionScene3DTest {
    private static final String ID = "scene3d_view";
    private static final int W = 160, H = 120;
    private static final String PAGE = "<body style='margin:0;background:#ffffff'>"
            + "<scene-3d id='s' style='display:block;width:100px;height:100px' data-background='#101820'>"
            + "<camera-3d position='0 0 4' look-at='0 0 0' fov='45'></camera-3d>"
            + "<light-3d type='directional' direction='0 0 -1' color='#ffffff' intensity='1'></light-3d>"
            + "<mesh-3d id='box' shape='box' size='1.5' color='#ff0000' unlit='true'></mesh-3d>"
            + "</scene-3d></body>";

    @AfterEach
    void tearDown() {
        ClientWebManager.clearSession(ID);
    }

    /** 頁の CSS px の点 (x, y) の画素。 */
    private static int pixel(SessionContext s, int x, int y) {
        SessionFrame f = SessionTesting.step(s);
        s.view().render(f.committed(), s.nowMs(), List.of());
        int[] px = s.view().pixels();
        double scale = Math.sqrt(px.length / (double) (W * H));
        return px[(int) (y * scale) * (int) Math.round(W * scale) + (int) (x * scale)];
    }

    private static boolean red(int argb) {
        return ((argb >> 16) & 0xFF) > 150 && ((argb >> 8) & 0xFF) < 60 && (argb & 0xFF) < 60;
    }

    @Test
    void theDeclaredSceneIsDrawnAndFollowsItsAttributes() {
        SessionContext s = ClientWebManager.getOrCreateSession(ID);
        s.loadLocalHtml(PAGE, W, H);
        assertTrue(red(pixel(s, 50, 50)), "場面の中央に赤い箱が無い");
        assertEquals(0xFF101820, pixel(s, 3, 3), "場面の背景色が出ない");
        assertEquals(0xFFFFFFFF, pixel(s, 130, 50), "場面の外は頁の背景");

        SessionTesting.read(s, () -> {
            s.element("box").setAttribute("position", "50 0 0");
            return null;
        });
        assertEquals(0xFF101820, pixel(s, 50, 50), "属性で動かした箱が元の場所に残る");
    }

    @Test
    void theViewOffersTheSceneService() {
        SessionContext s = ClientWebManager.getOrCreateSession(ID);
        s.loadLocalHtml(PAGE, W, H);
        SessionTesting.step(s);
        assertTrue(SessionTesting.read(s, () -> s.view().extensions().require(Scene3D.class).controller("s").isPresent()),
                "場面を Java から操作する取っ手が引けない");
    }

    /** {@code data-orbit} の場面は、画面の入力のドラッグでカメラが回り、ホイールで近づく。 */
    @Test
    void draggingAndTheWheelMoveTheCameraOfAnOrbitScene() {
        SessionContext s = ClientWebManager.getOrCreateSession(ID);
        s.loadLocalHtml(PAGE.replace("id='s'", "id='s' data-orbit='true'").replace("position='0 0 4'", "position='0 0 8'"), W, H);
        assertEquals(0xFF101820, pixel(s, 32, 50), "遠くの箱は場面の左まで届かない");
        for (int i = 0; i < 12; i++) s.input().wheel(50, 50, 0, 1);
        assertTrue(red(pixel(s, 32, 50)), "ホイールで箱が近づかない");

        int edge = redWidth(s);
        s.input().press(50, 50, 0);
        SessionTesting.step(s);
        for (int i = 1; i <= 8; i++) {
            s.input().move(50 + 5 * i, 50);
            SessionTesting.step(s);
        }
        s.input().release(90, 50, 0);
        assertTrue(redWidth(s) != edge, "ドラッグで箱の見え方が変わらない");
    }

    /** 場面の中央の行で、箱の赤が続く画素の数。 */
    private static int redWidth(SessionContext s) {
        int n = 0;
        for (int x = 0; x < 100; x++) if (red(pixel(s, x, 50))) n++;
        return n;
    }
}
