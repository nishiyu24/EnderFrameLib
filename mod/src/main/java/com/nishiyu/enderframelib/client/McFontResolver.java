package com.nishiyu.enderframelib.client;

import io.github.bulixengine.core.text.font.SystemFonts;
import io.github.bulixengine.core.text.model.BitmapFontFace;
import io.github.bulixengine.core.text.model.FontFace;
import io.github.bulixengine.core.text.model.FontResolver;
import io.github.bulixengine.core.text.model.FontStyle;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * キャンバスの文字（{@code fillText}）の書体。Minecraft の書体の名前は Minecraft の字の送り幅（{@link McGlyphAdvances}）で測る書体、
 * ほかはシステムの書体（M6f-7F。ビューの文字は {@link McHostFont} が公開の {@code HostFont} で測って描く。キャンバスは M6f-7G で画像の
 * 口へ移すまでエンジンの内部の書体の型を使う）。
 */
public final class McFontResolver implements FontResolver {

    public static final McFontResolver INSTANCE = new McFontResolver();

    private final Map<String, FontFace> faces = new ConcurrentHashMap<>();

    private McFontResolver() {}

    @Override
    public FontFace resolve(String fontFamily) {
        return faces.computeIfAbsent(fontFamily == null ? "" : fontFamily, McFontResolver::create);
    }

    /** 覚えた書体を捨てる（資源の再読み込み）。 */
    void clear() {
        faces.clear();
    }

    private static FontFace create(String fontFamily) {
        for (String part : fontFamily.split(",")) {
            String name = part.trim().replaceAll("^['\"]+|['\"]+$", "").toLowerCase(Locale.ROOT);
            if (McFonts.names(name)) return bitmapFace(name);
        }
        return SystemFonts.system().resolve(fontFamily.isEmpty() ? null : fontFamily);
    }

    private static FontFace bitmapFace(String family) {
        // 測るのは論理のスレッドなので、Minecraft の書体は直に引かず、Minecraft のスレッドで写した字の送り幅の表で測る（M3f-9b）
        McGlyphAdvances advances = McGlyphAdvances.of(() -> McHostFont.fontOf(family));
        return new BitmapFontFace() {
            @Override
            protected float naturalAdvance(String text, boolean bold) {
                float w = advances.width(text.replace('\u00A0', ' '), bold);
                return w >= 0f ? w : FontFace.FALLBACK.advance(text, NATURAL);
            }
        };
    }

    /** Minecraft がまだ無いときに素の大きさで測る指定（1 em = 素の大きさ）。 */
    private static final FontStyle NATURAL = new FontStyle(BitmapFontFace.DEFAULT_UNITS_PER_EM, false, false, 0f);
}
