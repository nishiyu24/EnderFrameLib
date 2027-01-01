package com.nishiyu.enderframelib.dom.control;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * 選んでいる色。灰色や黒は色合いを持たないので、{@code #rrggbb} から作り直さずに、これを持ち続ける（暗くしてから明るくしても、元の色合いに戻る）。
 *
 * @param hue        色合い（0〜360）
 * @param saturation 鮮やかさ（0〜1）
 * @param brightness 明るさ（0〜1）
 */
record PickedColor(double hue, double saturation, double brightness) {
    PickedColor {
        hue = Math.clamp(hue, 0, 360);
        saturation = Math.clamp(saturation, 0, 1);
        brightness = Math.clamp(brightness, 0, 1);
    }

    static PickedColor of(int rgb) {
        double r = (rgb >> 16 & 255) / 255.0, g = (rgb >> 8 & 255) / 255.0, b = (rgb & 255) / 255.0;
        double max = Math.max(r, Math.max(g, b)), range = max - Math.min(r, Math.min(g, b));
        double sixth = range == 0 ? 0 : max == r ? (g - b) / range : max == g ? 2 + (b - r) / range : 4 + (r - g) / range;
        return new PickedColor((sixth < 0 ? sixth + 6 : sixth) * 60, max == 0 ? 0 : range / max, max);
    }

    /** {@code #rrggbb}（{@code #} は無くてもよい）。読めなければ null。3 桁の形は読まない（6 桁を打つ途中で、違う色になる）。 */
    static @Nullable PickedColor parse(String text) {
        String hex = text.strip().replaceFirst("^#", "");
        return hex.matches("[0-9a-fA-F]{6}") ? of(Integer.parseInt(hex, 16)) : null;
    }

    /** 同じ色を読んだだけなら、今の色合いと鮮やかさのまま。 */
    PickedColor become(PickedColor other) { return other.hex().equals(hex()) ? this : other; }

    String hex() {
        return String.format(Locale.ROOT, "#%02x%02x%02x", part(5), part(3), part(1));
    }

    /** 赤・緑・青の 1 つ（CSS Color 4 の {@code hsv} からの求め方と同じ形）。 */
    private int part(int n) {
        double k = (n + hue / 60) % 6;
        return (int) Math.round(255 * (brightness - brightness * saturation * Math.max(0, Math.min(1, Math.min(k, 4 - k)))));
    }

    PickedColor withHue(double hue) { return new PickedColor(hue, saturation, brightness); }

    PickedColor with(double saturation, double brightness) { return new PickedColor(hue, saturation, brightness); }

    /** この色合いの、いちばん鮮やかな色。 */
    String pure() { return new PickedColor(hue, 1, 1).hex(); }
}
