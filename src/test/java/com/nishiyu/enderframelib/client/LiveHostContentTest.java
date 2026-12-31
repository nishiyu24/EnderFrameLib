package com.nishiyu.enderframelib.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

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

    @Test
    void aStillSceneIsNotRedrawn() {
        assertFalse(secondFrameDraws("<mc-scene style='width:64px;height:64px'></mc-scene>"));
        assertFalse(secondFrameDraws("<mc-scene auto-rotate='false' style='width:64px;height:64px'></mc-scene>"));
    }
}
