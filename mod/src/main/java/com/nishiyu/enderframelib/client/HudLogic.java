package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.common.Document;
import com.nishiyu.enderframelib.common.FrameRender;
import com.nishiyu.enderframelib.core.dom.Bindings;
import com.nishiyu.enderframelib.core.dom.node.HtmlNode;
import com.nishiyu.enderframelib.core.dom.node.NodeBuild;
import com.nishiyu.enderframelib.core.paint.RenderFrame;

import java.util.Map;
import java.util.function.Consumer;

/**
 * HUD と追跡表示の論理の側（M3f-9b。計画書 §1.18 決定 CE。以前は描画のパッケージの {@code WebHudRenderer} が Minecraft の描画スレッドで
 * DOM を書き、板を組んでいた）。Minecraft のスレッドは画面の大きさ・照準の先のデータ・テンプレート変数の値を集めて渡すだけで、DOM を書くのと
 * 組むのはセッションの論理のスレッド（{@link SessionContext#post}）。
 */
public final class HudLogic {
    private HudLogic() {}

    /**
     * 1 フレームの HUD の論理の側（論理のスレッド）: ビューポートを画面に合わせ、照準の先のデータが変わっていれば（{@code data} が null で
     * なければ）テンプレートへ写す。
     *
     * @param data 照準の先のデータ（変わっていなければ null。空なら HUD の器を隠す）
     * @param env  テンプレート変数の値（Minecraft のスレッドで写したもの。{@code data} が null なら null）
     */
    public static void frameStart(SessionContext session, int virtualWidth, int virtualHeight, Map<String, String> data, Map<String, String> env) {
        var view = session.view();
        if (view.rootW() != virtualWidth || view.rootH() != virtualHeight) view.recomputeLayout(virtualWidth, virtualHeight);
        if (data == null) return;
        HudTemplateConfig config = session.hudConfig();
        HtmlNode root = view.rootNode();
        HtmlNode container = config != null && config.templateRoot != null && root != null ? root.getElementById(config.containerId) : null;
        if (container == null) {
            session.setLastHudData(null); // 写せなかった: 文書が届いたら同じデータでも写し直す
            return;
        }
        if (data.isEmpty()) {
            container.setStyleProperty("display", "none");
        } else {
            container.setStyleProperty("display", config.origDisplay);
            HtmlNode cloned = config.templateRoot.cloneNode();
            Bindings.applyHudTemplateData(cloned, data, env);
            NodeBuild.clearChildren(container);
            for (HtmlNode child : cloned.children()) NodeBuild.appendChild(container, child);
        }
        view.requestRender();
    }

    /** 組んだ追跡表示の板（シーンつきのフレームと大きさ）。 */
    public record TrackerBoard(RenderFrame frame, int width, int height) {}

    /**
     * 追跡表示の板を 1 枚組む（論理のスレッド。テンプレートを写し、セッションの文書の CSS で部分木を組む）。組めたら {@code done} へ渡す
     * （文書がまだ無ければ渡さない）。
     */
    public static void buildTracker(SessionContext session, TrackerEntry entry, Map<String, String> data, Map<String, String> env,
                                    long nowMs, Consumer<TrackerBoard> done) {
        Document doc = session.view().document();
        if (doc == null) return;
        HtmlNode instance = entry.templateNode.cloneNode();
        Bindings.applyHudTemplateData(instance, data, env);
        instance.setAttribute("style", instance.getAttributeOr("style", "") + "; display: flex;");
        FrameRender.Frame frame = FrameRender.subtree(instance, doc.sheet, 1000, 1000, null, McFontResolver.INSTANCE);
        // 板ごとの 1 回の組み立て（静止した板は描画器が前の画素を使い回せる。錨の補間はこの時刻に始め、描くときに時刻を進める）
        done.accept(new TrackerBoard(frame.renderFrameAt(nowMs), Math.round(frame.scene().root.w), Math.round(frame.scene().root.h)));
    }
}
