package com.nishiyu.enderframelib.client;

import com.mojang.blaze3d.font.GlyphProvider;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.core.text.model.FontFace;
import com.nishiyu.enderframelib.core.text.model.BitmapFontFace;
import com.nishiyu.enderframelib.core.text.model.FontResolver;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontOption;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.gui.font.providers.TrueTypeGlyphProviderDefinition;
import net.minecraft.resources.ResourceLocation;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.nishiyu.enderframelib.core.text.model.FontStyle;
import com.nishiyu.enderframelib.core.layout.model.LayoutMetrics;
import com.nishiyu.enderframelib.core.paint.model.PaintItem;
import com.nishiyu.enderframelib.core.text.font.OutlineFontFace;
import com.nishiyu.enderframelib.core.text.font.SystemFonts;
import com.nishiyu.enderframelib.core.text.font.FontFaceRules;
import com.nishiyu.enderframelib.core.text.font.WebFonts;
import java.io.InputStream;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * W3C CSS Fonts Module Level 3 標準の {@code @font-face} ルールおよび {@code font-family} プロパティを解決し、
 * Minecraft の TrueType (TTF/OTF) グリフプロバイダーおよび FontSet を動的に構築・キャッシュするフォントマネージャー。
 */
public class WebFontManager {

    public record FontFaceSpec(
            String familyName,
            ResourceLocation fontResource,
            float size,
            float oversample,
            float shiftX,
            float shiftY
    ) {}

    private static final Map<String, FontFaceSpec> REGISTERED_FACES = new ConcurrentHashMap<>();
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

    public static boolean isWebSansSerifFamily(String family) {
        return FontFaceRules.isWebSansSerifFamily(family);
    }

    /** CSS 文字列内の {@code @font-face} を解析して登録し、残りの CSS を返す。 */
    public static String extractAndRegisterFontFaces(String css) {
        return FontFaceRules.extractAndRegister(css, d -> {
            try {
                ResourceLocation loc = ResourceLocation.parse(d.src());
                registerFontFace(new FontFaceSpec(d.family(), loc, d.size(), d.oversample(), 0.0f, 0.0f));
            } catch (Exception ignored) {
            }
        });
    }

