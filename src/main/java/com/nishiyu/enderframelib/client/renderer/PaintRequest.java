package com.nishiyu.enderframelib.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionFrame;
import io.github.bulixengine.host.ElementHandle;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;

import java.util.Collection;

/**
 * 1 枚の面を描く指定。{@link SurfaceRenderer} だけが作り、{@link MinecraftHostSurface} が読む。
 * ホストは {@link SurfaceStyle} を通して設定する。
 *
 * @param session      描くセッション（公開のビューを持つ）
 * @param frame        論理の側が確定したフレーム（{@link SessionFrame#committed} を描く）
 * @param hidden       塗りを除く要素（エンティティの上に別に描く要素。{@code View#render} の {@code hidden}）
 * @param width        面の幅（姿勢の単位。ブロックの面はブロック数 × {@code RESOLUTION}、画面の空間の面はビューの CSS px）
 * @param height       面の高さ
 * @param opacity      どれだけ濃く描くか（{@link SurfaceStyle#opacity}）
 * @param frameMs      描き直す最短の間隔（{@link SurfaceStyle#frameMs}）
 */
record PaintRequest(
        SessionContext session,
        SessionFrame frame,
        Collection<ElementHandle> hidden,
        int width,
        int height,
        PoseStack poseStack,
        MultiBufferSource buffer,
        int packedLight,
        boolean playAudio,
        boolean is2DAudio,
        BlockPos audioPos,
        boolean screenSpaceText,
        float opacity,
        int frameMs
) {
    String sessionId() {
        return session.sessionId();
    }
}
