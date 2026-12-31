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
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 文書のテンプレート変数（{@code {{@hp}}}・{@code data-i18n}）を、ゲームの値が変わるたびに書き直す（1 つの文書。論理の側だけで触る。M6f-7D で
 * エンジンの内部の {@code Bindings.applyLocalVariables} とフック {@code tickLocalVariables} から MOD へ移した）。
 *
 * <p>字句を含む文字の節と属性の<b>書かれた元の文</b>を覚え、毎回そこから解く（以前は雛形と書き先に同じ木を渡していたので、1 度解くと字句が
 * 消え、2 度目からは値が変わっても写らなかった〔穴②〕）。後から入れた節は {@link #collect} で覚える。</p>
 *
 * <p>1 つの文を書くのは、どちらか一方だけ（EF13-16）。{@code {{@…}}} のある文は、エンジンが触れないので、ページの値と訳もここで解く。訳だけの文は、
 * ページの値も知っているエンジンが解き、ここは、言語が替わったことを {@link #takeTranslation} で知らせるだけ。エンジンが解かない文（スクリプトや
 * Java が {@code textContent} で入れた字）は、{@link #adopt} でここが引き取る。</p>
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
    /** {@code {{@…}}} と同じ文にある、ページの値の鍵。 */
    private final Set<String> valueKeys = new HashSet<>();
    /** 最後に書いた変数とページの値（まだ無ければ null）。{@code stale} なら、同じ値でも書き直す。 */
    private Map<String, String> applied;
    private Map<String, String> values = Map.of();
    private boolean stale;
    /** 訳だけの文があるか、そのうちエンジンが解くか分かっていない物（節 → 属性の名前〔文字の節は空〕→ 元の文）と、最後に知らせた言語。 */
    private boolean translates;
    private final Map<Node, Map<String, String>> undecided = new WeakHashMap<>();
    private String language;

    public TemplateVariables(BiFunction<String, Object[], String> i18n) {
        this.i18n = Objects.requireNonNull(i18n, "i18n");
    }

    /** 部分木 {@code root} の字句を覚える（文書を結んだとき・節を足したとき）。新しい字句があれば次の {@link #apply} は値が同じでも書き直す。 */
    public void collect(Node root) {
        Set<String> found = new HashSet<>(keys);
        int before = translated.size();
        walk(root, found);
        keys = Collections.unmodifiableSet(found);
        if (translated.size() != before) stale = true;
    }

    /** 覚えた全てを捨てる（文書を替えた・閉じた）。 */
    public void clear() {
        texts.clear();
        attributes.clear();
        translated.clear();
        keys = Set.of();
        valueKeys.clear();
        applied = null;
        values = Map.of();
        translates = stale = false;
        undecided.clear();
        language = null;
    }

    /** 文書が使う変数の鍵（{@code @} 付き。言語で変わる字句があれば {@code @lang}）。空なら変数を集めなくてよい。 */
    public Set<String> keys() {
        return keys;
    }

    /**
     * 変数 {@code env} とページの値で書き直す（使う鍵の値が前と同じなら何もしない）。書き換えたか。
     *
     * @param value ページの値（無ければ null）
     */
    public boolean apply(Map<String, String> env, UnaryOperator<String> value) {
        if (env == null) return false;
        Map<String, String> now = new HashMap<>();
        for (String key : valueKeys) {
            String v = value.apply(key);
            if (v != null) now.put(key, v);
            else if (values.containsKey(key)) now.put(key, ""); // 消えた値は、エンジンと同じく空
        }
        if (!stale && applied != null && now.equals(values) && keys.stream().allMatch(k -> Objects.equals(applied.get(k), env.get(k)))) return false;
        stale = false;
        applied = new HashMap<>(env);
        values = now;
        boolean changed = false;
        for (Map.Entry<Text, String> e : texts.entrySet()) {
            Text t = e.getKey();
            String v = TemplateText.resolve(e.getValue(), now, env, i18n);
            if (!v.equals(t.getData())) { t.setData(v); changed = true; }
        }
        for (Map.Entry<Element, Map<String, String>> e : attributes.entrySet()) {
            Element el = e.getKey();
            for (Map.Entry<String, String> a : e.getValue().entrySet()) {
                String v = TemplateText.resolve(a.getValue(), now, env, i18n);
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

    /** ページの値だけが変わったとき: 最後の変数で書き直す。書き換えたか。 */
    public boolean applyValues(UnaryOperator<String> value) { return !valueKeys.isEmpty() && apply(applied, value); }

    /** エンジンに、訳だけの文を解き直してもらうか（言語が替わったときと、訳のある文が増えたときに、1 度だけ真）。続けて {@link #adopt} を呼ぶ。 */
    public boolean takeTranslation(Map<String, String> env) {
        String now = env.get("@lang");
        if (!translates || undecided.isEmpty() && Objects.equals(now, language)) return false;
        language = now;
        return true;
    }

    /** エンジンが解き終えた後: 書いたままで残っている文を、ここで解く文にする（ページの値に字句が書いてあっても、それは元の文でないので触らない）。 */
    public void adopt() {
        undecided.forEach((node, written) -> written.forEach((name, text) -> {
            if (node instanceof Text t && text.equals(t.getData())) take(t, text);
            else if (node instanceof Element el && text.equals(el.getAttribute(name))) take(el, name, text);
        }));
        undecided.clear();
    }

    private void take(Text at, String text) {
        texts.put(at, text);
        valueKeys.addAll(TemplateText.valueKeys(text));
        stale = true;
    }

    private void take(Element at, String name, String text) {
        attributes.computeIfAbsent(at, k -> new HashMap<>()).put(name, text);
        valueKeys.addAll(TemplateText.valueKeys(text));
        stale = true;
    }

    private void walk(Node node, Set<String> found) {
        if (node instanceof Text t) {
            String data = t.getData();
            if (mine(t, "", data, found)) take(t, data);
            return;
        }
        if (node instanceof Element el) {
            if (el.hasAttribute("data-i18n") || el.hasAttribute("data-i18n-placeholder") || el.hasAttribute("data-i18n-title")) {
                translated.put(el, Boolean.TRUE);
                found.add("@lang");
            }
            for (String name : el.getAttributeNames()) {
                String v = el.getAttribute(name);
                if (mine(el, name, v, found)) take(el, name, v);
            }
            if (el instanceof HTMLTemplateElement || el.hasAttribute("data-hud") || el.hasAttribute("data-tracker")) {
                return; // 雛形はコピーするときに解く
            }
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) walk(children.item(i), found);
    }

    /** {@code at}（の属性 {@code name}）の文 {@code text} を、ここで解くか（{@code {{@…}}} がある）。使う変数は {@code found} に足す。 */
    private boolean mine(Node at, String name, String text, Set<String> found) {
        if (translation(text)) found.add("@lang");
        if (text == null || !text.contains("{{@")) {
            if (translation(text)) {
                translates = true;
                undecided.computeIfAbsent(at, k -> new HashMap<>()).put(name, text);
            }
            return false;
        }
        Matcher m = LOCAL.matcher(text);
        while (m.find()) found.add(m.group(1).startsWith("i18n:") ? "@lang" : "@" + m.group(1));
        return true;
    }

    private static boolean translation(String text) { return text != null && text.contains("{{i18n:"); }
}
