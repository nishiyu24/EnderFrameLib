package com.nishiyu.enderframelib.client.script;

import dev.latvian.mods.rhino.RhinoException;

/** 1 回の呼び出しが {@link RhinoRealm#LIMIT_MS} を超えた。スクリプトの {@code catch} と {@code finally} では受けられないよう、{@link Error} にする。 */
final class TooLong extends Error {
    static final String TEXT = "it ran for longer than " + RhinoRealm.LIMIT_MS + " ms and was stopped";

    /** 止めた所のファイルと行。 */
    final transient RhinoException at;

    TooLong(RhinoException at) {
        super(TEXT, null, false, false);
        this.at = at;
    }
}
