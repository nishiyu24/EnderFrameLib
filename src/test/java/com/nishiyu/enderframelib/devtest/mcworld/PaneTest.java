package com.nishiyu.enderframelib.devtest.mcworld;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionTesting;
import com.nishiyu.enderframelib.client.boot.EnderFrameClientInit;
import com.nishiyu.enderframelib.client.template.ClientTemplateManager;
import io.github.bulixengine.web.DOMRect;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.client.renderer.chunk.VisibilitySet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

/** 遊ぶのをやめた後の景色: 窓としての見え方・窓より手前を無いものとする所・窓からの見通し・「画面を消す」の場所。 */
class PaneTest {
    private static final Face FACE = new Face(new BlockPos(3, 70, -4), Direction.EAST, 4, 2);

    private static Eye from() { return new Eye(1, 2, 3, new Quaternionf().rotationY(0.4f), 70, 720, 2, 0, null, new float[5], null, false, false); }

    private static Pane.Window window(Direction into) { return new Pane.Window(new Vec3(100, 65, -200), new Cut(into, into.getAxis() == Direction.Axis.X ? 100 : -200), 4, 2, 640); }

    /** 中の世界の点が映る、窓のうちの割合の場所（{@link WorldScene} と同じ: 目を動かさずに、回す・伸ばす・回すの順で場面を変え、カメラで見る）。 */
    private static double[] shown(Pane p, Vec3 at) {
        Vector3d v = new Vector3d(at.x - p.x(), at.y - p.y(), at.z - p.z());
        p.inner().transform(v);
        v.mul(p.long1(), p.long2(), 1);
        p.outer().transform(v);
        new Quaternionf(p.rotation()).conjugate().transform(v);
        double tall = Math.tan(Math.toRadians(p.fov()) / 2) * -v.z;
        return new double[] {(v.x / tall / 2 + 1) / 2, (1 - v.y / tall) / 2};
    }

    /** どこから見ても、どの奥行きの物も、目と窓を結ぶ線の上に映る（窓の四隅は、いつも頁の四隅）。 */
    @Test
    void everythingIsSeenThroughTheWindow() {
        for (Direction into : Direction.Plane.HORIZONTAL) for (double[] eye : new double[][] {{2.4, 0, 0}, {0.5, 1, -0.4}, {6, -5, 0.6}, {1.2, 4, 3}, {30, 12, -2}}) {
            Vec3 at = FACE.center().add(eye[0], eye[2], eye[1]);
            Pane p = Pane.of(FACE, window(into), at, from(), 1);
            for (double a : new double[] {0, 0.3, 1}) for (double b : new double[] {0, 0.7, 1}) for (double k : new double[] {1, 1.5, 8, 60}) {
                double[] s = shown(p, p.beyond(a, b, k));
                assertEquals(a, s[0], 1e-3, into + " " + at + " " + k);
                assertEquals(b, s[1], 1e-3, into + " " + at + " " + k);
            }
        }
    }

    /** 見る人が右へ動くと、奥の物ほど、窓の中で右へ動く（近くの窓枠に対して、遠くの景色が付いてくる）。 */
    @Test
    void farThingsFollowTheEye() {
        Pane.Window w = window(Direction.SOUTH);
        Vec3 near = w.at().add(0, 0, 1), far = w.at().add(0, 0, 20);
        // 東を向いた面を見る人の右は、北（-z）
        Pane mid = Pane.of(FACE, w, FACE.center().add(3, 0, 0), from(), 1), right = Pane.of(FACE, w, FACE.center().add(3, 0, -1), from(), 1);
        double n = shown(right, near)[0] - shown(mid, near)[0], f = shown(right, far)[0] - shown(mid, far)[0];
        assertTrue(n > 0.02 && f > 2 * n, n + " " + f);
    }

    /** やめた瞬間は、中の人の目のまま。そこから、跳ばずに窓の見え方へ移る。 */
    @Test
    void startsAtTheEyeOfThePlayer() {
        Eye from = from();
        Pane p = Pane.of(FACE, window(Direction.WEST), FACE.center().add(3, 1, 2), from, 0);
        assertEquals(0, new Vec3(p.x(), p.y(), p.z()).distanceTo(new Vec3(from.x(), from.y(), from.z())), 1e-9);
        assertEquals(from.fov(), p.fov(), 1e-6);
        assertEquals(1, Math.abs(p.rotation().dot(from.rotation())), 1e-6);
        assertEquals(1, p.fog(), 1e-9);
    }

