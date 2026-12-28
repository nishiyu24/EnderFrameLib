package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

/**
 * 面を「どう描くか」の全部。置き場所（ブロック・アイテム・GUI など）の違いは姿勢と大きさだけで、
 * 描き方の違いはここに集まる。{@link SurfaceRenderer#draw} が受け取る唯一の設定。
 *
 * <p>場所ごとの既定は {@code gui} / {@code hud} / {@code billboard} / {@code world} / {@code item} / {@code overlay}。
 * そこから {@code with*} で 1 項目ずつ変える。中身はすべてコアの描画（{@link MinecraftHostSurface}）が描くので、
 * 旧レンダラの奥行きの積み方・距離での部品の間引き・層の平坦化の指定は M3a で無くなった。</p>
 *
 * @param light           パックされたライト
 * @param audio           メディアの音
 * @param screenSpaceText 画面に平行に描く面か（GUI・HUD。文字の解像度を画面の倍率に合わせ、GUI の照明に戻す）
 * @param lodColor        遠距離の塗りの色（ARGB。アルファ 0 なら遠距離では何も描かない）
 * @param lodActive       遠距離の塗りだけで描くか
 * @param hideMounted     エンティティの上に描く要素（{@code data-mount-entity}。{@link com.nishiyu.enderframelib.client.SessionFrame#mounted}）を
 *                        描かないか（HUD。ビューの {@code render} の {@code hidden} で省くので、レイアウトと当たり判定は変わらない）
 * @param frameMs         動く頁を描き直す最短の間隔（ms。これより短い間は、前に描いたテクスチャを貼る。0 なら毎フレーム）
 *
 * <p>ホバー中の要素の {@code title} のツールチップはエンジンが描く（M6f-7C。以前の面の上の Minecraft の飾りと、それを止める
 * {@code withHovered} は無くした）。</p>
 */
public record SurfaceStyle(int light, Audio audio, boolean screenSpaceText,
                           int lodColor, boolean lodActive, boolean hideMounted, int frameMs) {

    private static final int FULL_BRIGHT = 0xF000F0;

    /** メディアの音を鳴らすか・2D（画面）か・鳴らす位置。 */
    public record Audio(boolean play, boolean twoD, @Nullable BlockPos pos) {
        public static final Audio NONE = new Audio(false, true, null);
        public static final Audio SCREEN = new Audio(true, true, null);

        public static Audio at(BlockPos pos) { return new Audio(true, false, pos); }
    }

    // ------------------------------------------------------------------ 場所ごとの既定

    public static SurfaceStyle gui(boolean playAudio) {
        return new SurfaceStyle(FULL_BRIGHT, new Audio(playAudio, true, null), true, 0, false, false, 0);
    }

    public static SurfaceStyle hud() {
        return new SurfaceStyle(FULL_BRIGHT, Audio.NONE, true, 0, false, true, 0);
    }

    public static SurfaceStyle billboard() {
        return new SurfaceStyle(FULL_BRIGHT, Audio.NONE, true, 0, false, false, 0);
    }

    /** ワールドに置いた面（ブロック・ホログラム）。 */
    public static SurfaceStyle world(int light) {
        return new SurfaceStyle(light, Audio.NONE, false, 0, false, false, frameMs(0));
    }

    public static SurfaceStyle item(int light) {
        return new SurfaceStyle(light, Audio.NONE, false, 0, false, false, frameMs(0));
    }

    public static SurfaceStyle overlay(int light) {
        return item(light).withAudio(new Audio(false, true, null));
    }

    // ------------------------------------------------------------------ 1 項目ずつ変える

    public SurfaceStyle withAudio(Audio audio) {
        return new SurfaceStyle(light, audio, screenSpaceText, lodColor, lodActive, hideMounted, frameMs);
    }

    /** 遠距離（64 ブロック超）では {@code color} で全体を塗る。 */
    public SurfaceStyle withLod(int color, double distSqr) {
        return withLod(color, distSqr, 64.0);
    }

    /** {@code lodDistance} ブロックより遠ければ {@code color} で全体を塗る。 */
    public SurfaceStyle withLod(int color, double distSqr, double lodDistance) {
        return new SurfaceStyle(light, audio, screenSpaceText, color, distSqr > lodDistance * lodDistance, hideMounted, frameMs);
    }

    /** ワールドの中の面（ブロック・ホログラム・手に持った面）の描き直しの間隔。面が決めた間隔（0 なら決めていない）と、遊ぶ人の設定で決まる。 */
    private static int frameMs(int asked) { return EnderFrameBuiltInConfig.CURRENT.worldRepaints.intervalMs(asked); }

    /** ワールドの中の面が、動く頁を描き直す最短の間隔を {@code ms} に決める（0 以下なら、面の既定のまま。遊ぶ人の設定が上限）。 */
    public SurfaceStyle withFrameInterval(int ms) {
        return ms <= 0 ? this : new SurfaceStyle(light, audio, screenSpaceText, lodColor, lodActive, hideMounted, frameMs(ms));
    }
}
