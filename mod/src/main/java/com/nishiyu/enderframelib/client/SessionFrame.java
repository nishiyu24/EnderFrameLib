package com.nishiyu.enderframelib.client;

import io.github.bulixengine.core.paint.ExcludedNodes;
import io.github.bulixengine.core.paint.RenderFrame;
import io.github.bulixengine.core.paint.scene.DrawOps;
import io.github.bulixengine.core.paint.scene.SceneLocation;
import io.github.bulixengine.core.paint.scene.SceneQuery;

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
 * @param mounted エンティティの上に描く要素（{@code data-mount-entity}）の節。HUD はこれを描かない（無ければ null）
 */
public record SessionFrame(RenderFrame frame, int rootW, int rootH, String hoveredId, DrawOps overlay, boolean editing,
                           ExcludedNodes mounted) {

    /** エンティティの上に描く要素の印の属性。 */
    public static final String MOUNT_ATTRIBUTE = "data-mount-entity";

    /**
     * シーン {@code f} で {@link #MOUNT_ATTRIBUTE} を持つ要素の節（シーンの層の DOM の写しで読む。無ければ null）。前に確定したフレーム
     * {@code previous} と同じシーンなら、その値をそのまま使う（層を見直すのはシーンが変わったときだけ。描くフレームごとに文書の大きさの仕事をしない）。
     */
    public static ExcludedNodes mountedIn(RenderFrame f, SessionFrame previous) {
        if (f.scene() == null) return null;
        if (previous != null && previous.frame().scene() != null && previous.frame().scene().scene().root == f.scene().scene().root) {
            return previous.mounted();
        }
        it.unimi.dsi.fastutil.ints.IntArrayList ids = new it.unimi.dsi.fastutil.ints.IntArrayList();
        for (var layer : f.scene().scene().nodeLayers()) if (layer.values().has(MOUNT_ATTRIBUTE)) ids.add(layer.nodeId);
        return ExcludedNodes.of(ids.toIntArray());
    }

    /** 描くシーンがあるか。 */
    public boolean hasScene() {
        return frame.scene() != null;
    }

    /** このフレームのシーンにある動画（シーンが無ければ空）。 */
    public java.util.List<io.github.bulixengine.core.paint.scene.SceneVideo> videos() {
        return frame.scene() == null ? java.util.List.of() : io.github.bulixengine.core.paint.scene.SceneMedia.videos(frame.scene().scene());
    }

    /** ID が {@code id} の要素の、このフレームのシーンの上の位置（無ければ null）。 */
    public SceneLocation locate(String id) {
        if (frame.scene() == null || id == null || id.isEmpty()) return null;
        return SceneQuery.locateById(frame.scene().scene(), frame.scene().properties(), id);
    }
}
