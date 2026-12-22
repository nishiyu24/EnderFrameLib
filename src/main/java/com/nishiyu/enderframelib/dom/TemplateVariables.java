package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;
import io.github.bulixengine.web.Node;
import io.github.bulixengine.web.NodeList;
import io.github.bulixengine.web.Text;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 文書のテンプレート変数（{@code {{@hp}}}・{@code {{i18n:キー}}}・{@code data-i18n}）を、ゲームの値が変わるたびに書き直す（1 つの文書。
 * 論理の側だけで触る。M6f-7D でエンジンの内部の {@code Bindings.applyLocalVariables} とフック {@code tickLocalVariables} から MOD へ移した）。
 *
 * <p>字句を含む文字の節と属性の<b>書かれた元の文</b>を覚え、毎回そこから解く（以前は雛形と書き先に同じ木を渡していたので、1 度解くと字句が
 * 消え、2 度目からは値が変わっても写らなかった〔穴②〕）。後から入れた節は {@link #collect} で覚える。</p>
 */
public final class TemplateVariables {
    private static final Pattern LOCAL = Pattern.compile("\\{\\{@([a-zA-Z0-9_.:-]+)}}");

    private final BiFunction<String, Object[], String> i18n;
    /** 字句を含む文字の節 → 元の文。 */
    private final Map<Text, String> texts = new WeakHashMap<>();
    /** 字句を含む属性を持つ要素 → 属性の名前 → 元の値。 */
    private final Map<Element, Map<String, String>> attributes = new WeakHashMap<>();
    /** {@code data-i18n*} を持つ要素。 */
    private final Map<Element, Boolean> translated = new WeakHashMap<>();
    private Set<String> keys = Set.of();
    private Map<String, String> applied;

    public TemplateVariables(BiFunction<String, Object[], String> i18n) {
        this.i18n = Objects.requireNonNull(i18n, "i18n");
    }

    /** 部分木 {@code root} の字句を覚える（文書を結んだとき・節を足したとき）。新しい字句があれば次の {@link #apply} は値が同じでも書き直す。 */
    public void collect(Node root) {
        Set<String> found = new HashSet<>(keys);
        int before = texts.size() + attributes.size() + translated.size();
        walk(root, found);
        keys = Collections.unmodifiableSet(found);
        if (texts.size() + attributes.size() + translated.size() != before) applied = null;
    }

    /** 覚えた全てを捨てる（文書を替えた・閉じた）。 */
    public void clear() {
        texts.clear();
        attributes.clear();
        translated.clear();
        keys = Set.of();
        applied = null;
    }

    /** 文書が使う変数の鍵（{@code @} 付き。言語で変わる字句があれば {@code @lang}）。空なら変数を集めなくてよい。 */
    public Set<String> keys() {
        return keys;
    }

    /** 値 {@code env} で書き直す（使う鍵の値が前と同じなら何もしない）。書き換えたか。 */
    public boolean apply(Map<String, String> env) {
        if (env == null) return false;
        if (applied != null) {
            boolean same = true;
            for (String k : keys) if (!Objects.equals(applied.get(k), env.get(k))) { same = false; break; }
            if (same) return false;
        }
        applied = new HashMap<>(env);
        boolean changed = false;
        for (Map.Entry<Text, String> e : texts.entrySet()) {
            Text t = e.getKey();
            String v = TemplateText.resolve(e.getValue(), null, env, i18n);
            if (!v.equals(t.getData())) { t.setData(v); changed = true; }
        }
        for (Map.Entry<Element, Map<String, String>> e : attributes.entrySet()) {
            Element el = e.getKey();
            for (Map.Entry<String, String> a : e.getValue().entrySet()) {
                String v = TemplateText.resolve(a.getValue(), null, env, i18n);
                if (!v.equals(el.getAttribute(a.getKey()))) { el.setAttribute(a.getKey(), v); changed = true; }
            }
        }
        for (Element el : translated.keySet()) {
            String key = el.getAttribute("data-i18n");
            if (key != null && !key.isBlank()) {
                String tr = i18n.apply(key.trim(), new Object[0]);
                if (!tr.equals(el.getTextContent())) { el.setTextContent(tr); changed = true; }
            }
            changed |= I18nAttributes.applyTo(el, i18n);
        }
        return changed;
    }

    private void walk(Node node, Set<String> found) {
        if (node instanceof Text t) {
            String data = t.getData();
            if (hasToken(data)) {
                texts.put(t, data);
                keysOf(data, found);
            }
            return;
        }
        if (node instanceof Element el) {
            if (el.hasAttribute("data-i18n") || el.hasAttribute("data-i18n-placeholder") || el.hasAttribute("data-i18n-title")) {
                translated.put(el, Boolean.TRUE);
                found.add("@lang");
            }
            for (String name : el.getAttributeNames()) {
                String v = el.getAttribute(name);
                if (hasToken(v)) {
                    attributes.computeIfAbsent(el, k -> new HashMap<>()).put(name, v);
                    keysOf(v, found);
                }
            }
            if (el instanceof HTMLTemplateElement || el.hasAttribute("data-hud") || el.hasAttribute("data-tracker")) {
                return; // 雛形は写すときに解く
            }
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) walk(children.item(i), found);
    }

    private static boolean hasToken(String s) {
        return s != null && (s.contains("{{@") || s.contains("{{i18n:"));
    }

    private static void keysOf(String s, Set<String> found) {
        if (s.contains("{{i18n:")) found.add("@lang");
        Matcher m = LOCAL.matcher(s);
        while (m.find()) found.add(m.group(1).startsWith("i18n:") ? "@lang" : "@" + m.group(1));
    }
}
