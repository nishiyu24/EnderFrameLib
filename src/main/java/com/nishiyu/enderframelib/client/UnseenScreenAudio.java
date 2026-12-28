package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.client.media.AudioPlace;
import com.nishiyu.enderframelib.client.media.McAudioOutput;
import com.nishiyu.enderframelib.client.media.ScreenSpeakers;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.function.Function;

/**
 * 視界に入っていないブロックの画面の音（M6f-7H-7）。画面の動画の音はビューを描くときに進むので、背を向ける・裏へ回る・スピーカーのそばで
 * 画面を見ていない間は途切れた。フレームの終わりに、描かれなかった画面のうち音の届く距離に聞き手がいるものだけ、描かずに音を進める
 * （{@code View#stepMedia}。ページの描画とテクスチャの転送はしない）。届かない画面・壊された画面・読み込まれていないチャンクの画面は進めない。
 */
public final class UnseenScreenAudio {
    private UnseenScreenAudio() {}

    /** フレームの終わり（{@code RenderFrameEvent.Post}。Minecraft の描画スレッド）。 */
    public static void frameEnd() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        BlockPos listener = mc.player.blockPosition();
        for (SessionContext session : ClientWebManager.sessions()) {
            step(session, listener, pos -> mc.level.getBlockEntity(pos) instanceof WebScreenBlockEntity s ? s : null);
        }
    }

    /** セッション 1 つ分。音を進めたら true。 */
    static boolean step(SessionContext session, BlockPos listener, Function<BlockPos, WebScreenBlockEntity> screens) {
        AudioPlace place = session.takeUnseenAudio();
        if (place == null || !place.play() || place.twoD() || place.pos() == null || session.view().isClosed()) return false;
        WebScreenBlockEntity screen = screens.apply(place.pos());
        if (screen == null || !screen.isMaster() || !session.sessionId().equals(screen.getSessionId())) return false;
        ScreenSpeakers.link(place.pos(), screen.getLinkedSpeakers()); // 見ていない間に結び直した・外した
        if (!McAudioOutput.reaches(place, listener)) return false;
        session.view().stepMedia();
        if (session.frame().video()) session.use().drawn(ClientFrameClock.now()); // 聞こえている間は、見えなくても使っている
        return true;
    }
}
