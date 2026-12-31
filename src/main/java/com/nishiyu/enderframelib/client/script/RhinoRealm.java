package com.nishiyu.enderframelib.client.script;

import com.nishiyu.enderframelib.client.KeptValues;
import com.nishiyu.enderframelib.client.PageScriptHost;
import com.nishiyu.enderframelib.client.PageScriptRealm;
import com.nishiyu.enderframelib.client.WorkPart;
import dev.latvian.mods.rhino.Context;
import dev.latvian.mods.rhino.Function;
import dev.latvian.mods.rhino.NativeArray;
import dev.latvian.mods.rhino.NativeObject;
import dev.latvian.mods.rhino.RhinoException;
import dev.latvian.mods.rhino.Scriptable;
import dev.latvian.mods.rhino.ScriptableObject;
import dev.latvian.mods.rhino.Undefined;
import dev.latvian.mods.rhino.type.TypeInfo;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.Event;
import io.github.bulixengine.web.Node;
import io.github.bulixengine.web.Window;
import java.lang.ref.WeakReference;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import org.jetbrains.annotations.Nullable;

/**
 * 文書 1 つの、スクリプトの実行の場。スクリプト・受け手・タイマーは、エンジンが全てページの論理の側で順に呼ぶ。1 回の呼び出しは {@link #LIMIT_MS} で
 * 止める。書き間違いからゲームを守る物で、悪意への壁ではない（組み込みの処理 1 回の中は止められない）ので、手元のページだけで動かす。
 */
final class RhinoRealm implements PageScriptRealm {
    static final long LIMIT_MS = 200;
    /** この回数だけ時間切れになったページでは、もう何も動かさない（毎フレーム止まり続ける受け手が、CPU を使い切る）。 */
    private static final int MAX_LATE = 3;

    private final RhinoPages factory;
    private final Window window;
    private final PageScriptHost host;
    private final ScriptableObject scope;
    /**
     * 関数か {@code {handleEvent}} から作った受け手（同じものは同じ受け手にする。しないと {@code removeEventListener} が効かない）。どちらも弱く持つ:
     * 使っている間はエンジンが持ち、毎フレーム作る関数（{@code requestAnimationFrame(() => …)}）は、済んだら消える。
     */
    private final Map<Object, Map<Class<?>, WeakReference<Object>>> callbacks = new WeakHashMap<>();
    /** スクリプトが要素に付けた値。 */
    private final Map<Object, Map<String, Object>> kept = new WeakHashMap<>();
    private final ConsoleObject console;
    private PageContext cx;
    /** 今の呼び出しを止める時刻（{@link System#nanoTime}）。 */
    private long until;
    private boolean running;
    private int late;

    RhinoRealm(RhinoPages factory, Window window, PageScriptHost host) {
        this.factory = factory;
        this.window = window;
        this.host = host;
        console = new ConsoleObject(this, host);
        cx = new PageContext(factory, this);
        scope = cx.initSafeStandardObjects();
        globals();
    }

    // ------------------------------------------------------------------ 大域の名前

    private void globals() {
        // 大域の名前は、スクリプトのもの → 下で足すもの → Window の順に探す（window.innerWidth も innerWidth も同じ）
        Scriptable page = (Scriptable) cx.javaToJS(window, scope);
        page.setPrototype(scope.getPrototype(cx));
        scope.setPrototype(page);
        for (String self : List.of("window", "self", "globalThis")) set(self, scope);
        for (Method make : Window.class.getMethods()) { // newEvent → new Event(…)
            if (!make.getName().startsWith("new")) continue;
            String name = make.getName().substring(3);
            set(name, function(name, args -> ((Function) page.get(cx, make.getName(), page)).call(cx, scope, page, args)));
        }
        set("setTimeout", function("setTimeout", 2, args -> (double) window.setTimeout(later(args, null), delay(args[1]))));
        set("setInterval", function("setInterval", 2, args -> {
            int[] id = new int[1];
            id[0] = window.setInterval(later(args, () -> window.clearInterval(id[0])), delay(args[1]));
            return (double) id[0];
        }));
        set("clearTimeout", function("clearTimeout", 1, args -> clear(args[0])));
        set("clearInterval", function("clearInterval", 1, args -> clear(args[0])));
        NativeObject console = new NativeObject(factory);
        console.setParentScope(scope);
        this.console.define(console);
        set("console", console);
        set("localStorage", storage(host.storage()));
        ScriptableObject.putProperty((Scriptable) scope.get(cx, "JSON", scope), "stringify", function("stringify", 3, args -> PageJson.stringify(cx, scope, args[0], args[1], args[2])), cx);
    }

