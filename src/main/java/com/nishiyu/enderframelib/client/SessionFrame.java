package com.nishiyu.enderframelib.client;

import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.host.FrameSnapshot;

import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * セッションの論理の側が確定したフレームと、描画の側が要るその時の事実（M3f-9b。M6f-7C でエンジンの内部の型を公開の {@link FrameSnapshot} と
 * 要素のハンドルにした）。論理のスレッドが {@link SessionContext} の欄 1 つに置き、Minecraft の描画スレッドはこれだけを読む（DOM・入力の状態を
 * 読まない）。
 *
 * @param committed 確定したフレーム（まだ確定していなければ null）
 * @param width     ビューの幅（CSS px）
 * @param height    ビューの高さ
 * @param mounted   エンティティの上に描く要素（{@link MarkedElements#MOUNT_ENTITY}）。HUD はこれを描かない
 * @param ghosts    ゴーストのアイテム（要素とアイテムの名前。面は貼ったテクスチャの上に描く）
 * @param slots     メニューの枠の要素（同じ番号は後のものが勝つ）
 * @param editing   テキスト欄を編集中か一覧が開いている（キーと文字を画面が消費するかの答え）
 * @param video     ページに {@code <video>} がある（ワールドの面で小さく映っても、描き直しを減らさない）
 * @param root      文書の根の要素（{@link FrameSnapshot#scrollContainersAt} が、ページの全体として返すもの。文書が無ければ null）
 * @param speech    読み上げるもの（読み上げを頼まれていなければ null。{@link SessionContext#narrate}）
 */
public record SessionFrame(FrameSnapshot committed, int width, int height, List<ElementHandle> mounted, List<Ghost> ghosts, List<MenuSlot> slots,
                           boolean editing, boolean video, @Nullable ElementHandle root, @Nullable PageSpeech speech) {

    /** ゴーストのアイテム 1 つ。 */
    public record Ghost(ElementHandle element, String item) {}

    /** メニューの枠の要素 1 つと、枠の番号。 */
    public record MenuSlot(ElementHandle element, int index) {}

    /** まだ何も確定していないセッションの事実。 */
    static SessionFrame empty(int width, int height) {
        return new SessionFrame(null, width, height, List.of(), List.of(), List.of(), false, false, null, null);
    }

    /** 描くシーンがあるか。 */
    public boolean hasScene() {
        return committed != null;
    }
}
