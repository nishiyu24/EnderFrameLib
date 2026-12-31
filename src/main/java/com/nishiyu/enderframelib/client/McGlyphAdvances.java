package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.EnderFrameLib;
import net.minecraft.client.gui.Font;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntFunction;
import java.util.function.Supplier;

/**
 * Minecraft の書体の字の送り幅の表（M3f-9b。計画書 §1.18 決定 CE）。Minecraft の {@link Font} は描画スレッドのもの（字形の記憶と書体の
 * 組は同期していない）なので、セッションの論理のスレッドからは測らない。字の送り幅を 256 字の塊ごとに Minecraft のスレッドでコピーし、論理の
 * スレッドはコピーした表を足して幅を出す（Minecraft の {@code Font#width} も字ごとの送り幅の和の切り上げ。カーニングは無い）。
 *
 * <p>よく出る塊は、Minecraft のスレッドが刻みごとに少しずつコピーしておく（{@link #fill}）。ほかの塊は、文字列ごとにまとめて Minecraft のスレッドへ 1 回頼んで待つ。
 * ビューを描く間の Minecraft のスレッドは、論理の側を待っていることがあり（画像の知らせ）、そのときは互いに待ち合う（EF3-14）ので、
 * 答えが無いまま待つのは合わせて {@link #PATIENCE} までにし、過ぎたら「分からない」と答えて、届いてから測り直す。Minecraft のスレッドの上か、
 * 戻す口が呼び手のスレッドなら、その場でコピーする。表は書体の登録が変わると面ごと捨てる（{@link McHostFont#clear}）。</p>
 *
 * <p>{@code §} と次の 1 字は Minecraft の書式の印として幅に入れない（{@code §l} で太字、色と {@code §r} で戻す。{@code Font#width} と同じ
 * 読み方）。</p>
 */
final class McGlyphAdvances {
    private static final int BLOCK = 256;
    /** 先にコピーする塊の終わり。 */
    private static final int END = 0x1FC;
    /** 答えが無いまま待ってよい合計（ナノ秒）。 */
    private static final long PATIENCE = 1_000_000_000L;

    /** 塊 1 つ。コピーし終えるまでは、頼んである。 */
    private static final class Block {
        final CompletableFuture<float[]> copied = new CompletableFuture<>();
    }

    /** 塊の番号 → 送り幅をコピーする（Minecraft のスレッドで呼ぶ）。 */
    private final IntFunction<float[]> copyBlock;
    /** 塊の番号 → 送り幅（前半 256 が通常、後半 256 が太字）。書体が無ければ {@link #NO_FONT}（Minecraft の無い環境。書体の登録が変われば面ごと捨てる）。 */
    private final ConcurrentHashMap<Integer, Block> blocks = new ConcurrentHashMap<>();
    /** 「分からない」と答えた後で、幅が届いた（Minecraft のスレッドで呼ぶ）。 */
    private final Runnable late;
    /** 待ってよい残り。答えが届くたびに戻す。 */
    private final AtomicLong patience = new AtomicLong(PATIENCE);
    private volatile boolean guessed;
    /** 次に先にコピーする塊（Minecraft のスレッドだけが触る）。 */
    private int next;
    static final float[] NO_FONT = new float[0];

    /**
     * @param copyBlock 塊の番号から送り幅（前半 256 が通常、後半 256 が太字。書体が無ければ {@link #NO_FONT}）をコピーする（Minecraft のスレッドで呼ぶ）
     * @param late      「分からない」と答えた後で幅が届いたときにすること（測り直す）
     */
    McGlyphAdvances(IntFunction<float[]> copyBlock, Runnable late) {
        this.copyBlock = copyBlock;
        this.late = late;
    }

    /** {@code font}（Minecraft のスレッドで引く。無ければ null）の表。 */
    static McGlyphAdvances of(Supplier<Font> font) {
        return new McGlyphAdvances(index -> copy(font.get(), index), ClientWebManager::fontsChanged);
    }

    /** 書体の塊の送り幅をコピーする（Minecraft のスレッド）。 */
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
        ask(text);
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

    /** {@code text} の字の塊のうち、まだ頼んでいないものを、1 回で全て頼む（塊ごとに頼んで待つと、その数だけ Minecraft のスレッドを待つ）。 */
    private void ask(String text) {
        Map<Integer, Block> missing = null;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i), index = cp / BLOCK;
            i += Character.charCount(cp);
            if (blocks.containsKey(index)) continue;
            Block mine = new Block();
            if (blocks.putIfAbsent(index, mine) != null) continue;
            if (missing == null) missing = new LinkedHashMap<>();
            missing.put(index, mine);
        }
        if (missing == null) return;
        Map<Integer, Block> all = missing;
        ClientLogicThreads.toGame(() -> all.forEach(this::copyTo));
    }

    /** 頼んである塊の送り幅（論理の側。まだ分からなければ null）。 */
    private float[] block(int index) {
        Block b = blocks.get(index);
        if (b == null) return null; // コピーできなかった。次に測るときに、また頼む
        if (b.copied.isDone()) return b.copied.join();
        long t0 = System.nanoTime();
        float[] answer = ClientLogicThreads.await(b.copied, patience.get(), null);
        if (answer != null) return answer;
        patience.addAndGet(t0 - System.nanoTime());
        guessed = true;
        return b.copied.getNow(null);
    }

    /** 塊をコピーする（Minecraft のスレッド）。コピーできなければ、次に聞かれたときにまた頼む。 */
    private void copyTo(int index, Block b) {
        if (b.copied.isDone()) return;
        float[] out = null;
        try {
            out = copyBlock.apply(index);
        } catch (RuntimeException e) {
            EnderFrameLib.LOGGER.warn("Reading the widths of characters U+{}.. failed", Integer.toHexString(index * BLOCK), e);
            blocks.remove(index, b);
        }
        b.copied.complete(out);
        patience.set(PATIENCE);
        if (out == null || !guessed) return;
        guessed = false;
        late.run();
    }

    /**
     * よく出る塊（基本多言語面と、絵文字の U+1F000〜U+1FBFF）を、時刻 {@code until}（{@link System#nanoTime}）まで少しずつコピーする（Minecraft のスレッド）。
     * 1 度に少なくとも 1 つ進む。書体がまだ無ければ、次に呼ばれたときにコピーする。
     */
    void fill(long until) {
        while (next < END) {
            Block b = blocks.compute(next, (i, had) -> had == null || had.copied.isDone() && had.copied.join() == NO_FONT ? new Block() : had);
            copyTo(next, b);
            if (b.copied.join() == NO_FONT) return;
            next = next == 0xD7 ? 0xE0 : next == 0xFF ? 0x1F0 : next + 1; // サロゲートと、使われない面は飛ばす
            if (System.nanoTime() - until >= 0) return;
        }
    }
}
