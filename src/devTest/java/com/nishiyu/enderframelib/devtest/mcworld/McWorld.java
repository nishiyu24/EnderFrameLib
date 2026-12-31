package com.nishiyu.enderframelib.devtest.mcworld;

import com.mojang.brigadier.Command;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** このパッケージが外に見せる名前と入口。別の MOD へ移すときは、ここと {@link McWorldScreen}・{@link Monitor} だけを直す。 */
@EventBusSubscriber(modid = McWorld.OWNER, value = Dist.CLIENT)
public final class McWorld {
    /** 持ち主の MOD の ID。DevTools などの組の MOD も、名前がこれで始まる。 */
    static final String OWNER = "enderframelib";
    /** 資源の名前空間（{@code assets/mcworld/}）。 */
    static final String NAMESPACE = "mcworld";
    static final ResourceLocation PAGE = ResourceLocation.fromNamespaceAndPath(NAMESPACE, "world.html");
    static final Logger LOG = LoggerFactory.getLogger(NAMESPACE);

    private McWorld() {}

    /**
     * 命令 {@code /efdevc mc}（外のワールドのコピーを歩く）と {@code /efdevc mc inner}（中のワールドで遊ぶ）。同じ根へ別の登録を重ねられる。
     * チャットの画面が閉じた後に開く。
     */
    @SubscribeEvent
    static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("efdevc").then(Commands.literal("mc").executes(ctx -> open(false)).then(Commands.literal("inner").executes(ctx -> open(true)))));
    }

    private static int open(boolean inner) {
        Minecraft mc = Minecraft.getInstance();
        mc.tell(() -> mc.setScreen(new McWorldScreen(inner)));
        return Command.SINGLE_SUCCESS;
    }
}
