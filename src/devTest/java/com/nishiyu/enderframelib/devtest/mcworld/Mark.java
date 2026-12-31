package com.nishiyu.enderframelib.devtest.mcworld;

import org.jetbrains.annotations.Nullable;

/** ページに置く物 1 つ（{@link Brush} が受け取った描く命令を、HTML の要素 1 つにした物）。場所と大きさは、中の窓の左上からの画素。 */
sealed interface Mark {
    record Box(float x, float y, float w, float h) {
        boolean meets(Box o) { return x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h; }

        boolean within(Box o) { return x >= o.x && y >= o.y && x + w <= o.x + o.w && y + h <= o.y + o.h; }

        /** 重なる所（無ければ null）。 */
        @Nullable
        Box cut(Box o) {
            float l = Math.max(x, o.x), t = Math.max(y, o.y), r = Math.min(x + w, o.x + o.w), b = Math.min(y + h, o.y + o.h);
            return r > l && b > t ? new Box(l, t, r - l, b - t) : null;
        }
    }

    /** 下の絵との混ぜ方（CSS の {@code mix-blend-mode}）。 */
    enum Mix {
        OVER(""),
        /** 照準（本物は {@code ONE_MINUS_DST_COLOR, ONE_MINUS_SRC_COLOR}。{@code exclusion} と同じ式）。 */
        INVERT("exclusion"),
        /** 選んだ文字（本物は、色と、下の絵の反転の OR）。白の {@code difference} と、色の {@code lighten} の 2 枚で同じになる。 */
        DIFFER("difference"), LIGHTEN("lighten");

        final String css;

        Mix(String css) { this.css = css; }
    }

    Box box();

    /** 切り抜く所（切り抜かなければ null）。 */
    @Nullable Box clip();

    /** 要素の名前。 */
    String tag();

    /** {@code style} 属性。{@code unit} は 1 画素の CSS px。 */
    String style(float unit);

    /** 塗り（上から下へのグラデーション）。 */
    record Fill(Box box, int top, int bottom, Mix mix) implements Mark {
        @Override public Box clip() { return null; }

        @Override public String tag() { return "div"; }

        @Override
        public String style(float unit) {
            StringBuilder s = place(box, unit).append("background:");
            if (top == bottom) s.append(hex(top));
            else gradient(s, top, bottom);
            return mixed(s.append(';'), mix).toString();
        }
    }

    /** 絵。{@code src} は {@link Album} の名前。 */
    record Image(Box box, String src, float alpha, Mix mix, @Nullable Box clip) implements Mark {
        @Override public String tag() { return "img"; }

        @Override
        public String style(float unit) {
            StringBuilder s = place(box, unit);
            if (alpha < 1) s.append("opacity:").append(number(alpha)).append(';');
            return clipped(mixed(s, mix), box, clip, unit).toString();
        }
    }

    /** 1 続きの同じ見た目の文字。{@code font} は書体の場所、{@code box} の高さは文字の大きさ、{@code shadow} は影のずれ（無ければ 0）。 */
    record Text(Box box, String text, String font, int color, float shadow, @Nullable Box clip) implements Mark {
        static final String PLAIN = "minecraft:default";

        @Override public String tag() { return "span"; }

        @Override
        public String style(float unit) {
            StringBuilder s = new StringBuilder(96).append("left:").append(px(box.x, unit)).append(";top:").append(px(box.y, unit)).append(";font-size:").append(px(box.h, unit)).append(";color:").append(hex(color)).append(';');
            if (shadow > 0) s.append("text-shadow:").append(px(shadow, unit)).append(' ').append(px(shadow, unit)).append(' ').append(hex(color & 0xFF000000 | color >> 2 & 0x3F3F3F)).append(';');
            if (!font.equals(PLAIN)) s.append("font-family:'").append(font).append("';");
            return clipped(s, box, clip, unit).toString();
        }
    }

    // ------------------------------------------------------------------ CSS の書き方

    private static StringBuilder place(Box b, float unit) {
        return new StringBuilder(96).append("left:").append(px(b.x, unit)).append(";top:").append(px(b.y, unit)).append(";width:").append(px(b.w, unit)).append(";height:").append(px(b.h, unit)).append(';');
    }

    private static StringBuilder mixed(StringBuilder s, Mix mix) { return mix == Mix.OVER ? s : s.append("mix-blend-mode:").append(mix.css).append(';'); }

    private static StringBuilder clipped(StringBuilder s, Box b, @Nullable Box clip, float unit) {
        if (clip == null) return s;
        return s.append("clip-path:inset(").append(px(Math.max(0, clip.y - b.y), unit)).append(' ').append(px(Math.max(0, b.x + b.w - clip.x - clip.w), unit)).append(' ')
                .append(px(Math.max(0, b.y + b.h - clip.y - clip.h), unit)).append(' ').append(px(Math.max(0, clip.x - b.x), unit)).append(");");
    }

    static String px(float v, float unit) { return number(v * unit) + "px"; }

    private static String number(float v) {
        float r = Math.round(v * 1000) / 1000f;
        return r == (int) r ? Integer.toString((int) r) : Float.toString(r);
    }

    /** ARGB → {@code #rrggbbaa}。 */
    static String hex(int argb) { return String.format("#%06x%02x", argb & 0xFFFFFF, argb >>> 24); }

    /** CSS は不透明さを掛けてから色を混ぜ、本物は掛けずに混ぜる。両方が変わるときだけ、間を刻んで本物に合わせる。 */
    private static void gradient(StringBuilder s, int from, int to) {
        int steps = (from & 0xFFFFFF) == (to & 0xFFFFFF) || from >>> 24 == to >>> 24 ? 1 : 8;
        s.append("linear-gradient(");
        for (int i = 0; i <= steps; i++) s.append(i == 0 ? "" : ",").append(hex(between(from, to, i / (float) steps)));
        s.append(')');
    }

    static int between(int from, int to, float at) {
        int out = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int a = from >>> shift & 255, b = to >>> shift & 255;
            out |= Math.round(a + (b - a) * at) << shift;
        }
        return out;
    }
}
