package com.nishiyu.enderframelib.client.script;

import com.nishiyu.enderframelib.client.KeptValues;
import dev.latvian.mods.rhino.Context;
import dev.latvian.mods.rhino.Scriptable;
import dev.latvian.mods.rhino.ScriptableObject;
import java.util.List;

/** {@code localStorage}。{@code getItem} などの関数と、{@code localStorage.name = 'x'} の書き方の両方を受ける。 */
final class StorageObject extends ScriptableObject {
    private final KeptValues values;

    StorageObject(Scriptable scope, Scriptable prototype, KeptValues values) {
        super(scope, prototype);
        this.values = values;
    }

    /** 関数を足す（値の名前とは別に持つ）。 */
    void define(Context cx, String name, Object function) { super.put(cx, name, this, function); }

    void set(Context cx, String key, String value) {
        if (!values.set(key, value)) {
            throw Context.reportRuntimeError("QuotaExceededError: the pages of a mod can keep " + KeptValues.LIMIT / 1024 + " KB in localStorage", cx);
        }
    }

    @Override
    public String getClassName() { return "Storage"; }

    @Override
    public boolean has(Context cx, String name, Scriptable start) { return super.has(cx, name, start) || name.equals("length") || values.get(name) != null; }

    @Override
    public Object get(Context cx, String name, Scriptable start) {
        if (super.has(cx, name, start)) return super.get(cx, name, start);
        if (name.equals("length")) return (double) values.keys().size();
        String value = values.get(name);
        return value != null ? value : NOT_FOUND;
    }

    @Override
    public void put(Context cx, String name, Scriptable start, Object value) { set(cx, name, cx.toString(value)); }

    @Override
    public void delete(Context cx, String name) { values.remove(name); }

    @Override
    public Object[] getIds(Context cx) {
        List<String> keys = values.keys();
        return keys.toArray();
    }
}
