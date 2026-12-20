package com.nishiyu.enderframelib.devdemo;

import com.mojang.brigadier.context.CommandContext;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import io.github.bulixengine.demo.blocks.BlocksApp;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/**
 * 開発の起動だけにあるクライアントのコマンド {@code /bulix_demo blocks}: エンジンの見本（{@code core/demo}）のブロックの見本を、MOD の
 * クライアント API（{@link EnderFrameClientAPI#open}）の画面で開き、単体の窓と同じ {@link BlocksApp#wire} でつなぐ。ゲームの中でドラッグ＆
 * ドロップ（画面の中のドラッグ・OS から窓へ落としたファイル）を手で確かめるためのもの。MOD の JAR には入らない（{@code mod/build.gradle} の
 * {@code devDemo}）。
 */
@EventBusSubscriber(modid = EnderFrameLib.MODID, value = Dist.CLIENT)
public final class DemoCommands {

    private static final String SESSION = "bulix_demo_blocks";

    private DemoCommands() {}

    @SubscribeEvent
    static void register(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("bulix_demo")
                .then(Commands.literal("blocks").executes(DemoCommands::openBlocks)));
    }

    private static int openBlocks(CommandContext<CommandSourceStack> c) {
        Path page = findUp(BlocksApp.PAGE);
        if (page == null) {
            c.getSource().sendFailure(Component.literal("見本の頁が見つからない: " + BlocksApp.PAGE));
            return 0;
        }
        String html;
        try {
            html = Files.readString(page, StandardCharsets.UTF_8);
        } catch (IOException e) {
            c.getSource().sendFailure(Component.literal("見本の頁を読めない: " + e.getMessage()));
            return 0;
        }
        // チャットの画面はコマンドを走らせた後に閉じるので、開くのは次の仕事にする
        Minecraft.getInstance().tell(() -> {
            ClientSession session = EnderFrameClientAPI.get()
                    .open(Ui.html(html).size(BlocksApp.WIDTH, BlocksApp.HEIGHT).session(SESSION));
            session.post(() -> BlocksApp.wire(session.document().getDefaultView()));
        });
        return 1;
    }

    /** 作業ディレクトリ（{@code mod/run}）から上へ、リポジトリ直下からの道 {@code rel} を探す。 */
    private static Path findUp(String rel) {
        for (Path dir = Path.of("").toAbsolutePath(); dir != null; dir = dir.getParent()) {
            Path p = dir.resolve(rel);
            if (Files.isRegularFile(p)) return p;
        }
        return null;
    }
}
