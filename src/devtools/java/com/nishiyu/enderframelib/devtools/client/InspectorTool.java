package com.nishiyu.enderframelib.devtools.client;

import com.nishiyu.enderframelib.client.gui.PageTool;
import com.nishiyu.enderframelib.devtools.DevTools;

/** 本体の画面が見つける、DevTools の口（{@code META-INF/services}）。 */
public final class InspectorTool implements PageTool {
    @Override
    public OnScreen onScreen() { return new InspectorOverlay(DevTools::active, new ProblemWatch(line -> { }, Runnable::run)); }
}
