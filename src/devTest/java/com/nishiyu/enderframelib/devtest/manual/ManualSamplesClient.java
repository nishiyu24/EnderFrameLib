package com.nishiyu.enderframelib.devtest.manual;

import com.mojang.brigadier.Command;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.client.EnderScreenRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.commands.Commands;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

import java.util.function.Supplier;

/**
 * 人の手で回す 7H-7 のサンプルのうち、クライアントの側（M6f-7H-7。開発の起動だけ）。クライアントの命令 {@code /efdevc canvas}
 * （{@link CanvasCheckScreen}）・{@code /efdevc voxel}（3D のブロックのゲーム）・{@code /efdevc drop}（{@link DropCheckScreen}）と、スピーカーへ結べる画面（{@link ManualSamples}）の描画。
 * 命令の名前はサーバーの {@code /efdev} と分ける（同じ根をクライアントとサーバーの両方に置くと、どちらかの枝が届かない）。
 */
@EventBusSubscriber(modid = EnderFrameLib.MODID, value = Dist.CLIENT)
public final class ManualSamplesClient {
    private ManualSamplesClient() {}

    @SubscribeEvent
    static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("efdevc")
                .then(Commands.literal("canvas").executes(ctx -> open(CanvasCheckScreen::new)))
                .then(Commands.literal("voxel").executes(ctx -> open(com.nishiyu.enderframelib.devtest.voxel.VoxelScreen::new)))
                .then(Commands.literal("drop").executes(ctx -> open(DropCheckScreen::new))));
    }

    /** チャットの画面が閉じた後に開く（命令はチャットの画面の中で走る）。 */
    private static int open(Supplier<Screen> screen) {
        Minecraft mc = Minecraft.getInstance();
        mc.tell(() -> mc.setScreen(screen.get()));
        return Command.SINGLE_SUCCESS;
    }

    /** スピーカーへ結べる画面をワールドに描く（クライアントの MOD のバス）。 */
    @EventBusSubscriber(modid = EnderFrameLib.MODID, value = Dist.CLIENT)
    static final class Renderers {
        private Renderers() {}

        @SubscribeEvent
        static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerBlockEntityRenderer(ManualSamples.SPEAKER_SCREEN_ENTITY, EnderScreenRenderer::new);
        }
    }
}