    /** 書体データの読み出しをリソースパックへつなぐ（起動時に 1 回）。 */
    public static void installFontReader() {
        com.nishiyu.enderframelib.core.EngineContext.global().updateHost(h -> h.withFontReader(source -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc == null) return null;
            ResourceLocation loc = ResourceLocation.tryParse(source);
            if (loc == null) return null;
            var resource = mc.getResourceManager().getResource(loc);
            if (resource.isEmpty()) return null;
            try (InputStream in = resource.get().open()) {
                return in.readAllBytes();
            }
        }));
    }

    public static void registerFontFace(FontFaceSpec spec) {
        if (spec == null || spec.familyName() == null) return;
        String key = FontFaceRules.cleanFamilyName(spec.familyName());
        REGISTERED_FACES.put(key, spec);
        FONT_CACHE.remove(key);
        McFontResolver.INSTANCE.clear();
    }

    /**
     * CSSの {@code font-family} 文字列（例: {@code "'JetBrains Mono', 'minecraft:alt', sans-serif"}）から
     * 描画に使用する {@link Font} インスタンスを解決する。
     */
    public static Font resolveFont(String fontFamilyCss) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return null;
        if (fontFamilyCss == null || fontFamilyCss.isBlank()) {
            return getDefaultFont();
        }

        for (String candidate : fontFamilyCss.split(",")) {
            String family = FontFaceRules.cleanFamilyName(candidate);
            if (family.isEmpty()) {
                continue;
            }

            Font cached = FONT_CACHE.get(family);
            if (cached != null) return cached;

            Font created = buildFontInstance(mc, family);
            if (created != null) {
                FONT_CACHE.put(family, created);
                return created;
            }
        }
        return getDefaultFont();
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
            FontFaceSpec spec = REGISTERED_FACES.get(family);
            if (spec != null) {
                ResourceLocation resLoc = spec.fontResource();
                String path = resLoc.getPath();
                if (path.endsWith(".ttf") || path.endsWith(".otf")) {
                    Font ttfFont = loadTrueTypeFont(mc, resLoc, spec.size(), spec.oversample(), spec.shiftX(), spec.shiftY());
                    if (ttfFont != null) return ttfFont;
                }
                FontSet fs = resolveExistingFontSet(mc, resLoc);
                if (fs != null) return new Font(id -> fs, false);
            }

            if ("alt".equals(family) || "enchant".equals(family) || "minecraft:alt".equals(family)) {
                ResourceLocation altLoc = ResourceLocation.withDefaultNamespace("alt");
                FontSet fs = resolveExistingFontSet(mc, altLoc);
                if (fs != null) return new Font(id -> fs, false);
            }
            if (isWebSansSerifFamily(family) || "uniform".equals(family) || "monospace".equals(family) || "minecraft:uniform".equals(family)) {
                Font uni = getUniformFont(mc);
                if (uni != null) return uni;
            }
            if ("pixel".equals(family) || "minecraft:default".equals(family)) {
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

    public static void clearCache() {
        FontFaceRules.reloadOutlineFonts();
        McFontResolver.INSTANCE.clear();
        FONT_CACHE.clear();
        cachedUniformFont = null;
        for (FontSet fs : CREATED_FONT_SETS) {
            try {
                fs.close();
            } catch (Exception ignored) {}
        }
        CREATED_FONT_SETS.clear();
    }

    static boolean prefersMinecraftFont(String fontFamily) {
        return FontFaceRules.prefersHostFont(fontFamily, WebFontManager::isMinecraftFamily);
    }

    /** Minecraft の書体を表す {@code font-family} の名前（小文字）。これらはビットマップの書体で描く（以前は :core の FontFaceRules にあった。M6a-3）。 */
    private static final java.util.Set<String> MINECRAFT_FAMILIES = java.util.Set.of(
            "minecraft:default", "minecraft:uniform", "minecraft:alt", "pixel", "uniform", "alt", "enchant", "minecraft");

    /** Minecraft の書体の名前か: 既知の名前・{@code @font-face} で Minecraft の書体として登録した名前・資源の場所（{@code ns:path}）の形。 */
    static boolean isMinecraftFamily(String lower) {
        return MINECRAFT_FAMILIES.contains(lower) || REGISTERED_FACES.containsKey(lower) || lower.contains(":");
    }

    /** 測定と描画が使う書体の解決（{@link McFontResolver}）。 */
    public static com.nishiyu.enderframelib.core.text.model.FontResolver fonts() {
        return McFontResolver.INSTANCE;
    }

    /** 要素の文字をシステムの書体で描くならその書体、Minecraft の書体で描くなら null。 */
    public static OutlineFontFace outlineFaceFor(PaintItem el) {
        String family = el.events() != null ? el.events().get("font-family") : null;
        return McFontResolver.INSTANCE.resolve(family) instanceof OutlineFontFace outline ? outline : null;
    }

    public static FontStyle fontStyleFor(PaintItem el, float fontSizePx) {
        return com.nishiyu.enderframelib.core.paint.ItemFonts.fontStyleFor(el, fontSizePx);
    }

    /** {@link com.nishiyu.enderframelib.core.paint.scene.SceneLayer} の文字をシステムの書体で描くならその書体。 */
    public static OutlineFontFace outlineFaceFor(com.nishiyu.enderframelib.core.paint.scene.SceneLayer layer) {
        String family = layer != null && layer.style != null ? layer.style.typed().inherited.fontFamily : null;
        return McFontResolver.INSTANCE.resolve(family) instanceof OutlineFontFace outline ? outline : null;
    }

    public static FontStyle fontStyleFor(com.nishiyu.enderframelib.core.paint.scene.SceneLayer layer) {
        if (layer == null || layer.style == null) return FontStyle.DEFAULT;
        return layer.style.typed().facts.fontStyle;
    }
}
