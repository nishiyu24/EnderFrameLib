package com.nishiyu.enderframelib.resource;

import com.nishiyu.enderframelib.api.state.PageControl;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * ページの部品（{@link PageControl}）を、ページの値として運ぶ形（EF15-1）。{@link EntityPoses} と同じく、後から見る人・差分・保存・開き直しは、値の仕組みが
 * 受け持つ。鍵が部品の種類と要素、値が相手の要素なので、同じ要素への同じ種類の部品は、後から足した方になる。
 */
public final class ControlValues {
    private static final String PREFIX = "@control:";

    private ControlValues() {}

    public static boolean isKey(String key) { return key.startsWith(PREFIX); }

    public static String key(PageControl control) { return PREFIX + name(control.kind()) + ":" + control.elements(); }

    /** 値（色の選択なら空）。 */
    public static String text(PageControl control) { return control.part(); }

    /** ページの値 {@code values} にある部品（鍵の順）。読めないものは、無いものとする（サーバーの値は、どんな字でもありうる）。 */
    public static List<PageControl> read(Map<String, String> values) {
        List<PageControl> controls = new ArrayList<>();
        new TreeMap<>(values).forEach((key, part) -> {
            if (!isKey(key)) return;
            for (PageControl.Kind kind : PageControl.Kind.values()) {
                String start = PREFIX + name(kind) + ":";
                if (!key.startsWith(start)) continue;
                try {
                    controls.add(new PageControl(kind, key.substring(start.length()), part));
                } catch (IllegalArgumentException e) { // 長すぎる・空のセレクター
                    return;
                }
            }
        });
        return List.copyOf(controls);
    }

    private static String name(PageControl.Kind kind) { return kind.name().toLowerCase(Locale.ROOT); }
}
