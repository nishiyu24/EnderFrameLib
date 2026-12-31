package com.nishiyu.enderframelib.devtools.game;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** 口の無い、Minecraft の中の値とメソッドに触る。 */
public final class Inside {
    private Inside() {}

    public static void call(Class<?> of, Object target, String name, Class<?>[] types, Object... args) {
        try {
            Method m = of.getDeclaredMethod(name, types);
            m.setAccessible(true);
            m.invoke(target, args);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    public static Object get(Class<?> of, String name, Object target) {
        try {
            Field f = of.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(target);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void set(Class<?> of, String name, Object target, Object value) {
        try {
            Field f = of.getDeclaredField(name);
            f.setAccessible(true);
            f.set(target, value);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
