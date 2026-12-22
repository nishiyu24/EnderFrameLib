package com.nishiyu.enderframelib.dom;

/** 画面の上で落とした結果の受け皿（{@link DocumentDragDrop}。論理の側で呼ぶ）。 */
@FunctionalInterface
public interface DropSink {
    /** {@code draggedId} の要素を {@code targetId} の要素へ落とした（{@code action} は落とした要素の {@code ondrop}。無ければ空）。 */
    void dropped(String draggedId, String targetId, String action);
}
