package com.nishiyu.enderframelib.client.media;

import java.nio.ByteBuffer;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/** 動画の音が使う、音の装置の口（{@link OpenAlDevice}。試験は代わりを渡す）。緩衝と音源は番号で指し、番号は装置を開いている間だけ使える。 */
interface AudioDevice {
    /** 装置を開き直した回数。替わったら、前に作った番号は全て使えない。 */
    int opened();

    /** {@code ids} の長さだけ緩衝を作る。装置が無ければ偽。 */
    boolean buffers(int[] ids);

    void fill(int buffer, int format, ByteBuffer pcm, int rate);

    void deleteBuffer(int buffer);

    int source();

    /** 止めて消す。 */
    void deleteSource(int source);

    void queue(int source, int buffer);

    /** 積んである緩衝の数。 */
    int queued(int source);

    /** 積んだうちの、鳴らし終えた緩衝の数。 */
    int played(int source);

    /** 鳴らし終えた緩衝を 1 つ外す。 */
    int unqueue(int source);

    boolean playing(int source);

    void play(int source);

    void pause(int source);

    /** 止めて、積んだ緩衝を全て外す。 */
    void empty(int source);

    /** {@code at} のブロックの真ん中（null なら聞き手の所）から、{@code gain} の大きさで鳴らす。 */
    void place(int source, @Nullable BlockPos at, float gain);
}
