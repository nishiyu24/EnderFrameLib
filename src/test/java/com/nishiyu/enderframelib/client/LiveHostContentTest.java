package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.state.EntityPose;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * 時刻で動く Minecraft の中身（{@code <mc-scene auto-rotate="true">}・{@code <mc-entity>}）は、文書が変わらなくてもフレームごとに描き直す
 * （M6f-7C。ビューは変わらないフレームを描かないので、ゲームの中で自動で回る場面が止まって見えた不具合の再現）。止まっている場面は描き直さない。
 */
class LiveHostContentTest {
    private static final String ID = "live_host_content";

    @AfterEach
    void tearDown() {
        ClientWebManager.clearSession(ID);
    }

    /** 文書 {@code body} を読み、2 フレーム目を描いたか（1 フレーム目は必ず描く）。 */
    private static boolean secondFrameDraws(String body) {
        SessionContext s = ClientWebManager.getOrCreateSession(ID);
        s.loadLocalHtml("<body style='margin:0'>" + body + "</body>", 200, 100);
        SessionTesting.step(s, 16);
        assertTrue(s.view().render(s.frame().committed(), 16), "最初のフレームは描く");
        SessionTesting.step(s, 32);
        boolean drew = s.view().render(s.frame().committed(), 32);
        ClientWebManager.clearSession(ID);
        return drew;
    }

    @Test
    void anAutoRotatingSceneIsRedrawnEveryFrame() {
        assertTrue(secondFrameDraws("<mc-scene auto-rotate='true' style='width:64px;height:64px'></mc-scene>"));
    }

    @Test
    void theDataSpellingOfAutoRotateAlsoRedraws() {
        // サンプルのページ（item_block_test.html）の綴り。M9-3B から MOD は auto-rotate しか読まず、ページの場面が回らなかった
        assertTrue(secondFrameDraws("<mc-scene data-auto-rotate='true' style='width:64px;height:64px'></mc-scene>"));
        assertTrue(WebSceneContext.autoRotates(null, "true"));
        assertTrue(WebSceneContext.autoRotates("TRUE", null));
        assertFalse(WebSceneContext.autoRotates("false", "true"), "両方あれば auto-rotate が勝つ");
    }

    @Test
    void anEntityIsRedrawnEveryFrame() {
        assertTrue(secondFrameDraws("<mc-entity entity='minecraft:zombie' style='width:64px;height:64px'></mc-entity>"));
    }

    /** 向きを決めたエンティティは、向きが変わったときだけ描き直す。止めれば、見ている人自身でも描き直さず、ページが休む（EF14-2）。 */
    @Test
    void anEntityThatDoesNotMoveIsDrawnOnlyWhenItsPoseChanges() {
        SessionContext s = ClientWebManager.getOrCreateSession(ID);
        s.loadLocalHtml("<body style='margin:0'><mc-entity id='z' entity='minecraft:zombie'></mc-entity><mc-entity id='me'></mc-entity></body>", 200, 100);
        s.stateStore().entityPose("z", EntityPose.facing(30));
        s.stateStore().entityPose("me", EntityPose.TURNING.asStill());
        assertEquals(List.of(true, false, false, false), draws(s, 0, 4), "2 フレーム目からは描かない");
        s.stateStore().entityPose("z", EntityPose.facing(-30).withScale(2));
        assertEquals(List.of(true, false, false), draws(s, 4, 3), "向きを変えたら 1 回だけ描く");
        s.stateStore().entityPose("me", EntityPose.facing(0));
        assertEquals(List.of(true, true, true), draws(s, 7, 3), "見ている人自身は、止めなければ動き続ける");
        s.stateStore().entityPose("me", EntityPose.TURNING.asStill());
        assertEquals(List.of(true, false, false), draws(s, 10, 3));
        s.stateStore().entityPose("z", null);
        assertEquals(List.of(true, true, true), draws(s, 13, 3), "向きを外すと、また回る");
        assertEquals(EntityPose.TURNING, s.stateStore().entityPose("z"));
    }

    /** {@code first} 番目からの {@code count} フレームを、それぞれ描いたか。 */
    private static List<Boolean> draws(SessionContext s, int first, int count) {
        List<Boolean> drew = new ArrayList<>();
        for (int i = first; i < first + count; i++) {
            double at = 16 * (i + 1);
            SessionTesting.step(s, at);
            drew.add(s.view().render(s.frame().committed(), at));
        }
        return drew;
    }

    @Test
    void aStillSceneIsNotRedrawn() {
        assertFalse(secondFrameDraws("<mc-scene style='width:64px;height:64px'></mc-scene>"));
        assertFalse(secondFrameDraws("<mc-scene auto-rotate='false' style='width:64px;height:64px'></mc-scene>"));
    }
}
