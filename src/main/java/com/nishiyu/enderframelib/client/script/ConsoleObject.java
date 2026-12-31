package com.nishiyu.enderframelib.client.script;

import com.nishiyu.enderframelib.client.ConsoleElement;
import com.nishiyu.enderframelib.client.ConsoleLevel;
import com.nishiyu.enderframelib.client.PageScriptHost;
import dev.latvian.mods.rhino.Context;
import dev.latvian.mods.rhino.NativeArray;
import dev.latvian.mods.rhino.NativeObject;
import dev.latvian.mods.rhino.RhinoException;
import dev.latvian.mods.rhino.Scriptable;
import dev.latvian.mods.rhino.ScriptableObject;
import dev.latvian.mods.rhino.Undefined;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLCollection;
import io.github.bulixengine.web.NodeList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** スクリプトの {@code console} と、値の見せ方（EF13-9）。 */
final class ConsoleObject {
    /** 1 度に見せる要素の数。 */
    private static final int MOST_ELEMENTS = 100;

    private final RhinoRealm realm;
    private final PageScriptHost host;
    private final Map<String, Integer> counts = new HashMap<>();

    ConsoleObject(RhinoRealm realm, PageScriptHost host) {
        this.realm = realm;
        this.host = host;
    }

    void define(NativeObject to) {
        for (String each : List.of("log", "info", "debug", "dir", "trace")) define(to, each, 0, args -> log(ConsoleLevel.LOG, args));
        define(to, "warn", 0, args -> log(ConsoleLevel.WARN, args));
        define(to, "error", 0, args -> log(ConsoleLevel.ERROR, args));
        define(to, "table", 1, this::table);
        define(to, "assert", 1, args -> {
            if (realm.cx().toBoolean(args[0])) return Undefined.INSTANCE;
            Object[] said = args.clone();
            said[0] = args.length == 1 ? "assertion failed" : "assertion failed:";
            return log(ConsoleLevel.ERROR, said);
        });
        define(to, "count", 1, args -> {
            String label = args[0] == Undefined.INSTANCE ? "default" : realm.cx().toString(args[0]);
            return log(ConsoleLevel.LOG, label + ": " + counts.merge(label, 1, Integer::sum));
        });
        define(to, "clear", 0, args -> {
            host.clearLog();
            return Undefined.INSTANCE;
        });
    }

    private void define(NativeObject to, String name, int least, PageFunction.Body body) { to.put(realm.cx(), name, to, realm.function(name, least, body)); }

    private Object log(ConsoleLevel level, Object... args) {
        List<Element> elements = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        for (Object arg : args) text.append(text.isEmpty() ? "" : " ").append(text(arg, elements));
        say(level, text.toString(), elements);
        return Undefined.INSTANCE;
    }

    /** 1 行に 1 つずつ。 */
    private Object table(Object[] args) {
        if (!(args[0] instanceof NativeArray) && !(args[0] instanceof NativeObject)) return log(ConsoleLevel.LOG, args);
        Context cx = realm.cx();
        Scriptable all = (Scriptable) args[0];
        List<Element> elements = new ArrayList<>();
        List<String> rows = new ArrayList<>();
        for (Object id : all.getIds(cx)) rows.add(id + ": " + text(id instanceof Integer i ? all.get(cx, i, all) : all.get(cx, String.valueOf(id), all), elements));
        say(ConsoleLevel.LOG, String.join("\n", rows), elements);
        return Undefined.INSTANCE;
    }

    /** 打ったコードの答え。文字列は、ほかの値と見分けられるように引用符で囲む。 */
    void answer(Object value) {
        List<Element> elements = new ArrayList<>();
        host.log(ConsoleLevel.ANSWER, value instanceof CharSequence ? json(value) : text(value, elements), elements, "", 0);
    }

    private void say(ConsoleLevel level, String text, List<Element> elements) {
        RhinoException here = Context.reportRuntimeError("", realm.cx()); // 今の行は、失敗だけが知っている
        host.log(level, text, elements, here.sourceName() == null ? "" : here.sourceName(), here.lineNumber());
    }

    private String text(Object value, List<Element> elements) {
        Object inside = value instanceof DomObject dom ? dom.unwrap() : value;
        if (inside instanceof Element el) return element(el, elements);
        if (inside instanceof NodeList list) return list(list.getLength(), list::item, elements);
        if (inside instanceof HTMLCollection list) return list(list.getLength(), list::item, elements);
        if (value instanceof NativeArray array && Arrays.stream(array.toArray()).anyMatch(DomObject.class::isInstance)) return list(array.toArray().length, i -> array.toArray()[i], elements);
        return value instanceof NativeObject || value instanceof NativeArray ? json(value) : realm.cx().toString(value);
    }

    private static String element(Element el, List<Element> elements) {
        if (elements.size() < MOST_ELEMENTS) elements.add(el);
        return ConsoleElement.nameOf(el);
    }

    private String list(int length, java.util.function.IntFunction<Object> item, List<Element> elements) {
        List<String> names = new ArrayList<>();
        for (int i = 0; i < Math.min(length, MOST_ELEMENTS); i++) names.add(text(item.apply(i), elements));
        if (length > MOST_ELEMENTS) names.add("…");
        return "(" + length + ") [" + String.join(", ", names) + "]";
    }

    /** JSON にできないもの（自分を含むもの）は、種類だけ。 */
    private String json(Object value) {
        try {
            return realm.cx().toString(PageJson.stringify(realm.cx(), realm.scope(), value, null, null));
        } catch (RhinoException e) {
            return "[object " + (value instanceof ScriptableObject o ? o.getClassName() : "Object") + "]";
        }
    }
}
