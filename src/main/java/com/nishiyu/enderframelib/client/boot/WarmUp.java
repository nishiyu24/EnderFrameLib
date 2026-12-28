package com.nishiyu.enderframelib.client.boot;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.renderer.SurfaceRenderer;
import com.nishiyu.enderframelib.client.renderer.SurfaceStyle;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import io.github.bulixengine.host.BulixEngine;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

/**
 * 一度きりの準備を、ゲームの起動の間に済ませる（EF3-4）。以前は最初に開いた画面が全てを引き受け、開発機でもゲームが約 0.3 秒止まった。
 *
 * <p>CPU の分（クラス・既定のスタイル・書体）は、エンジンが裏のスレッドで済ませる。GPU の装置と MOD の頁の道は描画のスレッドでしか作れないので、
 * 読み込みが終わる瞬間に、見本の頁を 1 枚、ほかの MOD と同じ口で開き、見えない所に描いて閉じる。</p>
 */
final class WarmUp {
    static final String ID = "enderframelib:warm_up";
    /** 頁がこのフレーム数で出来なければ、やめる。 */
    private static final int PATIENCE = 600;
    private static final String PAGE = """
            <style>
              body { margin: 0; font: 14px sans-serif; color: #eee }
              .card { display: flex; gap: 8px; margin: 8px; padding: 8px; border: 1px solid #567; border-radius: 6px; background: linear-gradient(#234, #123); box-shadow: 0 2px 6px rgba(0,0,0,.5) }
              .slots { display: grid; grid-template-columns: repeat(9, 18px); gap: 2px } .slots i { height: 18px; background: #345 }
            </style>
            <div class="card"><b>Aa 0123</b><button>OK</button><input value="text"></div>
            <div class="slots"><i></i><i></i><i></i></div>
            """;

    private final Future<?> engineReady;
    private final Consumer<String> draw;
    private @Nullable ClientSession page;
    private int waited;

    WarmUp(Future<?> engineReady, Consumer<String> draw) {
        this.engineReady = engineReady;
        this.draw = draw;
    }

    /**
     * クライアントの起動で 1 度呼ぶ。
     *
     * @return エンジンの準備が済むと完了する（設定で切ってあれば、すぐ）
     */
    static CompletableFuture<?> start() {
        BulixEngine.preloadSystemFonts(); // 書体の一覧だけは、切ってあっても裏で読む
        if (!EnderFrameBuiltInConfig.CURRENT.prepareAtStartup) return CompletableFuture.completedFuture(null);
        CompletableFuture<?> engineReady = BulixEngine.prewarm();
        WarmUp warmUp = new WarmUp(engineReady, WarmUp::drawOffScreen);
        NeoForge.EVENT_BUS.addListener(RenderFrameEvent.Post.class, new Consumer<>() {
            @Override
            public void accept(RenderFrameEvent.Post event) {
                Minecraft mc = Minecraft.getInstance();
                if (warmUp.step(mc.isGameLoadFinished(), mc.level != null)) NeoForge.EVENT_BUS.unregister(this);
            }
        });
        return engineReady;
    }

    /**
     * 1 フレーム進める（描画のスレッド）。開く・描くを別のフレームに分ける。
     *
     * @return 済んだか、やめたか（もう呼ばなくてよい）
     */
    boolean step(boolean gameLoaded, boolean inWorld) {
        if (inWorld) return finish(); // 遊んでいる間は止めない
        if (!gameLoaded || !engineReady.isDone()) return false;
        try {
            if (page == null) {
                page = EnderFrameClientAPI.get().hud(Ui.html(PAGE).session(ID)); // HUD はワールドの中でしか描かれないので、見えない
                return false;
            }
            SessionContext session = ClientWebManager.getSession(ID);
            if (session != null && !session.frame().hasScene() && ++waited < PATIENCE) return false;
            draw.accept(ID);
        } catch (RuntimeException | LinkageError e) {
            EnderFrameLib.LOGGER.warn("[EnderFrameLib] could not prepare pages at startup; the first page prepares them instead", e);
        }
        return finish();
    }

    private boolean finish() {
        if (page != null) page.close();
        page = null;
        return true;
    }

    private static void drawOffScreen(String id) {
        Minecraft mc = Minecraft.getInstance();
        PoseStack pose = new PoseStack();
        pose.translate(-1e5f, -1e5f, 0);
        float scale = (float) (WebHudRenderer.pageSize().dpr() / mc.getWindow().getGuiScale()); // HUD と同じ倍率。違うと、描く瞬間に描画器を作り直す
        pose.scale(scale, scale, 1);
        var buffer = mc.renderBuffers().bufferSource();
        SurfaceRenderer.drawView(id, SurfaceStyle.hud(), pose, buffer);
        buffer.endBatch();
    }
}
