package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.EnderFrameLib;
import io.github.bulixengine.extension.Extension;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * ほかの MOD がこれから開くページに足す、エンジンの拡張（公開の口は {@code EnderFrameClientAPI#addPageExtension}。EF8-4。以前は {@code ServiceLoader}
 * で探す内部の口で、開発用のサンプルだけが使った）。
 */
public final class PageExtensions {
    private static final List<Function<String, @Nullable Extension>> ADDED = new CopyOnWriteArrayList<>();

    private PageExtensions() {}

    public static void add(Function<String, @Nullable Extension> factory) { ADDED.add(Objects.requireNonNull(factory, "factory")); }

    public static void remove(Function<String, @Nullable Extension> factory) { ADDED.remove(factory); }

    /** セッション {@code sessionId} のビューに足すものを渡す。1 つの MOD の失敗で、ほかの MOD のページまで開けなくしない。 */
    static void forEach(String sessionId, Consumer<Extension> into) {
        for (Function<String, @Nullable Extension> factory : ADDED) {
            Extension extension;
            try {
                extension = factory.apply(sessionId);
            } catch (RuntimeException e) {
                EnderFrameLib.LOGGER.error("A page extension failed; page {} opens without it", sessionId, e);
                continue;
            }
            if (extension != null) into.accept(extension);
        }
    }
}
