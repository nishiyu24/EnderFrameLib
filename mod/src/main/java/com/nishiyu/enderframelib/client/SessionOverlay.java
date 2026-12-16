package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.common.TextEditController;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import com.nishiyu.enderframelib.core.paint.OverlayOps;
import com.nishiyu.enderframelib.core.paint.scene.DrawOps;
import com.nishiyu.enderframelib.core.paint.scene.SceneLocation;

/**
 * セッションのシーンの外の重ね描き（論理の側の部品。M3f-9b で描画の側の {@code client.renderer} から移した。確定のときに組み、描画の側は
 * {@link SessionFrame#overlay} を読む）。描く順に:
 * <ol>
 *   <li>ゴーストの品物（要素の {@code data-ghost-item}。{@link GhostItems}。M9-3B ② でエンジンの箱の描画から移した）: 要素の枠の箱の中央の
 *       16×16 に、ホストの画像の読み手が引く {@code item:} の参照で不透明度 0.85 で描く（Minecraft のスロットの品物と同じく、ページの全ての
 *       上に重なる）。重ね描きは切り抜きを持たないので、最も近いスクロールのポートからはみ出す品物は描かない。空の品物
 *       （{@code minecraft:air}）を描かないのはホストの画像の読み手。</li>
 *   <li>編集中の欄の選択・未確定文字列・キャレットと、開いている {@code <select>} の一覧（M4-3b。{@code SelectController}）。欄の位置・書体は
 *       シーンから引き、値と編集の状態はスタンドアロンのビューと同じ部品 {@link TextEditController}（M4-3a）。</li>
 * </ol>
 * 1 つのセッションが 1 つ持つ（ゴーストの品物の要素を覚える）。論理のスレッドだけが使う。
 */
public final class SessionOverlay {
    static final int GHOST_SIZE = 16;
    static final float GHOST_OPACITY = 0.85f;

    /** 組んだ重ね描き {@code ops} と、欄を編集中か一覧が開いているか {@code editing}（{@link SessionFrame#editing}）。 */
    public record Built(DrawOps ops, boolean editing) {}

    private final GhostItems ghosts = new GhostItems();

    /** 確定するフレームに添える重ね描きを組む（論理のスレッド。確定のたびに）。 */
    public Built build(SessionContext session) {
        OverlayOps out = new OverlayOps();
        ghostItems(session, out);
        boolean editing = caretItems(session, out);
        return new Built(out.build(), editing);
    }

    private void ghostItems(SessionContext session, OverlayOps out) {
        ghosts.forEach(session.view().domDocument(), (el, item) -> {
            if (!(el instanceof HtmlNode node)) return;
            SceneLocation loc = session.view().locate(node); // 画面の上の位置（スクロール・sticky を足した位置）
            if (loc == null || loc.displayNone() || loc.w() <= 0 || loc.h() <= 0) return;
            int x = Math.round(loc.x() + (loc.w() - GHOST_SIZE) / 2f), y = Math.round(loc.y() + (loc.h() - GHOST_SIZE) / 2f);
            if (x < loc.portX() || y < loc.portY() || x + GHOST_SIZE > loc.portX() + loc.portW() || y + GHOST_SIZE > loc.portY() + loc.portH()) return;
            out.image(node.key() + "_ghost", x, y, GHOST_SIZE, GHOST_SIZE, "item:" + item, GHOST_OPACITY);
        });
    }

    /**
     * 編集中の欄のキャレット・選択と開いている一覧を {@code out} へ足す。何か足したら（欄を編集中か一覧が開いている）{@code true}。
     */
    static boolean caretItems(SessionContext session, OverlayOps out) {
        int before = out.size();
        if (session.input().select().isOpen()) { // 一覧が開いている間はキャレットを描かない（スタンドアロンと同じ）
            session.input().select().overlay(out);
            return out.size() > before;
        }
        String renderId = session.input().activeInputId(), baseId = session.input().activeInputBaseId();
        if (renderId == null || renderId.isEmpty() || baseId == null || baseId.isEmpty()) return false;
        SceneLocation field = session.view().locate(baseId); // 画面の上の位置（スクロール・sticky を足した位置）
        if (field == null || field.node() == null) return false;
        if (!TextEditController.isTextField(field.node())) return false;
        session.input().textEdit().overlay(out, field.node());
        return out.size() > before;
    }
}
