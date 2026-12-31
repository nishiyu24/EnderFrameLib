package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.client.renderer.McDrawing;
import io.github.bulixengine.extension.HostDrawing;
import io.github.bulixengine.extension.HostFont;
import io.github.bulixengine.extension.HostTextRun;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

/**
 * Minecraft の書体（ビットマップの字形）をビューの文字の書体にする（エンジンの公開の {@link HostFont}。M6f-7F）。字の送り幅は Minecraft
 * のスレッドでコピーした表（{@link McGlyphAdvances}）で測り、文字の並びは Minecraft の文脈でテクスチャへ描く（{@link McDrawing}。2 倍で描いて
 * 線形で縮める。字形は 1 画素より細い画素で描かれうるので、最近傍で縮めると列・行が落ちる）。
 *
 * <p>以前は MOD の {@code McFontResolver} がビューの書体の解決を丸ごと替え（エンジンの内部の {@code BitmapFontFace}・{@code SystemFonts}）、
 * 描く文字はエンジンの内部の口 {@code HostTextures} でフレームごとに集めて描き置いた。</p>
 *
 * <p>書体の単位: 1 em = 9（Minecraft の字の高さ）、ベースラインの上 7・下 2。太字は Minecraft の {@code §l} の幅。</p>
 */
public final class McHostFont implements HostFont {
    private static final float UNITS_PER_EM = 9f, ASCENT = 7f, DESCENT = 2f;
    /** 文字を何倍で描いて縮めるか。 */
    private static final int SUPERSAMPLE = 2;
    /** Minecraft のいつもの書体の名前。 */
    private static final String USUAL = "minecraft";
    /** 1 刻みに、字の送り幅をコピーしてよい時間。 */
    private static final long FILL_NANOS = 2_000_000;
    /** 書体の名前（小文字）→ 書体（資源の再読み込みで捨てる）。 */
    private static final Map<String, McHostFont> FONTS = new ConcurrentHashMap<>();

    private final String family;
    private final McGlyphAdvances advances;

    private McHostFont(String family) {
        this.family = family;
        this.advances = McGlyphAdvances.of(() -> fontOf(family));
    }

    /** ビューの拡張が渡す書体の引き方: Minecraft の書体の名前なら書体、違えば null（エンジンの書体へ回す）。 */
    public static HostFont of(String family) {
        if (family == null) return null;
        String lower = family.toLowerCase(Locale.ROOT);
        if (lower.equals("minecraft:default") || lower.equals("pixel")) lower = USUAL; // 同じ書体
        return McFonts.names(lower) ? FONTS.computeIfAbsent(lower, McHostFont::new) : null;
    }

    /** 覚えた書体を捨てる（資源の再読み込み）。 */
    static void clear() {
        FONTS.clear();
    }

    /**
     * 字の送り幅を少しずつコピーしておく（ゲームの 1 刻みに 1 度、Minecraft のスレッド）。いつもの書体は、ページを開く前からコピーする: ページに初めて字が出たときに
     * 論理の側が聞きに来ても、描いている途中なら答えられない（{@link McGlyphAdvances}）。
     */
    public static void tick() {
        if (Minecraft.getInstance().getOverlay() != null) return; // 資源の読み込みの間は、書体がまだ揃っていない
        long until = System.nanoTime() + FILL_NANOS;
        FONTS.computeIfAbsent(USUAL, McHostFont::new);
        for (McHostFont f : FONTS.values()) f.advances.fill(until);
    }

    /** 書体の名前の Minecraft の書体（Minecraft のスレッド。無ければ既定の書体）。 */
    static Font fontOf(String family) {
        Font f = McFonts.font(family);
        if (f != null) return f;
        Minecraft mc = Minecraft.getInstance();
        return mc != null ? mc.font : null;
    }

    @Override public float unitsPerEm() { return UNITS_PER_EM; }

    @Override public float ascent() { return ASCENT; }

    @Override public float descent() { return DESCENT; }

    @Override
    public float advance(String text, boolean bold) {
        // U+00A0（&nbsp;）は Minecraft の書体に空白の幅の字形が無いので、空白として測る（描くときも同じ置き換えをする）
        float w = advances.width(text.replace('\u00A0', ' '), bold);
        if (w >= 0f) return w;
        // Minecraft の書体がまだ無い（ワールドの読み込みの前）: 既定の書体の平均の送り幅で見積もる（書体が届けば資源の再読み込みで測り直す）
        return text.codePointCount(0, text.length()) * (bold ? 7f : 6f);
    }

    @Override
    public HostDrawing draw(HostTextRun run) {
        if ((run.color() >>> 24) < 4) return null; // Minecraft の書体はアルファ 4 未満を不透明にして描く
        return McDrawing.draw(run, 0L, run.width(), run.height(), run.pixelWidth() * SUPERSAMPLE, run.pixelHeight() * SUPERSAMPLE, true,
                g -> drawRun(g, run));
    }

    /** 文字の並びを測るときと同じ倍率・ベースラインで描く（Minecraft の文脈。座標は項目の左上を原点にした CSS px）。 */
    private void drawRun(GuiGraphics g, HostTextRun run) {
        Font font = fontOf(family);
        if (font == null) return;
        float scale = run.fontSize() / UNITS_PER_EM;
        String text = run.text().replace('\u00A0', ' ');
        if (run.bold() && !text.startsWith("§l")) text = "§l" + text;
        g.pose().pushPose();
        g.pose().translate(0f, run.baseline() - ASCENT * scale, 0f);
        g.pose().scale(scale, scale, 1f);
        g.drawString(font, text, 0, 0, run.color(), run.shadow());
        int lineW = (int) Math.ceil(run.width() / scale);
        if (run.underline()) g.fill(0, 8, lineW, 9, run.color());
        if (run.lineThrough()) g.fill(0, 4, lineW, 5, run.color());
        g.pose().popPose();
    }
}
