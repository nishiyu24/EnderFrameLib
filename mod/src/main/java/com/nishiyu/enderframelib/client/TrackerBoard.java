package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.content.McHostElements;
import io.github.bulixengine.common.HostedViews;
import io.github.bulixengine.web.DOMRect;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.host.FrameSnapshot;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.Element;

import java.util.Map;
import java.util.Optional;

/**
 * 追跡表示の板 1 枚（エンティティ 1 体の上に出す表示。PUBLIC_API_DESIGN の M6f-7C）。以前は論理の側がセッションの文書の部分木を内部の
 * {@code FrameRender.subtree} で 1 回だけ組んでいた。今は板ごとの小さな公開の {@link View} に、テンプレートを写した部分木とセッションの
 * 作者の CSS を読ませ、確定したフレームの部分木の箱（{@link #size}）だけを貼る。
 *
 * <p>作る・描く・閉じるのは Minecraft の描画スレッド（GPU のビュー）。中身を作るのはセッションの論理の側（{@link #update}）、板の論理の
 * 1 フレームは板の列（{@link #step}）。</p>
 */
public final class TrackerBoard implements AutoCloseable {
    /** 板のビューの大きさ（CSS px。部分木はこの中で絶対配置の縮めた大きさに組む）。 */
    static final int VIEW_W = 512, VIEW_H = 256;
    private static final String BOARD_CSS = "html,body{margin:0;padding:0;background:transparent;overflow:hidden}"
            + "body>*{position:absolute;left:0;top:0}";

    private final View view;
    private final SessionLoop loop = new SessionLoop(ClientLogicThreads.executor());
    private volatile ElementHandle root;

    TrackerBoard(String sessionId) {
        this.view = ClientViews.create(VIEW_W, VIEW_H, 1f, b -> b.extension(new McHostElements())
                .extension(HostedViews.extension(new com.nishiyu.enderframelib.client.renderer.SessionPaint.Hooks(sessionId + "#tracker"))));
    }

    /** 板を作る（Minecraft の描画スレッド）。 */
    public static TrackerBoard open(String sessionId) {
        return new TrackerBoard(sessionId);
    }

    public View view() {
        return view;
    }

    /**
     * セッション {@code session} の論理の側で、テンプレート {@code entry} にデータ {@code data}・変数 {@code env} を写した部分木を板に読ませる
     * （文書がまだ無ければ何もしない）。
     */
    public void update(SessionContext session, TrackerEntry entry, Map<String, String> data, Map<String, String> env) {
        session.post(() -> {
            String html = HudLogic.trackerHtml(session, entry, data, env);
            if (html == null) return;
            loop.post(() -> {
                if (view.isClosed()) return;
                view.load("<!DOCTYPE html><html><head><style>" + BOARD_CSS + "</style>" + html + "</html>");
                view.post(w -> {
                    Element first = w.getDocument().getBody() != null ? w.getDocument().getBody().getFirstElementChild() : null;
                    root = first != null ? view.elements().handle(first) : null;
                });
                view.stepLogic(net.minecraft.Util.getMillis());
            });
        });
    }

    /** 板の論理の 1 フレームを頼む（描画の合図ごと。動く中身・読み込み中の画像があるときだけ進める）。 */
    public void step(long nowMs) {
        if (view.isClosed() || view.untilNextFrameMs() > 0) return;
        loop.post(() -> {
            if (!view.isClosed()) view.stepLogic(nowMs);
        });
    }

    /** 確定したフレームの部分木の箱（まだ組んでいなければ空）。 */
    public Optional<DOMRect> size() {
        ElementHandle r = root;
        if (r == null) return Optional.empty();
        return view.frames().committed().flatMap(f -> f.bounds(r)).filter(b -> b.getWidth() > 0 && b.getHeight() > 0);
    }

    /** 確定したフレーム（まだ無ければ空）。 */
    public Optional<FrameSnapshot> committed() {
        return view.frames().committed();
    }

    /** 板を閉じる（Minecraft の描画スレッド）。 */
    @Override
    public void close() {
        if (!view.isClosed()) view.close();
    }
}
