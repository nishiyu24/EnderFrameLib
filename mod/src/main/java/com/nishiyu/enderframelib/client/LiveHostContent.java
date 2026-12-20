package com.nishiyu.enderframelib.client;

import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;

import java.util.ArrayList;
import java.util.List;

/**
 * 時刻で動く Minecraft の中身（自動で回る {@code <mc-scene auto-rotate="true">}〔{@code data-auto-rotate} も〕と、待機の動きをする {@code <mc-entity>}）を、フレームごとに
 * ビューへ描き直させる（{@code view.invalidate().paint}。M6f-7C）。ビューは文書が変わらなければ描かないので、ホストが描く中身が時刻で変わる
 * 要素はホストが知らせる。知らせるのは印の要素だけで、数は動いている要素に比例する（文書の大きさに比例しない。決定 Y）。論理の側だけが使う。
 */
final class LiveHostContent {
    private final MarkedElements elements = new MarkedElements("auto-rotate", "mc-scene, mc-entity");
    private long version = -1;
    private List<Element> live = List.of();
    private List<ElementHandle> handles = List.of();

    /** 文書 {@code doc} の動く中身の要素を、ビュー {@code view} の次のフレームで描き直させる。 */
    void invalidate(View view, Document doc) {
        List<Element> now = elements.elements(doc);
        if (elements.version() != version) { // 要素が出入りしたときだけハンドルを作り直す
            version = elements.version();
            List<ElementHandle> out = new ArrayList<>(now.size());
            for (Element el : now) out.add(view.elements().handle(el));
            live = now;
            handles = List.copyOf(out);
        }
        for (int i = 0; i < handles.size(); i++) {
            Element el = live.get(i);
            // 場面は auto-rotate（data-auto-rotate）が true の間だけ（値はフレームごとに見る。操作で動いたときは SceneGestures が知らせる）
            if ("mc-scene".equalsIgnoreCase(el.getLocalName())
                    && !WebSceneContext.autoRotates(el.getAttribute("auto-rotate"), el.getAttribute("data-auto-rotate"))) continue;
            view.invalidate().paint(handles.get(i));
        }
    }
}
