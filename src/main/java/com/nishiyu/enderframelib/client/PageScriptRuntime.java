package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.Window;
import org.jetbrains.annotations.Nullable;

/** ページの {@code <script>} の実行系（EF12-3）。JAR には入れず、Rhino の MOD（KubeJS にも付いてくる）があるときだけつなぐ。 */
public interface PageScriptRuntime {

    /** 文書 {@code window} の実行の場を作る。文書ごとに 1 つで、大域も分かれる。 */
    PageScriptRealm open(Window window, PageScriptHost host);

    /** 入っている実行系。無ければ null。 */
    static @Nullable PageScriptRuntime find() {
        try {
            return (PageScriptRuntime) Class.forName("com.nishiyu.enderframelib.client.script.RhinoPages").getConstructor().newInstance();
        } catch (ReflectiveOperationException | LinkageError e) {
            return null; // Rhino が無い
        }
    }
}
