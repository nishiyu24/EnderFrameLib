package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.core.text.font.OutlineFontFace;
import com.nishiyu.enderframelib.core.text.font.SystemFonts;
import com.nishiyu.enderframelib.core.text.model.BitmapFontFace;
import com.nishiyu.enderframelib.core.text.model.FontFace;
import com.nishiyu.enderframelib.core.text.model.FontResolver;
import com.nishiyu.enderframelib.core.text.model.FontStyle;
import net.minecraft.client.gui.Font;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * {@code font-family} を測定用の書体にする。
 *
 * 何が壊れていたか: レイアウトは常に {@code Minecraft.font} で測るのに、
 * 描画は {@link WebFontManager#resolveFont} で {@code font-family} に応じた
 * 別のフォントを選んでいた。そのため {@code @font-face} を当てたテキストは
 * 折り返し位置・中央寄せ・省略位置がすべてずれていた。
 * {@code font-family} はここで 1 回だけ解決し、測定も描画も同じ書体を通す。
 *
 * ブラウザと同じく、{@code font-family} はシステムの書体（{@link SystemFonts}）で引く。
 * 以前は Web の sans-serif 系の名前をすべて Minecraft の unifont（16px のビットマップ）に寄せ、
 * それを CSS の大きさに拡大縮小して描いていたので、中間の倍率で線が潰れていた。
 * Minecraft の書体を明示したとき（{@link #prefersMinecraftFont}）と、システムに書体が 1 つも無いときだけ
 * ビットマップの書体を使う。太字を {@code §l} の前置で測るという Minecraft 固有の作法はそちらに閉じている。
 */
public final class McFontResolver implements FontResolver {

    public static final McFontResolver INSTANCE = new McFontResolver();

    private final Map<String, FontFace> faces = new ConcurrentHashMap<>();

    /** {@link #clear} のたびに増える。描いた結果を使い回す側が、書体の登録が変わったかを見分ける。 */
    private static final java.util.concurrent.atomic.AtomicInteger GENERATION = new java.util.concurrent.atomic.AtomicInteger();

    private McFontResolver() {}

    public static int generation() {
        return GENERATION.get();
    }

    @Override
    public FontFace resolve(String fontFamily) {
        return faces.computeIfAbsent(fontFamily == null ? "" : fontFamily, McFontResolver::create);
    }

    /** {@code @font-face} の登録などで解決結果が変わったときに捨てる。 */
    public void clear() {
        faces.clear();
        GENERATION.incrementAndGet();
        // 文字の幅が変わり得るので、前回の木と記憶を使わせない
        com.nishiyu.enderframelib.client.ClientWebManager.fontsChanged();
    }

    /**
     * ビットマップの書体を描くときの実フォント。描画側も測定と同じ書体を引くためにここを通す。
     * フォントは非同期に読み込まれるので、解決結果は保持せず毎回引き直す。
     */
    public static Font fontFor(String fontFamily) {
        Font resolved = (fontFamily == null || fontFamily.isBlank()) ? null : WebFontManager.resolveFont(fontFamily);
        if (resolved != null) return resolved;
        return WebFontManager.getDefaultFont();
    }

    private static FontFace create(String fontFamily) {
        if (!WebFontManager.prefersMinecraftFont(fontFamily)) {
            FontFace system = SystemFonts.system().resolve(fontFamily.isEmpty() ? null : fontFamily);
            if (system instanceof OutlineFontFace) return system;
        }
        return bitmapFace(fontFamily);
    }

    private static FontFace bitmapFace(String fontFamily) {
        // 測るのはセッションの論理のスレッドなので、Minecraft の書体は直に引かず、Minecraft のスレッドで写した字の送り幅の表で測る（M3f-9b）
        McGlyphAdvances advances = McGlyphAdvances.of(() -> fontFor(fontFamily));
        return new BitmapFontFace() {
            @Override
            protected float naturalAdvance(String text, boolean bold) {
                // U+00A0（&nbsp;）は Minecraft のフォントに空白の幅の字形が無いので、空白として測る（描画も同じ置き換えをする）
                float w = advances.width(text.replace(' ', ' '), bold);
                return w >= 0f ? w : FontFace.FALLBACK.advance(text, FontStyleHolder.NATURAL);
            }
        };
    }

    /**
     * Minecraft がまだ無い状況（ワールド読み込み前のレイアウト）で素のサイズを測るための指定。
     * 1em = 素のサイズなので倍率 1.0 になる。
     */
    private static final class FontStyleHolder {
        static final FontStyle NATURAL =
                new FontStyle(BitmapFontFace.DEFAULT_UNITS_PER_EM, false, false, 0f);
    }
}
