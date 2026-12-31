package com.nishiyu.enderframelib.client.media;

import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 画面のブロックに結んだスピーカーのブロック（画面のレンダラーが描くたびにコピーする。M6f-7G-3 で {@code WebVideos} から分けた）。画面の動画の音は
 * 結んだスピーカーの位置から鳴らし、結んでいなければ画面の位置から鳴らす（{@link McAudioOutput}）。ワールドを離れたら忘れる。
 */
public final class ScreenSpeakers {
    private static final Map<BlockPos, List<BlockPos>> LINKS = new ConcurrentHashMap<>();

    private ScreenSpeakers() {}

    /** 画面 {@code screen} に結んだスピーカー（空なら結びを外す）。 */
    public static void link(BlockPos screen, List<BlockPos> speakers) {
        if (speakers == null || speakers.isEmpty()) {
            LINKS.remove(screen);
            return;
        }
        List<BlockPos> was = LINKS.get(screen);
        if (was == null || !was.equals(speakers)) LINKS.put(screen.immutable(), new ArrayList<>(speakers));
    }

    /** 画面 {@code screen} に結んだスピーカー（無ければ null）。 */
    static List<BlockPos> of(BlockPos screen) {
        return LINKS.get(screen);
    }

    /** 全て忘れる（ワールドを離れたとき）。 */
    public static void clear() {
        LINKS.clear();
    }
}
