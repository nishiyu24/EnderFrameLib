package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.common.TextEditController;
import com.nishiyu.enderframelib.core.paint.OverlayOps;
import com.nishiyu.enderframelib.core.paint.scene.DrawOps;
import com.nishiyu.enderframelib.core.paint.scene.SceneLocation;

/**
 * 論理の側の部品（M3f-9b で描画の側の {@code client.renderer} から移した。確定のときに組み、描画の側は {@link SessionFrame#caret} を読む）。
 * 編集中の欄の選択・未確定文字列・キャレットと、開いている {@code <select>} の一覧（M4-3b。{@code SelectController}）を、面の項目の後ろに重ね描きの命令で足す（M3a。M3b-4.30b から詰めた命令 {@link DrawOps}）。
 * 欄の位置・書体はシーンから引き（{@link SessionContext#locate}）、値と編集の状態はスタンドアロンのビューと同じ部品
 * {@link TextEditController}（M4-3a。以前は隠した {@code EditBox} と textarea 用の別の状態）。
 */
public final class SessionEditOverlay {

    private SessionEditOverlay() {}

    /** 論理のスレッドで、確定するフレームに添える重ね描きを組む（M3f-9b。描画の側は {@code SessionFrame#caret} を読む）。 */
    public static DrawOps caretItems(SessionContext session) {
        if (session == null) return DrawOps.EMPTY;
        if (session.input().select().isOpen()) { // 一覧が開いている間はキャレットを描かない（スタンドアロンと同じ）
            OverlayOps out = new OverlayOps();
            session.input().select().overlay(out);
            return out.build();
        }
        String renderId = session.input().activeInputId(), baseId = session.input().activeInputBaseId();
        if (renderId == null || renderId.isEmpty() || baseId == null || baseId.isEmpty()) return DrawOps.EMPTY;
        SceneLocation field = session.view().locate(baseId); // 画面の上の位置（スクロール・sticky を足した位置）
        if (field == null || field.node() == null) return DrawOps.EMPTY;
        if (!TextEditController.isTextField(field.node())) return DrawOps.EMPTY;
        OverlayOps out = new OverlayOps();
        session.input().textEdit().overlay(out, field.node());
        return out.build();
    }
}
