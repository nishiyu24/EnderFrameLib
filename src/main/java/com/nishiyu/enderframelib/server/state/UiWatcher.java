package com.nishiyu.enderframelib.server.state;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * ページの出来事を見る側（KubeJS の連携。EF12-2）。出来事はサーバーのスレッドで、ページの状態を変えている途中に届くので、その場ではページに触れない。することは
 * {@link Runnable} で返すと、その tick の終わりに、起きた順に走る。
 */
public interface UiWatcher {

    /** {@code player} が {@code page} を見始めた。 */
    @Nullable Runnable opened(UIStateImpl page, ServerPlayer player);

    /** {@code player} が {@code page} を見終わった（値はまだ読める）。 */
    @Nullable Runnable closed(UIStateImpl page, ServerPlayer player);

    /** {@code page} の {@code keys} の値が変わった（消えた値も）。{@code keys} は、この呼び出しの間だけ読める。 */
    @Nullable Runnable changed(UIStateImpl page, Set<String> keys);

    /** 確かめの済んだ操作 {@code action} を、受け手に渡してよいか。これだけは、その場で走る。 */
    boolean allows(UIStateImpl page, ServerPlayer player, String action, CompoundTag payload);
}
