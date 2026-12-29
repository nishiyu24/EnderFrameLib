package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.dom.McHostElements;
import io.github.bulixengine.extension.ElementRenderer;
import io.github.bulixengine.extension.ExtensionContext;

/** Minecraft だけが描ける中身。26 ではまだ作っていない（要素の場所は空く。{@link McDrawing}）。 */
public final class McContent implements McHostElements.ClientContent {

    public McContent(String sessionId) {}

    @Override
    public void install(ExtensionContext ctx) {}

    @Override
    public ElementRenderer scene() {
        return slot -> null;
    }

    @Override
    public ElementRenderer entity() {
        return slot -> null;
    }
}
