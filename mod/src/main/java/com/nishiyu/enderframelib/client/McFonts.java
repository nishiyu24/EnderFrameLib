package com.nishiyu.enderframelib.client;

import com.mojang.blaze3d.font.GlyphProvider;
import com.nishiyu.enderframelib.EnderFrameLib;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontOption;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.providers.TrueTypeGlyphProviderDefinition;
import net.minecraft.resources.ResourceLocation;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Minecraft の書体（{@code font-family} の Minecraft の名前 → Minecraft の {@link Font}）。ビューの文字はこれを字形をホストが描く書体
 * （{@link McHostFont}。エンジンの公開の {@code HostFont}）として測って描く（M6f-7F。以前は {@code WebFontManager} がエンジンの内部の
 * {@code FontFaceRules}・{@code SystemFonts} と global の {@code @font-face} の受け手・書体の読み手を差し込み、MOD の {@code McFontResolver}
 * がビューの書体の解決を丸ごと替えていた）。{@code @font-face} はエンジンがビューごとに読む。
 *
 * <p>Minecraft の書体の名前: {@code minecraft}・{@code minecraft:default}・{@code pixel}（既定のビットマップ）、{@code alt}・{@code enchant}・
 * {@code minecraft:alt}、{@code uniform}・{@code minecraft:uniform}、資源の場所の形 {@code 名前空間:道}（既存の書体の組か TTF・OTF）。
 * {@link Font} は Minecraft のスレッドで引く。</p>
 */
public final class McFonts {
    private McFonts() {}

    /** Minecraft の書体の名前（小文字）。 */
    private static final Set<String> NAMES = Set.of("minecraft:default", "minecraft:uniform", "minecraft:alt", "pixel", "uniform", "alt",
            "enchant", "minecraft");

    /** {@code family}（小文字・引用符なし）が Minecraft の書体の名前か。 */
    public static boolean names(String family) {
        return family != null && (NAMES.contains(family) || family.indexOf(':') > 0);
    }



    private static final Map<String, Font> FONT_CACHE = new ConcurrentHashMap<>();
    private static final Set<FontSet> CREATED_FONT_SETS = ConcurrentHashMap.newKeySet();
    private static Method cachedGetFontSetMethod;
    private static volatile Font cachedUniformFont;

    /**
     * Minecraft バニラ同梱の Unicode 通常フォント（minecraft:uniform）を取得・キャッシュする。
     * ドット絵ではない滑らかな通常文字フォント。
     */
    public static Font getUniformFont(Minecraft mc) {
        if (cachedUniformFont != null) return cachedUniformFont;
        if (mc == null) return null;
        try {
            ResourceLocation uniLoc = ResourceLocation.withDefaultNamespace("uniform");
            FontSet fs = resolveExistingFontSet(mc, uniLoc);
            if (fs != null) {
                cachedUniformFont = new Font(id -> fs, false);
                return cachedUniformFont;
            }
        } catch (Exception ignored) {
        }
        return mc.font;
    }

