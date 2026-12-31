package com.nishiyu.enderframelib.devtools.panel;

import java.math.BigDecimal;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.jetbrains.annotations.Nullable;

/**
 * 欄の中の数を、上下のキーで増減する（EF13-1）。
 *
 * @param text 増減した後の全体
 * @param from 数の初め
 * @param to   数の終わりの次
 */
record NumberStep(String text, int from, int to) {
    /** 数（{@code #123} と、名前の中の数字は除く）。 */
    private static final Pattern NUMBER = Pattern.compile("(?<![\\w#.-])-?(?:\\d+(?:\\.\\d+)?|\\.\\d+)");

    /** {@code caret} の所か、その後ろの初めの数を {@code by} だけ動かす。後ろに無ければ、最後の数。数が無ければ null。 */
    static @Nullable NumberStep of(String text, int caret, BigDecimal by) {
        int from = -1, to = -1;
        for (Matcher m = NUMBER.matcher(text); m.find(); ) {
            from = m.start();
            to = m.end();
            if (to >= caret) break;
        }
        if (from < 0) return null;
        BigDecimal now = new BigDecimal(text.substring(from, to)).add(by).stripTrailingZeros();
        String fresh = now.toPlainString();
        return new NumberStep(text.substring(0, from) + fresh + text.substring(to), from, from + fresh.length());
    }
}
