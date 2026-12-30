package com.nishiyu.enderframelib.client.script;

import dev.latvian.mods.rhino.Context;
import dev.latvian.mods.rhino.Function;
import dev.latvian.mods.rhino.NativeJavaObject;
import dev.latvian.mods.rhino.Scriptable;
import dev.latvian.mods.rhino.Undefined;
import dev.latvian.mods.rhino.type.TypeInfo;
import dev.latvian.mods.rhino.util.DefaultValueTypeHint;
import io.github.bulixengine.web.CSSStyleDeclaration;
import io.github.bulixengine.web.DOMTokenList;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLCollection;
import io.github.bulixengine.web.NodeList;
import java.util.Locale;
import org.jetbrains.annotations.Nullable;

/**
 * スクリプトから見た DOM のもの 1 つ。{@code getX}・{@code setX} を {@code x} で読み書きするのは Rhino が行い、ここは Rhino に無い 3 つを足す:
 * {@code el.style.backgroundColor}、{@code list[0]} と {@code list.forEach}、スクリプトが要素に付けた値（{@code el.count = 1}）。
 */
final class DomObject extends NativeJavaObject {
    private final RhinoRealm realm;

    DomObject(Scriptable scope, Object value, TypeInfo type, Context cx, RhinoRealm realm) {
        super(scope, value, type, cx);
        this.realm = realm;
    }

    @Override
    public boolean has(Context cx, String name, Scriptable start) { return super.has(cx, name, start) || realm.kept(javaObject).containsKey(name); }

    @Override
    public Object get(Context cx, String name, Scriptable start) {
        if (super.has(cx, name, start)) return super.get(cx, name, start);
        if (javaObject instanceof CSSStyleDeclaration style) return style.getPropertyValue(property(name));
        if (name.equals("forEach") && list()) return realm.function(name, 1, args -> each(cx, args[0]));
        return realm.kept(javaObject).getOrDefault(name, NOT_FOUND);
    }

    @Override
    public void put(Context cx, String name, Scriptable start, Object value) {
        if (super.has(cx, name, start)) {
            set(cx, name, value);
        } else if (javaObject instanceof CSSStyleDeclaration style) {
            style.setProperty(property(name), value == null || value == Undefined.INSTANCE ? "" : cx.toString(value));
        } else if (name.startsWith("on") && name.equals(name.toLowerCase(Locale.ROOT))) {
            throw Context.reportRuntimeError("." + name + " = … does nothing here. Use addEventListener('" + name.substring(2) + "', …)", cx);
        } else {
            realm.keep(javaObject, name, value);
        }
    }

    /** {@code setX} を呼ぶ。Rhino に任せると、型が 2 つある {@code hidden}・{@code fillStyle} に書けず、訳にエンジンの中の型の名前が出る。 */
    private void set(Context cx, String name, Object value) {
        if (super.get(cx, "set" + Character.toUpperCase(name.charAt(0)) + name.substring(1), this) instanceof Function set) {
            set.call(cx, parent, this, new Object[] {value});
        } else if (javaObject instanceof Element element && (name.equals("style") || name.equals("classList"))) {
            element.setAttribute(name.equals("style") ? "style" : "class", cx.toString(value));
        } else {
            throw Context.reportRuntimeError("'" + name + "' can only be read", cx);
        }
    }

    @Override
    public Object get(Context cx, int index, Scriptable start) { return list() ? item(cx, index) : NOT_FOUND; }

    @Override
    public boolean has(Context cx, int index, Scriptable start) { return list() && index >= 0 && index < length(); }

    @Override
    public Object getDefaultValue(Context cx, DefaultValueTypeHint hint) { return "[object " + name(javaObject.getClass()) + "]"; }

    private boolean list() { return javaObject instanceof NodeList || javaObject instanceof HTMLCollection || javaObject instanceof DOMTokenList; }

    private int length() { return javaObject instanceof NodeList l ? l.getLength() : javaObject instanceof HTMLCollection c ? c.getLength() : ((DOMTokenList) javaObject).getLength(); }

    private Object item(Context cx, int i) {
        if (i < 0 || i >= length()) return Undefined.INSTANCE;
        return cx.javaToJS(javaObject instanceof NodeList l ? l.item(i) : javaObject instanceof HTMLCollection c ? c.item(i) : ((DOMTokenList) javaObject).item(i), parent);
    }

    private Object each(Context cx, Object given) {
        if (!(given instanceof Function function)) throw Context.reportRuntimeError("forEach needs a function", cx);
        for (int i = 0; i < length(); i++) function.call(cx, parent, parent, new Object[] {item(cx, i), (double) i, this});
        return Undefined.INSTANCE;
    }

    /** {@code backgroundColor} → {@code background-color}。 */
    private static String property(String name) { return name.equals("cssFloat") ? "float" : name.replaceAll("([A-Z])", "-$1").toLowerCase(Locale.ROOT); }

    /** 一番細かい公開の型の名前（{@code HTMLInputElement} など）。エンジンの中の型の名前は見せない。 */
    private static String name(Class<?> type) {
        Class<?> best = finest(type, null);
        return best != null ? best.getSimpleName() : "Object";
    }

    private static @Nullable Class<?> finest(@Nullable Class<?> type, @Nullable Class<?> best) {
        if (type == null) return best;
        if (type.getName().startsWith(DomClasses.WEB) && (best == null || best.isAssignableFrom(type))) best = type;
        for (Class<?> each : type.getInterfaces()) best = finest(each, best);
        return finest(type.getSuperclass(), best);
    }
}
