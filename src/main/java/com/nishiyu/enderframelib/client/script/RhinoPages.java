package com.nishiyu.enderframelib.client.script;

import com.nishiyu.enderframelib.client.PageScriptHost;
import com.nishiyu.enderframelib.client.PageScriptRealm;
import com.nishiyu.enderframelib.client.PageScriptRuntime;
import dev.latvian.mods.rhino.CachedClassStorage;
import dev.latvian.mods.rhino.ContextFactory;
import io.github.bulixengine.web.Window;

/** Rhino（KubeJS に付いてくる JavaScript の実行系）を、ページの {@code <script>} につなぐ（EF12-3）。{@link PageScriptRuntime#find} が名前で作る。 */
public final class RhinoPages extends ContextFactory implements PageScriptRuntime {
    private final DomClasses classes = new DomClasses();

    /** Rhino が無ければ、読む所で失敗する。 */
    public RhinoPages() {}

    @Override
    public CachedClassStorage getCachedClassStorage() { return classes; }

    @Override
    public PageScriptRealm open(Window window, PageScriptHost host) { return new RhinoRealm(this, window, host); }
}