    private void set(String name, Object value) { ScriptableObject.defineProperty(scope, name, value, ScriptableObject.DONTENUM, cx); }

    private PageFunction function(String name, PageFunction.Body body) { return function(name, 0, body); }

    PageFunction function(String name, int least, PageFunction.Body body) {
        return new PageFunction(scope, ScriptableObject.getFunctionPrototype(scope, cx), name, least, body);
    }

    private Object clear(Object id) {
        if (id instanceof Number number) window.clearTimeout(number.intValue()); // 番号は、くり返すものと分け合う
        if (id instanceof Number number) window.clearInterval(number.intValue());
        return Undefined.INSTANCE;
    }

    private long delay(Object ms) {
        double delay = ms == Undefined.INSTANCE ? 0 : cx.toNumber(ms);
        return delay > 0 ? (long) Math.min(delay, Integer.MAX_VALUE) : 0; // NaN と負も 0
    }

    /** @param stop もう動かしてはいけないページになっていたら呼ぶ */
    private Runnable later(Object[] args, @Nullable Runnable stop) {
        if (!(args[0] instanceof Function function)) throw Context.reportRuntimeError("a timer needs a function", cx);
        Object[] rest = args.length > 2 ? Arrays.copyOfRange(args, 2, args.length) : new Object[0];
        return () -> {
            if (stop != null && (late >= MAX_LATE || !host.allowed())) stop.run();
            else guarded("a timer", () -> function.call(cx, scope, scope, rest));
        };
    }

    private StorageObject storage(KeptValues values) {
        StorageObject storage = new StorageObject(scope, ScriptableObject.getObjectPrototype(scope, cx), values);
        storage.define(cx, "getItem", function("getItem", 1, args -> values.get(cx.toString(args[0]))));
        storage.define(cx, "setItem", function("setItem", 2, args -> {
            storage.set(cx, cx.toString(args[0]), cx.toString(args[1]));
            return Undefined.INSTANCE;
        }));
        storage.define(cx, "removeItem", function("removeItem", 1, args -> {
            values.remove(cx.toString(args[0]));
            return Undefined.INSTANCE;
        }));
        storage.define(cx, "clear", function("clear", args -> {
            values.clear();
            return Undefined.INSTANCE;
        }));
        storage.define(cx, "key", function("key", 1, args -> {
            List<String> keys = values.keys();
            double at = cx.toNumber(args[0]);
            return at >= 0 && at < keys.size() ? keys.get((int) at) : null;
        }));
        return storage;
    }

    // ------------------------------------------------------------------ 動かす

    @Override
    public void run(String code, String file, int line) { guarded(file, () -> cx.evaluateString(scope, code, file, line, null)); }

    /** ページの側で時間切れが続いて止めていても、打ったコードは動く。その時間切れは、ページの分に数えない。 */
    @Override
    public void type(String code, @Nullable Element chosen) {
        guarded(PageScriptHost.TYPED, true, () -> {
            helper("$", args -> window.getDocument().querySelector(cx.toString(args[0])));
            helper("$$", args -> window.getDocument().querySelectorAll(cx.toString(args[0])));
            set("$0", chosen == null ? Undefined.INSTANCE : cx.javaToJS(chosen, scope));
            String typed = code.strip();
            console.answer(cx.evaluateString(scope, typed.startsWith("{") && typed.endsWith("}") ? "(" + typed + ")" : typed, PageScriptHost.TYPED, 1, null)); // {a: 1} は、塊でなく値
            return null;
        });
    }

    /** ページが同じ名前を使っていなければ、足す。 */
    private void helper(String name, PageFunction.Body body) {
        if (!ScriptableObject.hasProperty(scope, name, cx)) set(name, function(name, 1, args -> cx.javaToJS(body.call(args), scope)));
    }

    PageContext cx() { return cx; }

    Scriptable scope() { return scope; }

    /** 今の呼び出しが、時間を使い切ったか。 */
    boolean isLate() { return running && System.nanoTime() - until > 0; }

