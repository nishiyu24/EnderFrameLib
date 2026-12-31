package com.nishiyu.enderframelib.devtest.manual;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * {@code onWebDrop} のサンプルの画面（M6f-7H-7。開発の起動だけ。{@code /efdevc drop}）。ページのカード（{@code draggable}）を箱へ落とすと、
 * MOD のドラッグ＆ドロップ（{@code DocumentDragDrop}）が画面の {@link #onWebDrop} へ「運んだカード・落とした箱・箱の {@code ondrop}」を渡し、
 * ここでページの {@code #last}・{@code #count} にコピーしてクライアントのログへ {@code [efl_sample] drop …} を出す。
 */
public class DropCheckScreen extends AbstractEnderScreen {
    public static final ResourceLocation PAGE = ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "devtest/drop_check.html");
    public static final int WIDTH = 520;
    public static final int HEIGHT = 290;

    private int drops;

    public DropCheckScreen() {
        this("devtest_drop");
    }

    /** セッションの名前を決めて開く（試験）。 */
    public DropCheckScreen(String sessionId) {
        super(Component.literal("onWebDrop check"), sessionId, WIDTH, HEIGHT);
        setHtmlResource(PAGE);
    }

    @Override
    protected void onWebDrop(String draggedId, String dropTargetId, String dropAction) {
        drops++;
        String line = draggedId + " → " + dropTargetId + "（" + dropAction + "）";
        EnderFrameLib.LOGGER.info("[efl_sample] drop {}", line);
        setElementText("last", "最後に落とした: " + line);
        setElementText("count", "落とした回数: " + drops);
    }
}
