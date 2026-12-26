package com.nishiyu.enderframelib.devtest.mcworld;

import io.github.bulixengine.extension.Extension;
import io.github.bulixengine.extension.HostImage;
import io.github.bulixengine.extension.ImageSource;
import io.github.bulixengine.extension.SurfaceImage;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.Nullable;

/** 頁の絵 {@code <img src="mcgui:…">} の置き場。描画のスレッドが入れ、頁の側がどのスレッドからでも引く。頁 1 つに 1 つ（{@link #extension}）。 */
final class Album implements ImageSource {
    private static final String SCHEME = "mcgui";

    private final Map<String, SurfaceImage> all = new ConcurrentHashMap<>();
    private long made;

    /** 頁に入れる拡張。置き場は {@code view.extensions().require(Album.class)} で引く。 */
    static Extension extension() {
        return ctx -> {
            Album album = new Album();
            ctx.resources().register(SCHEME, album);
            ctx.services().provide(Album.class, album);
        };
    }

    /** まだ使っていない名前（描画のスレッド）。 */
    String name() { return SCHEME + ":" + made++; }

    void put(String name, int width, int height, int[] argb) { all.put(name, SurfaceImage.of(width, height, argb)); }

    void remove(String name) { all.remove(name); }

    int size() { return all.size(); }

    @Nullable
    @Override public HostImage load(String src) { return all.get(src); }
}