    /**
     * Web UI のデフォルトフォントを取得する。
     * 通常文字（minecraft:uniform）を優先し、利用できない場合は mc.font にフォールバックする。
     */
    public static Font getDefaultFont() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return null;
        Font uniform = getUniformFont(mc);
        return uniform != null ? uniform : mc.font;
    }

    /** Minecraft の書体の名前 {@code family}（小文字）の書体（Minecraft のスレッド。無ければ null）。 */
    public static Font font(String family) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || family == null || family.isEmpty()) return null;
        Font cached = FONT_CACHE.get(family);
        if (cached != null) return cached;
        Font created = buildFontInstance(mc, family);
        if (created != null) FONT_CACHE.put(family, created);
        return created;
    }

    private static FontSet resolveExistingFontSet(Minecraft mc, ResourceLocation loc) {
        if (mc == null || mc.font == null) return null;
        try {
            if (cachedGetFontSetMethod == null) {
                try {
                    cachedGetFontSetMethod = Font.class.getDeclaredMethod("getFontSet", ResourceLocation.class);
                    cachedGetFontSetMethod.setAccessible(true);
                } catch (NoSuchMethodException e) {
                    for (Method m : Font.class.getDeclaredMethods()) {
                        if (m.getReturnType() == FontSet.class && m.getParameterCount() == 1 && m.getParameterTypes()[0] == ResourceLocation.class) {
                            m.setAccessible(true);
                            cachedGetFontSetMethod = m;
                            break;
                        }
                    }
                }
            }
            if (cachedGetFontSetMethod != null) {
                return (FontSet) cachedGetFontSetMethod.invoke(mc.font, loc);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static Font buildFontInstance(Minecraft mc, String family) {
        try {
            if ("alt".equals(family) || "enchant".equals(family) || "minecraft:alt".equals(family)) {
                ResourceLocation altLoc = ResourceLocation.withDefaultNamespace("alt");
                FontSet fs = resolveExistingFontSet(mc, altLoc);
                if (fs != null) return new Font(id -> fs, false);
            }
            if ("uniform".equals(family) || "minecraft:uniform".equals(family)) {
                Font uni = getUniformFont(mc);
                if (uni != null) return uni;
            }
            if ("pixel".equals(family) || "minecraft:default".equals(family) || "minecraft".equals(family)) {
                return mc.font;
            }
            if (family.contains(":")) {
                ResourceLocation customLoc = ResourceLocation.parse(family);
                if (customLoc.getPath().endsWith(".ttf") || customLoc.getPath().endsWith(".otf")) {
                    Font ttfFont = loadTrueTypeFont(mc, customLoc, 11.0f, 4.0f, 0.0f, 0.0f);
                    if (ttfFont != null) return ttfFont;
                }
                FontSet fs = resolveExistingFontSet(mc, customLoc);
                if (fs != null) return new Font(id -> fs, false);
            }
        } catch (Exception e) {
            EnderFrameLib.LOGGER.debug("Failed to resolve custom font '{}': {}", family, e.getMessage());
        }
        return null;
    }

    private static Font loadTrueTypeFont(Minecraft mc, ResourceLocation ttfLocation, float size, float oversample, float shiftX, float shiftY) {
        try {
            ResourceLocation normalized = ttfLocation;
            if (normalized.getPath().startsWith("font/")) {
                normalized = ResourceLocation.fromNamespaceAndPath(normalized.getNamespace(), normalized.getPath().substring(5));
            }
            TrueTypeGlyphProviderDefinition def = new TrueTypeGlyphProviderDefinition(
                    normalized,
                    size,
                    oversample,
                    new TrueTypeGlyphProviderDefinition.Shift(shiftX, shiftY),
                    ""
            );
            var loaderEither = def.unpack();
            if (loaderEither.left().isPresent()) {
                var glyphProvider = loaderEither.left().get().load(mc.getResourceManager());
                FontSet fontSet = new FontSet(mc.getTextureManager(), ttfLocation);
                GlyphProvider.Conditional conditional = new GlyphProvider.Conditional(
                        glyphProvider,
                        FontOption.Filter.ALWAYS_PASS
                );
                fontSet.reload(List.of(conditional), Set.of());
                CREATED_FONT_SETS.add(fontSet);
                return new Font(id -> fontSet, false);
            }
        } catch (Exception e) {
            EnderFrameLib.LOGGER.warn("Could not load TrueType font {}: {}", ttfLocation, e.getMessage());
        }
        return null;
    }

    /** 資源の再読み込み: 覚えた書体と作った書体の組を捨て、MOD の全てのビューに書体の中身が変わったことを知らせる（測り直し・描き直し）。 */
    public static void clearCache() {
        FONT_CACHE.clear();
        cachedUniformFont = null;
        for (FontSet fs : CREATED_FONT_SETS) {
            try {
                fs.close();
            } catch (Exception ignored) {}
        }
        CREATED_FONT_SETS.clear();
        McHostFont.clear();
        McFontResolver.INSTANCE.clear();
        ClientWebManager.fontsChanged();
    }
}
