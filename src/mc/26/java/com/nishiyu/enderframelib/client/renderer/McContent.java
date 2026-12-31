package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.dom.McHostElements;
import io.github.bulixengine.extension.ElementRenderer;
import io.github.bulixengine.extension.ExtensionContext;
import java.util.List;
import java.util.Map;
import org.jetbrains.annotations.Nullable;

/** Minecraft だけが描ける中身。26 ではまだ作っていない（要素の場所は空く。{@link McDrawing}）。 */
public final class McContent implements McHostElements.ClientContent {

    public McContent(String sessionId) {}

    /** 要素の、Minecraft だけが描ける中身を描けないなら、その理由。 */
    public static @Nullable String undrawn(String tag, Map<String, String> attributes) {
        String src = attributes.getOrDefault("src", "").trim();
        boolean picture = tag.equals("img") && List.of("item:", "player:", "effect:", "fluid:").stream().anyMatch(src::startsWith);
        return picture || tag.equals("mc-scene") || tag.equals("mc-entity") ? "this version of Minecraft does not draw them yet" : null;
    }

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
