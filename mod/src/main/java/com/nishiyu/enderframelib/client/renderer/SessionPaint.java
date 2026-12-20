package com.nishiyu.enderframelib.client.renderer;

import io.github.bulixengine.common.HostedViews;
import io.github.bulixengine.core.paint.resource.ImageProvider;

/**
 * セッションのビューの画像の読み方（PUBLIC_API_DESIGN の M6f-7C。{@code HostedViews.Hooks} の残り。M6f-7G で公開の口へ移す）: 画像・動画・
 * キャンバスの画素（{@link MinecraftMediaBridge}）。書体と Minecraft だけが描ける中身は M6f-7F で公開の拡張の口（{@link McContent}）へ移した。
 */
public final class SessionPaint {
    private SessionPaint() {}

    /** 画像の読み方（ビューを作るときに 1 度読む）。 */
    public static ImageProvider images() {
        return MinecraftMediaBridge.INSTANCE;
    }

    /** Minecraft のビューのフック（画像の読み方）。セッションの論理の側のフックはこれを継いで足す。 */
    public static class Hooks implements HostedViews.Hooks {
        @Override public ImageProvider images() { return SessionPaint.images(); }
    }
}
