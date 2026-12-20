package com.nishiyu.enderframelib.client;

import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.host.FrameSnapshot;

import java.util.List;

/**
 * セッションの論理の側が確定したフレームと、描画の側が要るその時の事実（M3f-9b。M6f-7C でエンジンの内部の型を公開の {@link FrameSnapshot} と
 * 要素のハンドルにした）。論理のスレッドが {@link SessionContext} の欄 1 つに置き、Minecraft の描画スレッドはこれだけを読む（DOM・入力の状態を
 * 読まない）。
 *
 * @param committed 確定したフレーム（まだ確定していなければ null）
 * @param width     ビューの幅（CSS px）
 * @param height    ビューの高さ
 * @param videos    文書の動画（{@code <video src>}）
 * @param mounted   エンティティの上に描く要素（{@link MarkedElements#MOUNT_ENTITY}）。HUD はこれを描かない
 * @param ghosts    ゴーストの品物（要素と品物の名前。面は貼ったテクスチャの上に描く）
 * @param editing   テキスト欄を編集中か一覧が開いている（キーと文字を画面が消費するかの答え）
 */
public record SessionFrame(FrameSnapshot committed, int width, int height, List<ElementHandle> mounted, List<Ghost> ghosts,
                           boolean editing, List<Video> videos) {

    /** ゴーストの品物 1 つ。 */
    public record Ghost(ElementHandle element, String item) {}

    /** 文書の動画 1 つ（{@code <video src>}。再生を保つ・音を合わせるために Minecraft のスレッドが読む）。 */
    public record Video(String src, boolean loop, boolean muted) {}

    /** まだ何も確定していないセッションの事実。 */
    static SessionFrame empty(int width, int height) {
        return new SessionFrame(null, width, height, List.of(), List.of(), false, List.of());
    }

    /** 描くシーンがあるか。 */
    public boolean hasScene() {
        return committed != null;
    }
}
