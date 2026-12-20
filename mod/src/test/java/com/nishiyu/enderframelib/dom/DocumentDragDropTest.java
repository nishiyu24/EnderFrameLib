package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.host.BulixEngine;
import io.github.bulixengine.host.HostInput;
import io.github.bulixengine.host.MouseButton;
import io.github.bulixengine.host.View;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MOD の画面の要素のドラッグ＆ドロップ（M6f-7D で MOD の自前の {@code WebDragDropController} をやめ、エンジンの HTML のドラッグ＆ドロップ
 * 〔M6f-3F〕の上の {@link DocumentDragDrop} にした）。公開のビューにポインタの動きだけを入れ、画面の受け皿 {@code onWebDrop} の 3 つ組が届くか。
 */
class DocumentDragDropTest {

    private static final String PAGE = "<html><body style='margin:0'>"
            + "<div id='card' draggable='true' style='position:absolute;left:10px;top:10px;width:60px;height:40px'>card</div>"
            + "<div id='slot' ondrop='equip' style='position:absolute;left:150px;top:10px;width:60px;height:40px'>slot</div>"
            + "<div id='bin' style='position:absolute;left:150px;top:100px;width:60px;height:40px'>bin</div>"
            + "<div style='position:absolute;left:10px;top:100px;width:60px;height:40px'>nameless</div>"
            + "</body></html>";

    private static List<String> drag(double toX, double toY) {
        List<String> drops = new ArrayList<>();
        try (View v = BulixEngine.html(PAGE).size(300, 200).manualTime().build()) {
            v.frame(0, true);
            DocumentDragDrop.attach(v.window().getDocument(), (dragged, target, action) -> drops.add(dragged + ">" + target + ":" + action));
            v.input().dispatch(HostInput.pointerMove(30, 30));
            v.input().dispatch(HostInput.pointerButton(MouseButton.LEFT, true));
            v.input().dispatch(HostInput.pointerMove(60, 60));
            v.input().dispatch(HostInput.pointerMove(toX, toY));
            v.input().dispatch(HostInput.pointerButton(MouseButton.LEFT, false));
            v.frame(16, true);
        }
        return drops;
    }

    @Test
    void droppingOnAnElementWithAnIdReachesTheScreenWithItsAction() {
        assertEquals(List.of("card>slot:equip"), drag(170, 30));
    }

    @Test
    void elementsWithoutAnActionStillReceiveTheDropWithAnEmptyAction() {
        assertEquals(List.of("card>bin:"), drag(170, 120));
    }

    @Test
    void elementsWithoutAnIdAreNotDropTargets() {
        assertTrue(drag(30, 120).isEmpty(), "id の無い要素の上（受け手が body も含めて無い）では落とさない");
    }
}
