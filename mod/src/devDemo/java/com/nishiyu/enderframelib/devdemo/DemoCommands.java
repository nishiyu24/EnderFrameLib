package com.nishiyu.enderframelib.devdemo;

import com.mojang.brigadier.context.CommandContext;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import io.github.bulixengine.demo.blocks.BlocksApp;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;

/**
 * 開発の起動だけにあるクライアントのコマンド {@code /bulix_demo blocks}: エンジンの見本（{@code core/demo}）のブロックの見本を、MOD の
 * クライアント API（{@link EnderFrameClientAPI#open}）の画面で開き、単体の窓と同じ {@link BlocksApp#wire} でつなぐ。ゲームの中でドラッグ＆
 * ドロップ（画面の中のドラッグ・OS から窓へ落としたファイル）を手で確かめるためのもの。MOD の JAR には入らない（{@code mod/build.gradle} の
 * {@code devDemo}）。
 *
 * <p>{@code /bulix_demo blocks surface} は、照準の先のディスプレイブロックの面（世界に貼った面）のクライアントのセッションへ同じ頁を読み込む。
 * 面への入力（照準で当てる押下・ドラッグ・離す）はそのセッションへ渡るので、世界の中でドラッグ＆ドロップを試せる。サイトを割り当てた面は
 * サーバーから木が届いて上書きされるので、サイトの無い面で使う。手元だけの頁で、サーバーと他のプレイヤーには見えない。</p>
 */
@EventBusSubscriber(modid = EnderFrameLib.MODID, value = Dist.CLIENT)
public final class DemoCommands {

    private static final String SESSION = "bulix_demo_blocks";

    private DemoCommands() {}

    @SubscribeEvent
    static void register(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("bulix_demo")
                .then(Commands.literal("blocks").executes(DemoCommands::openBlocks)
                        .then(Commands.literal("surface").executes(DemoCommands::blocksOnSurface))));
    }

    private static int openBlocks(CommandContext<CommandSourceStack> c) {
        String html = readPage(c);
        if (html == null) return 0;
        // チャットの画面はコマンドを走らせた後に閉じるので、開くのは次の仕事にする
        Minecraft.getInstance().tell(() -> {
            ClientSession session = EnderFrameClientAPI.get()
                    .open(Ui.html(html).size(BlocksApp.WIDTH, BlocksApp.HEIGHT).session(SESSION));
            session.post(() -> BlocksApp.wire(session.document().getDefaultView()));
        });
        return 1;
    }

    private static int blocksOnSurface(CommandContext<CommandSourceStack> c) {
        Minecraft mc = Minecraft.getInstance();
        WebScreenBlockEntity master = lookedAtScreen(mc);
        if (master == null) {
            c.getSource().sendFailure(Component.literal("ディスプレイブロックの面を照準で見てから打つ"));
            return 0;
        }
        if (master instanceof EnderScreenBlockEntity t && t.getDatapackUiId() != null) {
            c.getSource().sendFailure(Component.literal("この面にはサイト（" + t.getDatapackUiId() + "）が割り当ててある。サーバーの頁で上書きされるので、サイトの無い面で試す"));
            return 0;
        }
        String html = readPage(c);
        if (html == null) return 0;
        String id = master.getSessionId();
        SessionContext session = ClientWebManager.getOrCreateSession(id);
        session.post(() -> { // 文書を読むのはセッションの論理のスレッド
            session.loadLocalHtml(html, BlocksApp.WIDTH, BlocksApp.HEIGHT);
            session.sync().setServerManaged(false);
        });
        // 読み込みはビューの列に積まれて後で文書が替わるので、つなぐのは次の仕事（同じ仕事でつなぐと前の文書を見る）
        session.post(() -> BlocksApp.wire(session.dom().getDefaultView()));
        c.getSource().sendSuccess(() -> Component.literal("面（" + master.getScreenWidth() + "×" + master.getScreenHeight()
                + " ブロック）にブロックの見本を読み込んだ。照準で当てて押したまま視点を動かすとドラッグになる"), false);
        return 1;
    }

    /** 照準の先のブロックが面なら、その面の親（左下の master）。 */
    private static WebScreenBlockEntity lookedAtScreen(Minecraft mc) {
        if (mc.level == null || !(mc.hitResult instanceof BlockHitResult bhr) || bhr.getType() != HitResult.Type.BLOCK) return null;
        if (!(mc.level.getBlockEntity(bhr.getBlockPos()) instanceof WebScreenBlockEntity part)) return null;
        BlockEntity m = mc.level.getBlockEntity(part.getScreenMasterPos());
        return m instanceof WebScreenBlockEntity screen && screen.isMaster() ? screen : null;
    }

    private static String readPage(CommandContext<CommandSourceStack> c) {
        Path page = findUp(BlocksApp.PAGE);
        if (page == null) {
            c.getSource().sendFailure(Component.literal("見本の頁が見つからない: " + BlocksApp.PAGE));
            return null;
        }
        try {
            return Files.readString(page, StandardCharsets.UTF_8);
        } catch (IOException e) {
            c.getSource().sendFailure(Component.literal("見本の頁を読めない: " + e.getMessage()));
            return null;
        }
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
