package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.api.state.EntityPose;
import io.github.bulixengine.host.ElementHandle;
import io.github.bulixengine.host.View;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * 時刻で動く Minecraft の中身（自動で回る {@code <mc-scene auto-rotate="true">}〔{@code data-auto-rotate} も〕と、回るか、見ている人自身を映す {@code <mc-entity>}）を、フレームごとに
 * ビューへ描き直させる（{@code view.invalidate().paint}。M6f-7C）。ビューは文書が変わらなければ描かないので、ホストが描く中身が時刻で変わる
 * 要素はホストが知らせる。知らせるのは印の要素だけで、数は動いている要素に比例する（文書の大きさに比例しない。決定 Y）。{@link #untilNext} のほかは、論理の側だけが使う。
 */
final class LiveHostContent {
    private final MarkedElements elements = new MarkedElements("auto-rotate", "mc-scene, mc-entity");
    private final TurningItems items = new TurningItems();
    /** 場面を引くセッション（Java の口で変えた場面も描き直させる。M6f-7F）。 */
    private final String sessionId;
    private long version = -1;
    private List<Element> live = List.of();
    private List<ElementHandle> handles = List.of();
    /** 要素ごとに前のフレームで見た場面の変更の回数（{@link WebSceneContext#changes}）。 */
    private long[] seen = new long[0];
    /** 要素ごとに前のフレームで見たエンティティの立たせ方（場面の要素は null のまま）。 */
    private EntityPose[] poses = new EntityPose[0];
    private final Function<String, EntityPose> poseOf;

    /** @param poseOf 要素の id → エンティティの立たせ方 */
    LiveHostContent(String sessionId, Function<String, EntityPose> poseOf) {
        this.sessionId = sessionId;
        this.poseOf = poseOf;
    }

    /** 文書 {@code doc} の動く中身の要素を、ビュー {@code view} の時刻 {@code at} のフレームで描き直させる。次のフレームもまた動くものがあれば true。 */
    boolean invalidate(View view, Document doc, double at) {
        items.before(view, doc, at);
        boolean moving = false;
        List<Element> now = elements.elements(doc);
        if (elements.version() != version) { // 要素が出入りしたときだけハンドルを作り直す
            version = elements.version();
            List<ElementHandle> out = new ArrayList<>(now.size());
            for (Element el : now) out.add(view.elements().handle(el));
            live = now;
            handles = List.copyOf(out);
            seen = new long[now.size()];
            java.util.Arrays.fill(seen, -1L);
            poses = new EntityPose[now.size()];
        }
        for (int i = 0; i < handles.size(); i++) {
            Element el = live.get(i);
            // 場面は auto-rotate（data-auto-rotate）が true の間だけ（値はフレームごとに見る。操作で動いたときは SceneGestures が知らせる）
            // Java の口（EnderScreen#getScene）や操作で場面を変えたときも 1 回描き直させる
            if ("mc-scene".equalsIgnoreCase(el.getLocalName())) {
                String key = sceneKey(el);
                WebSceneContext scene = key.isEmpty() ? null : WebSceneContext.get(sessionId, key);
                long changes = scene != null ? scene.changes() : 0L;
                boolean changed = changes != seen[i];
                seen[i] = changes;
                boolean rotates = WebSceneContext.autoRotates(el.getAttribute("auto-rotate"), el.getAttribute("data-auto-rotate"));
                moving |= rotates;
                if (!changed && !rotates) continue;
            } else {
                EntityPose pose = poseOf.apply(sceneKey(el));
                boolean changed = !pose.equals(poses[i]);
                poses[i] = pose;
                // 回っていなければ、自分から動くのは、見ている人自身だけ（ほかは、このページのために作った、時の進まないエンティティ）
                boolean moves = pose.turning() || !pose.still() && EntitySpecs.isSelf(EntitySpecs.of(el::getAttribute));
                moving |= moves;
                if (!changed && !moves) continue;
            }
            view.invalidate().paint(handles.get(i));
        }
        return moving;
    }

    /** フレームを組み終えた（{@code shown} はページが見えているか）。 */
    void settled(Document doc, boolean shown) { items.after(doc, shown); }

    /** 時刻 {@code now} から、次に中身が替わるまで（ミリ秒。毎フレーム動くもの〔{@link #invalidate}〕は数えない）。どのスレッドからでもよい。 */
    double untilNext(double now) { return items.untilNext(now); }

    /**
     * 場面とエンティティの要素の鍵（作者の {@code id}。レンダラー〈{@code McContent}〉と操作〈{@link SceneGestures}〉・Java の口が同じ場面を引く）。id の無い
     * 場面はレンダラーが要素ごとの鍵で持ち、Java の口からは引けない（空を返す）。
     */
    static String sceneKey(Element el) {
        String id = el.getId();
        return id == null ? "" : id;
    }
}
