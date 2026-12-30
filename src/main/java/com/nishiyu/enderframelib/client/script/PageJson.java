package com.nishiyu.enderframelib.client.script;

import com.google.gson.stream.JsonWriter;
import dev.latvian.mods.rhino.Context;
import dev.latvian.mods.rhino.Function;
import dev.latvian.mods.rhino.NativeArray;
import dev.latvian.mods.rhino.Scriptable;
import dev.latvian.mods.rhino.ScriptRuntime;
import dev.latvian.mods.rhino.ScriptableObject;
import dev.latvian.mods.rhino.Undefined;
import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.util.HashSet;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/**
 * {@code JSON.stringify}。KubeJS に付く Rhino のものは、改行と {@code \} を逃がさず、数を {@code 1.0} と書き、関数を Java の型の名前で書く。
 * {@code localStorage} に残した値が読めなくなるので、差し替える。
 */
final class PageJson {
    private static final int MAX_DEPTH = 200;

    private final Context cx;
    private final Scriptable scope;
    private final @Nullable Function replacer;
    private final @Nullable Set<String> only;
    private final StringWriter text = new StringWriter();
    private final JsonWriter out = new JsonWriter(text);

    private PageJson(Context cx, Scriptable scope, Object replacer, Object space) {
        this.cx = cx;
        this.scope = scope;
        this.replacer = replacer instanceof Function function ? function : null;
        this.only = replacer instanceof NativeArray names ? new HashSet<>() : null;
        if (only != null) for (Object name : ((NativeArray) replacer).toArray()) only.add(cx.toString(name));
        String indent = space instanceof Number n ? " ".repeat(Math.clamp(n.intValue(), 0, 10)) : space instanceof CharSequence s ? s.toString() : "";
        if (!indent.isEmpty()) out.setIndent(indent.substring(0, Math.min(10, indent.length())));
        out.setLenient(true); // 値だけの JSON も書く
    }

    /** @return JSON。{@code undefined} と関数なら {@code undefined} */
    static Object stringify(Context cx, Scriptable scope, Object value, Object replacer, Object space) {
        PageJson json = new PageJson(cx, scope, replacer, space);
        try {
            Scriptable holder = cx.newObject(scope);
            Object read = json.read(holder, "", value);
            if (missing(read)) return Undefined.INSTANCE;
            json.write(read, 0);
            return json.text.toString();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static boolean missing(Object value) { return value == Undefined.INSTANCE || value == Scriptable.NOT_FOUND || value instanceof Function; }

    /** {@code toJSON} と {@code replacer} を通した値。 */
    private Object read(Scriptable holder, String key, Object value) {
        if (value instanceof Scriptable s && !(value instanceof DomObject) && ScriptableObject.getProperty(s, "toJSON", cx) instanceof Function f) value = f.call(cx, scope, s, new Object[] {key});
        return replacer != null ? replacer.call(cx, scope, holder, new Object[] {key, value}) : value;
    }

    private void write(@Nullable Object value, int depth) throws IOException {
        if (depth > MAX_DEPTH) throw ScriptRuntime.constructError(cx, "TypeError", "an object that contains itself cannot be written as JSON");
        if (value == null || missing(value)) {
            out.nullValue();
        } else if (value instanceof Boolean b) {
            out.value(b);
        } else if (value instanceof Number n) {
            if (Double.isFinite(n.doubleValue())) out.jsonValue(cx.toString(n.doubleValue()));
            else out.nullValue();
        } else if (value instanceof NativeArray array) {
            out.beginArray();
            for (int i = 0; i < array.getLength(); i++) write(read(array, String.valueOf(i), array.get(cx, i, array)), depth + 1);
            out.endArray();
        } else if (value instanceof Scriptable object && !(value instanceof DomObject)) {
            String plain = object.getClassName();
            if (plain.equals("String") || plain.equals("Number") || plain.equals("Boolean")) { // new String('x') など
                write(plain.equals("String") ? cx.toString(object) : plain.equals("Number") ? (Object) cx.toNumber(object) : cx.toString(object).equals("true"), depth);
                return;
            }
            out.beginObject();
            for (Object id : object.getIds(cx)) {
                String key = String.valueOf(id);
                if (only != null && !only.contains(key)) continue;
                Object each = read(object, key, id instanceof Integer i ? object.get(cx, i, object) : object.get(cx, key, object));
                if (missing(each)) continue;
                out.name(key);
                write(each, depth + 1);
            }
            out.endObject();
        } else if (value instanceof DomObject) {
            out.beginObject().endObject();
        } else {
            out.value(value.toString());
        }
    }
}