    /** 窓より手前だけを無いものとする。区画ごとの判断も、ブロックごとの判断と食い違わない。 */
    @Test
    void onlyWhatIsBeforeTheWindowIsCut() {
        for (Direction into : Direction.Plane.HORIZONTAL) for (int plane = -33; plane <= 33; plane++) {
            Cut cut = new Cut(into, plane);
            boolean ax = into.getAxis() == Direction.Axis.X;
            for (int s = -4; s <= 4; s++) {
                int front = 0;
                for (int i = 0; i < 16; i++) {
                    int at = s * 16 + i, x = ax ? at : 7, z = ax ? 7 : at;
                    if (cut.front(x, z)) front++;
                    assertEquals(!cut.front(x, z), cut.behind(new Vec3(x + 0.5, 0, z + 0.5)), into + " " + plane + " " + at);
                }
                int sx = ax ? s : 0, sz = ax ? 0 : s;
                assertEquals(front == 16, cut.frontSection(sx, sz), into + " " + plane + " 区画 " + s);
                assertTrue(front == 0 || front == 16 || cut.touches(sx, sz), "途中で切れる区画は、組み直す");
                if (s == cut.first()) assertTrue(front < 16, "奥の側の最初の区画には、奥のブロックがある");
            }
        }
    }

    /** 窓からは奥へだけ見通す。塞がった区画の向こうへは、横から回れるときだけ届く。 */
    @Test
    void looksOnlyInward() {
        Sight sight = new Sight(3, 1);
        VisibilitySet shut = new VisibilitySet();
        SectionMesh open = new SectionMesh(new SectionMesh.Quads[Layer.GROUPS], null, new int[0]), wall = new SectionMesh(new SectionMesh.Quads[Layer.GROUPS], shut, new int[0]);
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) sight.put(sight.at(x, 0, z), open);
        sight.trace(List.of(sight.at(0, 0, 0)), Direction.SOUTH);
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) assertEquals(z >= 0, sight.sees(sight.at(x, 0, z)), x + " " + z);

        for (int x = -3; x <= 3; x++) sight.put(sight.at(x, 0, 1), wall);
        for (int side : new int[] {-4, 4}) sight.put(sight.at(side, 0, 1), wall);
        sight.trace(List.of(sight.at(0, 0, 0), -1), Direction.SOUTH); // 範囲の外の区画（-1）は飛ばす
        assertTrue(sight.sees(sight.at(0, 0, 1)), "壁の表は見える");
        assertFalse(sight.sees(sight.at(0, 0, 2)), "壁の向こうは見えない");
    }

    /** 「画面を消す」の当たり（{@link Idle}）は、頁が描く場所と同じ。遊んでいる間は出ない。 */
    @Test
    void theMenuIsWhereItIsDrawn() throws Exception {
        String template = "mcworld:pane_test", id = "pane_test";
        ClientTemplateManager.registerTemplate(template, Files.readString(Path.of("src/devTest/resources/assets/mcworld/world.html")));
        try {
            EnderFrameClientInit.handleOpenUiPacket(template, id, new CompoundTag());
            var s = ClientWebManager.getSession(id);
            s.requestResize(FACE.width() * FACE.pageUnits(), FACE.height() * FACE.pageUnits());
            s.dom().getBody().getClassList().add("full");
            SessionTesting.step(s, 1000);
            var button = s.dom().querySelector("#menu div");
            assertEquals(0, button.getBoundingClientRect().getWidth(), "遊んでいる間");
            s.dom().getElementById("menu").getClassList().add("on");
            SessionTesting.step(s, 1016);
            DOMRect r = button.getBoundingClientRect();
            assertTrue(r.getWidth() > 0);
            for (double[] d : new double[][] {{0, 0, 1}, {1, 1, 1}, {0, 1, 1}, {1, 0, 1}, {-0.05, 0.5, 0}, {1.05, 0.5, 0}, {0.5, -0.1, 0}, {0.5, 1.1, 0}}) {
                double x = r.getLeft() + d[0] * r.getWidth(), y = r.getTop() + d[1] * r.getHeight();
                assertEquals(d[2] == 1, Idle.off(FACE, new Spot(x * Face.DENSITY, y * Face.DENSITY)), x + ", " + y);
            }
        } finally {
            ClientWebManager.clearSession(id);
            ClientTemplateManager.clearCache();
        }
    }
}
