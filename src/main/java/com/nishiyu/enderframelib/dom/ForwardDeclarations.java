package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.Element;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 「この要素のこのイベントをサーバーへ送る」という宣言（MOD の HTML の決まり。M6f-7D でエンジンの内部から MOD へ移し、公開の DOM だけで読む）。
 *
 * <pre>
 * &lt;button data-forward="click" data-forward-action="buy:sword"&gt;
 * &lt;input  data-forward="input:value change:value" data-forward-action="rename"&gt;
 * &lt;div    data-forward="wheel:point mousedown:target" data-forward-action="pan"&gt;
 * </pre>
 *
 * <p>{@code data-forward} は空白（またはカンマ）区切りの {@code イベント種別[:送る値]}。送る値は {@link Payload} の名前（既定は
 * {@link Payload#DEFAULT}）。{@code data-forward-action} がサーバーのレシーバへ渡るアクション名（{@code name:arg} の形も可。送る値を選んで
 * いなければ、書いた引数が値になる）。宣言した要素の
 * 子孫で起きたイベントも、泡立って届けば転送される。{@code onclick="server:アクション名"} はこの宣言の糖衣で、{@link #declaredActionNames} は
 * 両方を数える。アクション名の無い宣言は宛先が無いので、何も送らない。</p>
 *
 * @param eventType 小文字のイベント種別
 * @param payload   送る値の取り方
 * @param action    サーバーのレシーバへ渡すアクション名（{@code name:arg} の形もある。頭の {@code server:} は外す）
 */
public record ForwardDeclarations(String eventType, Payload payload, String action) {

    public static final String ATTRIBUTE = "data-forward";
    public static final String ACTION_ATTRIBUTE = "data-forward-action";

    private static final String SERVER_ACTION_PREFIX = "server:";

    /** 送る値の取り方。 */
    public enum Payload {
        /** イベントの種類に応じた既定値（入力・変更は現在値、クリックは対象 id と座標、キーは key、ホイールは増分）。 */
        DEFAULT,
        /** フォームの部品の現在値（チェックボックスとラジオは {@code checked} の真偽）。 */
        VALUE,
        /** {@code KeyboardEvent.key}。 */
        KEY,
        /** ポインタの {@code clientX,clientY}（ホイールは増分）。 */
        POINT,
        /** イベントの対象要素の id。 */
        TARGET,
        /** 値なし。 */
        NONE;

        static @Nullable Payload parse(String name) {
            if (name == null || name.isEmpty()) return DEFAULT;
            try {
                return valueOf(name.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException unknown) {
                return null;
            }
        }
    }

    public ForwardDeclarations {
        eventType = eventType.toLowerCase(Locale.ROOT);
        action = withoutPrefix(action.trim());
    }

    /** アクション名に引数が書いてあるか（{@code name:arg}）。 */
    public boolean hasArgument() {
        return action.indexOf(':') >= 0;
    }

    /** 要素 {@code el} 自身に宣言された転送のうち {@code eventType} のもの。 */
    public static List<ForwardDeclarations> declaredOn(Element el, String eventType) {
        String spec = el.getAttribute(ATTRIBUTE), action = el.getAttribute(ACTION_ATTRIBUTE);
        if (spec == null || spec.isBlank() || action == null || action.isBlank()) return List.of();
        String type = eventType.toLowerCase(Locale.ROOT);
        List<ForwardDeclarations> out = new ArrayList<>(1);
        for (String token : spec.trim().split("[\\s,]+")) {
            int colon = token.indexOf(':');
            String t = (colon >= 0 ? token.substring(0, colon) : token).toLowerCase(Locale.ROOT);
            Payload payload = Payload.parse(colon >= 0 ? token.substring(colon + 1) : "");
            if (payload != null && t.equals(type)) out.add(new ForwardDeclarations(t, payload, action));
        }
        return out;
    }

    /**
     * 要素 {@code el} が送出するアクション名の頭（{@code name:arg} の {@code name}）。{@code data-forward-action} と、糖衣の
     * {@code on*="server:…"} の両方を数える。サーバーは受け取ったアクション名を、自分が送出した DOM のこの集合と突き合わせて検証する。
     */
    public static Set<String> declaredActionNames(Element el) {
        Set<String> names = new LinkedHashSet<>();
        addActionHead(names, el.getAttribute(ACTION_ATTRIBUTE));
        for (String name : el.getAttributeNames()) {
            if (!name.regionMatches(true, 0, "on", 0, 2)) continue;
            String value = el.getAttribute(name);
            if (value != null && value.startsWith(SERVER_ACTION_PREFIX)) addActionHead(names, value);
        }
        return names;
    }

    /** 要素 {@code el} の {@code on*="…"} のうち、サーバーへ送ると書いていないものの名前（サーバーを通さずに開いたページの操作）。 */
    public static Set<String> localActionNames(Element el) {
        Set<String> names = new LinkedHashSet<>();
        for (String name : el.getAttributeNames()) {
            String value = name.regionMatches(true, 0, "on", 0, 2) ? el.getAttribute(name) : null;
            if (value != null && !value.startsWith(SERVER_ACTION_PREFIX)) addActionHead(names, value);
        }
        return names;
    }

    private static String withoutPrefix(String action) {
        return action.startsWith(SERVER_ACTION_PREFIX) ? action.substring(SERVER_ACTION_PREFIX.length()) : action;
    }

    private static void addActionHead(Set<String> names, @Nullable String action) {
        if (action == null || action.isBlank()) return;
        String trimmed = withoutPrefix(action.trim());
        int colon = trimmed.indexOf(':');
        String head = colon >= 0 ? trimmed.substring(0, colon) : trimmed;
        if (!head.isEmpty()) names.add(head);
    }
}
