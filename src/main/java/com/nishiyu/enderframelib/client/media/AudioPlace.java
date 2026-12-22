package com.nishiyu.enderframelib.client.media;

import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * セッションの動画の音を鳴らす場所（M6f-7G-3。描き手が描くたびにセッションへ写し、{@link McAudioOutput} が読む）。
 *
 * @param play 鳴らすか（品物の表示・音を許さない面は鳴らさない）
 * @param twoD 聞き手からの相対の 2D の音か（画面・手に持った品物）
 * @param pos  世界の中の位置（ブロックの画面。結んだスピーカーがあればそちらから鳴らす）
 */
public record AudioPlace(boolean play, boolean twoD, @Nullable BlockPos pos) {
    /** 鳴らさない。 */
    public static final AudioPlace NONE = new AudioPlace(false, true, null);
}
