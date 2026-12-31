package com.nishiyu.enderframelib.client.script;

import dev.latvian.mods.rhino.Context;
import dev.latvian.mods.rhino.Function;
import dev.latvian.mods.rhino.NativeArray;
import dev.latvian.mods.rhino.NativeObject;
import dev.latvian.mods.rhino.Scriptable;
import dev.latvian.mods.rhino.ScriptableObject;
import dev.latvian.mods.rhino.type.TypeInfo;
import dev.latvian.mods.rhino.util.ClassVisibilityContext;
import io.github.bulixengine.web.Node;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.util.Arrays;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** ページのスクリプトの Rhino の設定: 時間の上限、見せる型、JavaScript の値と DOM の型の橋渡し。 */
final class PageContext extends Context {
    private static final int LOOK_EVERY = 1024;

    private final RhinoRealm realm;
    private int lookups;

    PageContext(RhinoPages factory, RhinoRealm realm) {
        super(factory);
        this.realm = realm;
        setInstructionObserverThreshold(10_000);
        setGenerateObserverCount(true);
    }

    // ------------------------------------------------------------------ 時間

    @Override
    protected void observeInstructionCount(int count) { stopIfLate(); }

    /** 名前を引くたびに通る。末尾の呼び出しは、命令の数え上げに掛からない。 */
    @Override
    public void storeScriptable(Scriptable value) {
        if (++lookups % LOOK_EVERY == 0) stopIfLate();
        super.storeScriptable(value);
    }

    private void stopIfLate() { if (realm.isLate()) throw new TooLong(reportRuntimeError(TooLong.TEXT, this)); }

    @Override
    public int getMaximumInterpreterStackDepth() { return 2_000; }

    // ------------------------------------------------------------------ 見せる型

    /** 型の名前ではじくのはここまで。どのメソッドを見せるかは {@link DomClasses}。 */
    @Override
    public boolean visibleToScripts(String name, ClassVisibilityContext at) {
        return name.equals("java.lang.String") || name.startsWith("io.github.bulixengine.web.") || name.startsWith("io.github.bulixengine.core.");
    }

    // ------------------------------------------------------------------ DOM → JavaScript

    /** 文字列・数・真偽は包まない（包むと {@code typeof} が {@code object} になる）。スクリプトの値は、そのまま返す（{@code event.detail}）。 */
    @Override
    public Object wrap(Scriptable scope, Object value, TypeInfo type) {
        if (value instanceof Number number) return number.doubleValue();
        return value instanceof String || value instanceof Boolean || value instanceof Scriptable ? value : super.wrap(scope, value, type);
    }

    @Override
    public Scriptable wrapAsJavaObject(Scriptable scope, Object value, TypeInfo type) {
        if (value instanceof List<?> list) return newArray(scope, list.stream().map(each -> javaToJS(each, scope)).toArray());
        return new DomObject(scope, value, type, this, realm);
    }

    // ------------------------------------------------------------------ JavaScript → DOM

    @Override
    public int internalConversionWeight(Object from, TypeInfo target) { return takes(from, target.asClass()) ? CONVERSION_TRIVIAL : super.internalConversionWeight(from, target); }

    @Override
    protected Object internalJsToJava(Object from, TypeInfo target) {
        Class<?> type = target.asClass();
        if (!takes(from, type)) return super.internalJsToJava(from, target);
        if (type == Node.class) return realm.text(toString(from));
        if (from instanceof Function function) return realm.callback(function, function, type);
        NativeObject object = (NativeObject) from;
        if (!type.isInterface()) return options(object, type);
        Object method = ScriptableObject.getProperty(object, "handleEvent", this);
        if (method instanceof Function function) return realm.callback(object, function, type);
        return super.internalJsToJava(from, target);
    }

    /** 関数は受け手に、{@code {…}} は受け手か設定（{@code EventInit} など）に、文字と数は文字の節（{@code append('x')}）になる。 */
    private static boolean takes(Object from, Class<?> type) {
        if (type == Node.class) return from instanceof CharSequence || from instanceof Number;
        boolean web = type.getName().startsWith(DomClasses.WEB);
        if (from instanceof Function) return type == Runnable.class || web && type.isInterface();
        return from instanceof NativeObject && !(from instanceof NativeArray) && web;
    }

    /** {@code {bubbles: true}} を {@code type} にする。値は {@code setX}（無い型は、組み立て役の {@code x}）へ渡す。知らない名前は、Web と同じく読まない。 */
    private Object options(NativeObject from, Class<?> type) {
        try {
            Method builder = method(type, "builder", 0);
            boolean setters = Arrays.stream(type.getConstructors()).anyMatch(c -> c.getParameterCount() == 0);
            if (!setters && builder == null) throw new NoSuchMethodException("builder");
            Object made = setters ? type.getConstructor().newInstance() : builder.invoke(null);
            for (Object id : from.getIds(this)) {
                String name = String.valueOf(id);
                Method set = method(made.getClass(), setters ? "set" + Character.toUpperCase(name.charAt(0)) + name.substring(1) : name, 1);
                if (set == null) continue;
                Object value = from.get(this, name, from);
                set.invoke(made, set.getParameterTypes()[0] == List.class ? list(value, set) : jsToJava(value, TypeInfo.of(set.getGenericParameterTypes()[0])));
            }
            return setters ? made : method(made.getClass(), "build", 0).invoke(made);
        } catch (InvocationTargetException e) {
            throw Context.reportRuntimeError(String.valueOf(e.getCause().getMessage()), this);
        } catch (ReflectiveOperationException e) {
            throw Context.reportRuntimeError(type.getSimpleName() + " cannot be made from an object", this);
        }
    }

    /** {@code attributeFilter: ['src']} や {@code threshold: 0.5}（1 つの値でもよい）。 */
    private List<Object> list(Object value, Method set) {
        Object[] all = value instanceof NativeArray array ? array.toArray() : new Object[] {value};
        TypeInfo each = set.getGenericParameterTypes()[0] instanceof ParameterizedType p ? TypeInfo.of(p.getActualTypeArguments()[0]) : TypeInfo.OBJECT;
        return Arrays.stream(all).map(v -> jsToJava(v, each)).toList();
    }

    private static @Nullable Method method(Class<?> type, String name, int count) {
        for (Method m : type.getMethods()) if (m.getName().equals(name) && m.getParameterCount() == count && !m.isBridge() && !m.isVarArgs()) return m;
        return null;
    }
}