    /**
     * スクリプトへ入る全ての所が通る。スクリプトの失敗は知らせて、呼んだ側（エンジン）には投げない。入れ子（スクリプトの中の {@code el.click()} が
     * 受け手を呼ぶ）は、外の時間の中で動く。
     */
    private @Nullable Object guarded(String what, Supplier<Object> call) { return guarded(what, false, call); }

    private @Nullable Object guarded(String what, boolean typed, Supplier<Object> call) {
        if (late >= MAX_LATE && !typed || !host.allowed()) return null;
        boolean outer = !running;
        if (outer) {
            running = true;
            until = System.nanoTime() + LIMIT_MS * 1_000_000;
        }
        long from = outer ? host.work().start(WorkPart.SCRIPT) : 0;
        try {
            return call.get();
        } catch (RhinoException e) {
            host.failed(e.details().replaceAll("\\bio\\.github\\.bulixengine\\.[a-z.]*", ""), e.sourceName() != null ? e.sourceName() : what, e.lineNumber());
        } catch (TooLong | StackOverflowError | OutOfMemoryError | RuntimeException e) {
            if (!outer) throw e;
            cx = new PageContext(factory, this); // 途中で止めたので、Rhino の側の「今の呼び出し」が残っている
            boolean slow = isLate(); // 遅れた後の失敗は、Rhino が包んでいても時間切れ
            boolean counts = slow && !typed;
            if (counts) late++;
            RhinoException at = e instanceof TooLong stopped ? stopped.at : null;
            host.failed((slow ? TooLong.TEXT : message(e)) + (counts && late >= MAX_LATE ? ". It was the time number " + MAX_LATE + ", so this page runs no more scripts" : ""),
                    at != null && at.sourceName() != null ? at.sourceName() : what, at != null ? at.lineNumber() : 0);
        } finally {
            if (outer) running = false;
            host.work().end(WorkPart.SCRIPT, what, from);
        }
        return null;
    }

    private static String message(Throwable e) {
        return e instanceof StackOverflowError ? "too many calls inside each other" : e instanceof OutOfMemoryError ? "it used too much memory" : e.getMessage() != null ? e.getMessage() : e.toString();
    }

    /** {@code function} を呼ぶ、{@code type} の受け手。{@code key} が同じなら同じもの。 */
    Object callback(Object key, Function function, Class<?> type) {
        Map<Class<?>, WeakReference<Object>> made = callbacks.computeIfAbsent(key, k -> new HashMap<>());
        WeakReference<Object> before = made.get(type);
        Object callback = before == null ? null : before.get();
        if (callback == null) made.put(type, new WeakReference<>(callback = make(key, function, type)));
        return callback;
    }

    private Object make(Object key, Function function, Class<?> type) {
        return Proxy.newProxyInstance(Window.class.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                return switch (method.getName()) {
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> "a function of a page";
                };
            }
            if (method.isDefault()) return InvocationHandler.invokeDefault(proxy, method, args);
            return guarded("a listener", () -> call(function, key, args, method.getReturnType()));
        });
    }

    /** 作ってあって、まだ使われている受け手の数（試験）。 */
    int callbacks() { return (int) callbacks.values().stream().flatMap(m -> m.values().stream()).filter(r -> r.get() != null).count(); }

    private @Nullable Object call(Function function, Object self, Object @Nullable [] args, Class<?> returns) {
        Object[] js = args == null ? new Object[0] : Arrays.stream(args).map(arg -> cx.javaToJS(arg, scope)).toArray();
        Object at = self instanceof NativeObject ? self : args != null && args.length > 0 && args[0] instanceof Event event ? cx.javaToJS(event.getCurrentTarget(), scope) : scope;
        Object out = function.call(cx, scope, at instanceof Scriptable s ? s : scope, js);
        return returns == void.class ? null : cx.jsToJava(out, TypeInfo.of(returns));
    }

    // ------------------------------------------------------------------ 要素に付けた値

    Node text(String text) { return window.getDocument().createTextNode(text); }

    Map<String, Object> kept(Object element) { return kept.getOrDefault(element, Map.of()); }

    void keep(Object element, String name, Object value) { kept.computeIfAbsent(element, e -> new HashMap<>()).put(name, value); }
}
