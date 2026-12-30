package com.nishiyu.enderframelib.client.script;

import dev.latvian.mods.rhino.BaseFunction;
import dev.latvian.mods.rhino.Context;
import dev.latvian.mods.rhino.Scriptable;
import dev.latvian.mods.rhino.Undefined;
import java.util.Arrays;

/** Java で書いた、スクリプトから呼ぶ関数。{@code new} でも呼べる（{@code new Event('x')}）。 */
final class PageFunction extends BaseFunction {
    /** 引数は JavaScript の値のまま。足りない分は {@code undefined} で埋めてある。 */
    @FunctionalInterface
    interface Body {
        Object call(Object[] args);
    }

    private final String name;
    private final int least;
    private final Body body;

    PageFunction(Scriptable scope, Scriptable prototype, String name, int least, Body body) {
        super(scope, prototype);
        this.name = name;
        this.least = least;
        this.body = body;
    }

    @Override
    public Object call(Context cx, Scriptable scope, Scriptable self, Object[] args) {
        Object[] all = args;
        if (args.length < least) {
            all = Arrays.copyOf(args, least);
            Arrays.fill(all, args.length, least, Undefined.INSTANCE);
        }
        return body.call(all);
    }

    /** {@code new} のときは、関数の返したものが新しい値になる。 */
    @Override
    public Scriptable createObject(Context cx, Scriptable scope) { return null; }

    @Override
    public String getFunctionName() { return name; }
}
