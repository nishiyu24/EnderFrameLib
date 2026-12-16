package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.core.paint.RenderFrame;
import com.nishiyu.enderframelib.core.paint.scene.DrawOps;
import com.nishiyu.enderframelib.core.paint.scene.SceneLocation;
import com.nishiyu.enderframelib.core.paint.scene.SceneQuery;

/**
 * セッションの論理の側が確定したフレームと、描画の側が要るその時の事実（M3f-9b。計画書 §1.18 決定 CE）。論理のスレッドが
 * {@link SessionContext} の欄 1 つに置き、Minecraft の描画スレッドはこれだけを読む（DOM・ビューの可変の欄・入力の状態を読まない）。
 *
 * @param frame   確定したフレーム（シーン・property tree・利用者の平行移動。除く節と時刻は描く側が入れる）
 * @param rootW   組んだときのビューポートの幅（CSS px）
 * @param rootH   組んだときのビューポートの高さ
 * @param hoveredId ホバー中の要素の ID（無ければ空）
 * @param overlay シーンの外の重ね描き（要素の {@code data-ghost-item} の品物、{@link SessionOverlay}、その上に編集中の欄のキャレット・
 *                選択と開いている {@code <select>} の一覧。無ければ {@link DrawOps#EMPTY}）
 * @param editing 欄を編集中か一覧が開いている（キーと文字を画面が消費するかの答え。重ね描きにキャレットか一覧がある）
 */
public record SessionFrame(RenderFrame frame, int rootW, int rootH, String hoveredId, DrawOps overlay, boolean editing) {

    /** 描くシーンがあるか。 */
    public boolean hasScene() {
        return frame.scene() != null;
    }

    /**
     * このフレームのシーンで {@code (x, y)} の下にある要素（無ければ null）。論理のスレッドがすぐ答えられないときに、入力の答え（画面が
     * 押下を消費するか）をこのフレームから出す（決定 CE ②）。
     */
    public com.nishiyu.enderframelib.core.paint.scene.SceneHit hit(double x, double y) {
        return frame.hit(x, y);
    }

    /** このフレームのシーンにある動画（シーンが無ければ空）。 */
    public java.util.List<com.nishiyu.enderframelib.core.paint.scene.SceneVideo> videos() {
        return frame.scene() == null ? java.util.List.of() : com.nishiyu.enderframelib.core.paint.scene.SceneMedia.videos(frame.scene().scene());
    }

    /** ID が {@code id} の要素の、このフレームのシーンの上の位置（無ければ null）。 */
    public SceneLocation locate(String id) {
        if (frame.scene() == null || id == null || id.isEmpty()) return null;
        return SceneQuery.locateById(frame.scene().scene(), frame.scene().properties(), id);
    }
}
