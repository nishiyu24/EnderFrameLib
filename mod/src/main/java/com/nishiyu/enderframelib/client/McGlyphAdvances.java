package com.nishiyu.enderframelib.client;

import net.minecraft.client.gui.Font;

import java.util.concurrent.ConcurrentHashMap;
import java.util.function.IntFunction;
import java.util.function.Supplier;

/**
 * Minecraft の書体の字の送り幅の表（M3f-9b。計画書 §1.18 決定 CE）。Minecraft の {@link Font} は描画スレッドのもの（字形の記憶と書体の
 * 組は同期していない）なので、セッションの論理のスレッドからは測らない。字の送り幅を 256 字の塊ごとに Minecraft のスレッドで写し、論理の
 * スレッドは写した表を足して幅を出す（Minecraft の {@code Font#width} も字ごとの送り幅の和の切り上げ。カーニングは無い）。
 *
 * <p>塊が無ければ Minecraft のスレッドへ 1 回頼んで待つ（Minecraft のスレッドは論理の側を待たないので詰まらない。待つのは文書に初めて
 * 出た塊だけ）。Minecraft のスレッドの上か、戻す口が呼び手のスレッドなら、その場で写す。表は書体の登録が変わると面ごと捨てる
 * （{@link McFontResolver#clear}）。</p>
 *
 * <p>{@code §} と次の 1 字は Minecraft の書式の印として幅に入れない（{@code §l} で太字、色と {@code §r} で戻す。{@code Font#width} と同じ
 * 読み方）。</p>
 */
final class McGlyphAdvances {
    private static final int BLOCK = 256;

    /** 塊の番号 → 送り幅を写す（Minecraft のスレッドで呼ぶ）。 */
    private final IntFunction<float[]> copyBlock;
    /** 塊の番号 → 送り幅（前半 256 が通常、後半 256 が太字）。書体が無ければ {@link #NO_FONT}（Minecraft の無い環境。書体の登録が変われば面ごと捨てる）。 */
    private final ConcurrentHashMap<Integer, float[]> blocks = new ConcurrentHashMap<>();
    static final float[] NO_FONT = new float[0];

    /** @param copyBlock 塊の番号から送り幅（前半 256 が通常、後半 256 が太字。書体が無ければ {@link #NO_FONT}）を写す（Minecraft のスレッドで呼ぶ） */
    McGlyphAdvances(IntFunction<float[]> copyBlock) {
        this.copyBlock = copyBlock;
    }

    /** {@code font}（Minecraft のスレッドで引く。無ければ null）の表。 */
    static McGlyphAdvances of(Supplier<Font> font) {
        return new McGlyphAdvances(index -> copy(font.get(), index));
    }

    /** 書体の塊の送り幅を写す（Minecraft のスレッド）。 */
    static float[] copy(Font f, int index) {
        if (f == null) return NO_FONT;
        float[] out = new float[BLOCK * 2];
        var splitter = f.getSplitter();
        for (int i = 0; i < BLOCK; i++) {
            int cp = index * BLOCK + i;
            if (!Character.isValidCodePoint(cp) || (cp >= 0xD800 && cp <= 0xDFFF)) continue;
            String ch = new String(Character.toChars(cp));
            out[i] = splitter.stringWidth(net.minecraft.network.chat.FormattedText.of(ch));
            out[BLOCK + i] = splitter.stringWidth(net.minecraft.network.chat.FormattedText.of(ch,
                    net.minecraft.network.chat.Style.EMPTY.withBold(true)));
        }
        return out;
    }

    /**
     * {@code text} の幅（Minecraft の {@code Font#width} と同じく和の切り上げ）。書体がまだ無い（Minecraft が無い・答えない）なら負の値。
     */
    float width(String text, boolean bold) {
        float sum = 0f;
        boolean b = bold;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '§') {
                if (i >= text.length()) break;
                char code = Character.toLowerCase(text.charAt(i++));
                if (code == 'l') b = true;
                else if (code == 'r') b = bold;
                else if (Character.digit(code, 16) >= 0) b = false; // 色は書式を外す
                continue;
            }
            float[] block = block(cp / BLOCK);
            if (block == null || block == NO_FONT) return -1f;
            sum += block[(b ? BLOCK : 0) + cp % BLOCK];
        }
        return (float) Math.ceil(sum);
    }

    private float[] block(int index) {
        float[] got = blocks.get(index);
        if (got != null) return got;
        float[] block = ClientLogicThreads.fromGame(() -> copyBlock.apply(index), null); // 答えなければ記憶せず、今回は既定の測り
        if (block != null) blocks.putIfAbsent(index, block);
        return block;
    }
}
