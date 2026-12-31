package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.font.FontSet;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.StringDecomposer;
import org.joml.Matrix4f;

/**
 * 中のワールドで {@code Minecraft#font} に入れる書体。{@link Brush} へ書く文字だけを、字形の四角形ではなく文字のまま渡す（説明の窓のように、
 * {@code GuiGraphics} を通らずに書く所も同じ）。測り方と、ほかの所への描き方は本物のまま。
 */
final class Pen extends Font {
    /**
     * 同じ見た目の、続いた文字。
     *
     * @param x      書き出しからのずれ（GUI の座標）
     * @param width  幅
     * @param shadow 影のずれ（字形の種類で違う。漢字などは半目盛り）
     */
    record Run(String text, Style style, float x, float width, float shadow) { }

    private final Function<ResourceLocation, FontSet> sets;

    Pen(Font real) { this(ClientParts.get(ClientParts.FONTS, real), ClientParts.get(ClientParts.FISHY, real)); }

    private Pen(Function<ResourceLocation, FontSet> sets, boolean fishy) {
        super(sets, fishy);
        this.sets = sets;
    }

    /** 見た目か、影のずれの変わり目で分ける。 */
    private List<Run> runs(FormattedCharSequence text) {
        List<Run> out = new ArrayList<>();
        StringBuilder now = new StringBuilder();
        Style[] style = {Style.EMPTY};
        float[] x = {0}, shadow = {1};
        text.accept((at, s, c) -> {
            float off = c == ' ' ? shadow[0] : sets.apply(s.getFont()).getGlyphInfo(c, false).getShadowOffset();
            if (!s.equals(style[0]) || off != shadow[0]) {
                end(out, now, style[0], x, shadow[0]);
                style[0] = s;
                shadow[0] = off;
            }
            now.appendCodePoint(c);
            return true;
        });
        end(out, now, style[0], x, shadow[0]);
        return out;
    }

    private void end(List<Run> out, StringBuilder now, Style style, float[] x, float shadow) {
        if (now.isEmpty()) return;
        String text = now.toString();
        float width = getSplitter().stringWidth(FormattedText.of(text, style));
        out.add(new Run(text, style, x[0], width, shadow));
        x[0] += width;
        now.setLength(0);
    }

    private int write(Brush to, FormattedCharSequence text, float x, float y, int color, boolean shadow, Matrix4f pose) {
        List<Run> runs = runs(text);
        to.text(runs, x, y, (color & 0xFC000000) == 0 ? color | 0xFF000000 : color, shadow, pose);
        float end = x;
        for (Run r : runs) end += r.width;
        return (int) end + (shadow ? 1 : 0);
    }

    @Override
    public int drawInBatch(String text, float x, float y, int color, boolean shadow, Matrix4f pose, MultiBufferSource to, DisplayMode mode, int back, int light, boolean twoWay) {
        if (!(to instanceof Strokes s) || s.to == null) return super.drawInBatch(text, x, y, color, shadow, pose, to, mode, back, light, twoWay);
        String shown = twoWay ? bidirectionalShaping(text) : text;
        return write(s.to, sink -> StringDecomposer.iterateFormatted(shown, Style.EMPTY, sink), x, y, color, shadow, pose);
    }

    @Override
    public int drawInBatch(FormattedCharSequence text, float x, float y, int color, boolean shadow, Matrix4f pose, MultiBufferSource to, DisplayMode mode, int back, int light) {
        if (!(to instanceof Strokes s) || s.to == null) return super.drawInBatch(text, x, y, color, shadow, pose, to, mode, back, light);
        return write(s.to, text, x, y, color, shadow, pose);
    }
}
