package com.nishiyu.enderframelib.client;

import io.github.bulixengine.extension.scene3d.Mesh;
import io.github.bulixengine.extension.scene3d.PerspectiveCamera;
import io.github.bulixengine.extension.scene3d.Scene;
import io.github.bulixengine.extension.scene3d.Scene3D;
import io.github.bulixengine.extension.scene3d.Viewport3D;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * セッションのビューがエンジンの公式の 3D 拡張（{@code OfficialExtensions#scene3d}）を持ち、ページに置いた窓 {@code <viewport-3d>} に Java で作った場面を映す。
 */
class SessionScene3DTest {
    private static final String ID = "scene3d_view";
    private static final int W = 160, H = 120;
    private static final String PAGE = "<body style='margin:0;background:#ffffff'>"
            + "<viewport-3d id='s' style='display:block;width:100px;height:100px'></viewport-3d></body>";

    private Mesh box;

    /** ページを読み、原点の赤い箱を距離 {@code z} のカメラで窓に映す。 */
    private SessionContext open(double z, boolean orbit) {
        SessionContext s = ClientWebManager.getOrCreateSession(ID);
        s.loadLocalHtml(PAGE, W, H);
        SessionTesting.read(s, () -> {
            Scene3D api = s.view().extensions().require(Scene3D.class);
            Scene scene = api.createScene();
            scene.setBackground(0xFF101820);
            box = scene.createMesh(scene.createBoxGeometry(1.5, 1.5, 1.5), scene.createMaterial().setColor(0xff0000).setUnlit(true));
            scene.add(box);
            PerspectiveCamera camera = scene.createPerspectiveCamera(45, 0.1, 100);
            camera.setPosition(0, 0, z);
            camera.lookAt(0, 0, 0);
            Viewport3D view = api.viewport("s").orElseThrow();
            view.setScene(scene);
            view.setCamera(camera);
            view.setOrbitControls(orbit);
            return null;
        });
        return s;
    }

    @AfterEach
    void tearDown() {
        ClientWebManager.clearSession(ID);
    }

    /** ページの CSS px の点 (x, y) の画素。 */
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
    void theSceneIsDrawnInItsViewportAndFollowsJava() {
        SessionContext s = open(4, false);
        assertTrue(red(pixel(s, 50, 50)), "場面の中央に赤い箱が無い");
        assertEquals(0xFF101820, pixel(s, 3, 3), "場面の背景色が出ない");
        assertEquals(0xFFFFFFFF, pixel(s, 130, 50), "場面の外はページの背景");

        SessionTesting.read(s, () -> {
            box.setPosition(50, 0, 0);
            return null;
        });
        assertEquals(0xFF101820, pixel(s, 50, 50), "動かした箱が元の場所に残る");
    }

    /** {@code setOrbitControls} の窓は、画面の入力のドラッグでカメラが回り、ホイールで近づく。 */
    @Test
    void draggingAndTheWheelMoveTheCameraOfAnOrbitScene() {
        SessionContext s = open(8, true);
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
