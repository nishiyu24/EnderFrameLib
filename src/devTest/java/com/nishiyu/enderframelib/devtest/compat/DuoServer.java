package com.nishiyu.enderframelib.devtest.compat;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.server.EnderFrameCommands;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import javax.imageio.ImageIO;

/** 2 人でつなぐ確認（{@link DuoCheck}）の、サーバーの側の命令 {@code /efdev duo …}（開発の起動だけ）。 */
@EventBusSubscriber(modid = EnderFrameLib.MODID)
final class DuoServer {
    /** 全員で分け合うページと、ワールドの画面と、大きいページの ID。 */
    static final String PAGE = "duo_page", WALL = "duo_wall", BIG = "duo_big";
    static final String UI = EnderFrameLib.MODID + ":devtest_duo";

    private DuoServer() {}

    @SubscribeEvent
    static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("efdev").then(Commands.literal("duo").requires(EnderFrameCommands::canUseCommand)
                .then(Commands.literal("page").executes(ctx -> each(ctx.getSource(), p -> pressable(EnderFrameAPI.get().open(p, Ui.datapack(UI).session(PAGE))))))
                .then(Commands.literal("wire").executes(ctx -> each(ctx.getSource(), p -> pressable(EnderFrameAPI.get().findState(WALL)))))
                .then(Commands.literal("viewers").executes(ctx -> {
                    UIState page = EnderFrameAPI.get().findState(PAGE);
                    EnderFrameAPI.get().findState(WALL).set("viewers", page == null ? 0 : page.viewers().size());
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("pictures").executes(ctx -> {
                    picture("logo.png", 64, 64, false);
                    picture("photo.png", 1000, 500, true);
                    picture("huge.png", 1200, 1000, true);
                    write("pictures.html", PICTURES.getBytes(StandardCharsets.UTF_8));
                    return each(ctx.getSource(), p -> pressable(EnderFrameAPI.get().open(p, Ui.datapack("pages:duo/pictures").session("duo_pictures"))));
                }).then(Commands.literal("change").executes(ctx -> {
                    picture("logo.png", 32, 32, false);
                    return Command.SINGLE_SUCCESS;
                })))
                .then(Commands.literal("big").then(Commands.argument("css_kb", IntegerArgumentType.integer(0, 4000)).then(Commands.argument("elements", IntegerArgumentType.integer(1, 100_000))
                        .executes(ctx -> {
                            String page = big(IntegerArgumentType.getInteger(ctx, "css_kb"), IntegerArgumentType.getInteger(ctx, "elements"));
                            return each(ctx.getSource(), p -> EnderFrameAPI.get().open(p, Ui.html(page).session(BIG)));
                        }))))));
    }

    /** サーバーのフォルダーに置くページ。相対の名前・名前空間つき・データパックの画像と、渡せない画像を使う。 */
    private static final String PICTURES = "<body style='margin:0;padding:8px;background:#203040;color:#fff'><button id=n onclick='server:press'>{{n}}</button> <b id=who>{{who}}</b><br>"
            + "<img id=logo src='logo.png'> <img id=pack src='enderframelib:devtest_picture.png'> <img id=huge src='huge.png'> <img id=none src='none.png'><br>"
            + "<img id=photo src='pages:duo/photo.png' style='width:300px'></body>";

    /** 画像をサーバーのフォルダーへ置く。{@code noisy} なら、圧縮の効かない写真（1 画素 3 バイト）。 */
    private static void picture(String name, int width, int height, boolean noisy) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Random random = new Random(width);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setRGB(x, y, noisy ? random.nextInt() : 0xC00000);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", png);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        write(name, png.toByteArray());
    }

    private static void write(String name, byte[] bytes) {
        try {
            Files.write(Files.createDirectories(Path.of("enderframelib/pages/duo")).resolve(name), bytes);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** サーバーの起動先に {@code stop} というファイルが置かれたら止まる（起こしたスクリプトが、2 人が終わってから置く）。 */
    @SubscribeEvent
    static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.isDedicatedServer() && server.getTickCount() % 20 == 0 && Files.exists(Path.of("stop"))) server.halt(false);
    }

    private static int each(CommandSourceStack source, Consumer<ServerPlayer> task) {
        List<ServerPlayer> all = source.getServer().getPlayerList().getPlayers();
        all.forEach(task);
        return all.size();
    }

    private static void pressable(UIState state) {
        if (state.get("n") == null) state.set("n", 0);
        state.onAction("press", (by, data) -> state.set("n", state.getInt("n", 0) + 1).set("who", by.getScoreboardName()));
    }

    /** CSS が {@code kb} キロバイト、要素が {@code elements} 個のページ。最後の要素の ID は last。 */
    private static String big(int kb, int elements) {
        StringBuilder out = new StringBuilder("<style>body{font-size:4px}");
        for (int i = 0, end = out.length() + kb * 1000; out.length() < end; i++) out.append(".unused-").append(i).append("{color:#123456;margin:0 1px 2px 3px}\n");
        out.append("</style>");
        for (int i = 1; i < elements; i++) out.append("<i>").append(i).append("</i> ");
        return out.append("<b id='last'>").append(elements).append("</b>").toString();
    }
}
