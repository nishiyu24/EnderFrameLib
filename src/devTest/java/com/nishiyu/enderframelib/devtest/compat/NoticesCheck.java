package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.average;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.near;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.mojang.blaze3d.platform.InputConstants;
import com.nishiyu.enderframelib.devtools.game.OsInput;
import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import com.mojang.blaze3d.platform.NativeImage;
import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameAPI;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.gui.EnderConfigScreen;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.sun.net.httpserver.HttpServer;
import io.github.bulixengine.web.DOMRect;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * ページの画像が出ない理由の知らせと、設定の画面での許し方の実機の確認（{@code -Dcompat.check=notices}。EF5-3）。画像はこの機械の中の HTTP から取る。
 */
final class NoticesCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final EnderFrameBuiltInConfig CONFIG = EnderFrameBuiltInConfig.CURRENT;
    private static final int[] GREEN = {0, 192, 0};

    private NoticesCheck() {}

    static void run() throws IOException {
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        BufferedImage green = new BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < 64; i++) green.setRGB(i % 8, i / 8, 0x00C000);
        javax.imageio.ImageIO.write(green, "png", png);
        AtomicInteger asked = new AtomicInteger();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            asked.incrementAndGet();
            ex.sendResponseHeaders(200, png.size());
            ex.getResponseBody().write(png.toByteArray());
            ex.close();
        });
        server.start();
        try {
            images("http://127.0.0.1:" + server.getAddress().getPort() + "/pic.png", asked);
            template();
            ownProgram();
        } finally {
            server.stop(0);
        }
    }

    private static void images(String url, AtomicInteger asked) {
        CONFIG.blockPrivateNetworkAccess = false; // この機械の中から取る
        ClientSession page = on(() -> EnderFrameClientAPI.get().hud(Ui.html("<img src='" + url + "' style='position:absolute;left:100px;top:200px;width:80px;height:60px'>"
                + "<img src='https://pictures.example/a.png'><img src='https://pictures.example/b.png'>").session("notices_hud")));
        say(until(() -> toast("site"), 6000), "止めた画像を、右上に知らせる（%s）", on(NoticesCheck::toasts));
        sleep(800); // 滑り込むまで
        shot("notices-toast");
        say(asked.get() == 0, "許すまでは、取りに行かない（%d 回）", asked.get());
        seen("許すまでは、映らない", false);

        // 知らせを待っているページがもう 1 つあっても、設定の画面の上には出さない
        ClientSession other = on(() -> EnderFrameClientAPI.get().hud(Ui.html("<img src='https://waiting.example/a.png'>").session("notices_other")));
        until(() -> ClientWebManager.getSession("notices_other").stats().repaints() > 0, 5000);
        MC.execute(() -> MC.player.connection.sendCommand("ef settings"));
        if (!until(() -> MC.screen instanceof EnderConfigScreen, 5000)) {
            say(false, "/ef settings で設定の画面が開かない");
            return;
        }
        until(() -> rect("blocked_media") != null, 5000);
        frames(120);
        say(!toast("site"), "設定の画面を開くと、知らせが引っ込む");
        shot("notices-settings");
        click("allow_127.0.0.1");
        say(until(() -> Component.translatable("enderframelib.blocked.allowed").getString().equals(text("allow_127.0.0.1")), 3000), "押すと、許す印に替わる（%s）", text("allow_127.0.0.1"));
        say(!CONFIG.enableExternalWebMedia && asked.get() == 0, "保存するまでは、許さない");
        shot("notices-allowed");
        doing(() -> {
            SessionContext s = settings();
            s.onLogic(() -> ((io.github.bulixengine.web.HTMLElement) s.dom().querySelector("[onclick='save_config'], .cfg-footer button[type=submit]")).click());
        });
        say(until(() -> MC.screen == null, 5000), "保存すると閉じる");
        say(CONFIG.enableExternalWebMedia && CONFIG.allowedMediaDomains.equals("127.0.0.1"), "選んだサイトだけを許す（%s）", CONFIG.allowedMediaDomains);
        until(() -> asked.get() > 0, 5000);
        sleep(500);
        seen("開いたままのページに、画像が映る", true);
        shot("notices-shown");
        say(asked.get() == 1, "取りに行くのは 1 度（%d 回）", asked.get());
        doing(page::close);
        doing(other::close);
    }

    /** サーバーが指したテンプレートが、クライアントに無い。 */
    private static void template() {
        PagesCheck.server(p -> EnderFrameAPI.get().open(p, Ui.template("notices:no_such_page").instance("notices:missing")));
        say(until(() -> toast("template"), 30_000), "無いテンプレートを知らせる（%s）", on(NoticesCheck::toasts));
        sleep(800);
        shot("notices-template");
    }

    /** 文書に書いた場所に手で置いた yt-dlp を、取り直さずに使う（EF5-4）。動画の URL を出さない小さなプログラムを置き、失敗の知らせまでを見る。 */
    private static void ownProgram() throws IOException {
        Path folder = MC.gameDirectory.toPath().resolve("enderframelib"), mine = folder.resolve("yt-dlp.exe");
        Files.createDirectories(folder);
        Files.copy(Path.of(System.getenv("SystemRoot"), "System32", "where.exe"), mine, StandardCopyOption.REPLACE_EXISTING);
        long size = Files.size(mine);
        CONFIG.enableExternalWebMedia = CONFIG.allowYtDlp = true;
        CONFIG.allowedMediaDomains = "youtube.com,googlevideo.com";
        doing(EnderConfigManager.getConfig("enderframelib")::notifyListeners);
        ClientSession page = on(() -> EnderFrameClientAPI.get().hud(Ui.html("<video autoplay src='https://www.youtube.com/watch?v=notices' style='width:80px;height:60px'></video>").session("notices_video")));
        say(until(() -> toast("youtube_failed"), 30_000), "手で置いた yt-dlp を走らせ、失敗を知らせる（%s）", on(NoticesCheck::toasts));
        try (Stream<Path> files = Files.list(folder)) {
            List<String> names = files.map(f -> f.getFileName().toString()).filter(n -> n.startsWith("yt-dlp") || n.equals("enderframelib")).toList();
            say(names.equals(List.of("yt-dlp.exe")) && Files.size(mine) == size, "手で置いたファイルは変わらず、ほかに何も置かない（%s）", names);
        }
        doing(page::close);
        CONFIG.enableExternalWebMedia = CONFIG.allowYtDlp = false; // 消した後に、本物を取りに行かせない
        doing(EnderConfigManager.getConfig("enderframelib")::notifyListeners);
        Files.delete(mine);
    }

    private static SessionContext settings() { return ClientWebManager.getSession("ender_config_enderframelib"); }

    private static String text(String id) {
        SessionContext s = settings();
        return on(() -> s.answer(() -> s.element(id) == null ? "" : s.element(id).getTextContent(), () -> ""));
    }

    private static DOMRect rect(String id) {
        SessionContext s = settings();
        return s == null ? null : on(() -> s.answer(() -> s.element(id) == null ? null : s.element(id).getBoundingClientRect(), () -> null));
    }

    /** 要素の真ん中を、マウスで押す。 */
    private static void click(String id) {
        DOMRect r = rect(id);
        doing(() -> {
            SessionContext s = settings();
            double x = (r.getX() + r.getWidth() / 2) * MC.screen.width / s.width(), y = (r.getY() + r.getHeight() / 2) * MC.screen.height / s.height();
            OsInput.move(x, y);
            OsInput.mouse(InputConstants.MOUSE_BUTTON_LEFT, true);
            OsInput.mouse(InputConstants.MOUSE_BUTTON_LEFT, false);
        });
    }

    private static boolean toast(String kind) { return on(NoticesCheck::toasts).contains(Component.translatable("enderframelib.notice." + kind).getString()); }

    /** 知らせの題。1.21.1 と 26.1 は 1 つの文、26.2 からは幅で折った行の並び。 */
    private static String words(Object title) {
        if (title instanceof Component one) return one.getString();
        StringBuilder out = new StringBuilder();
        for (Object line : (List<?>) title) {
            ((FormattedCharSequence) line).accept((at, style, codePoint) -> {
                out.appendCodePoint(codePoint);
                return true;
            });
        }
        return out.toString();
    }

    /** 今出ている知らせの題。 */
    private static List<String> toasts() {
        try {
            var visible = ToastComponent.class.getDeclaredField("visible");
            var title = SystemToast.class.getDeclaredField("title");
            visible.setAccessible(true);
            title.setAccessible(true);
            List<String> out = new ArrayList<>();
            for (Object at : (List<?>) visible.get(MC.getToasts())) {
                var toast = at.getClass().getDeclaredField("toast");
                toast.setAccessible(true);
                if (toast.get(at) instanceof SystemToast t) out.add(words(title.get(t)));
            }
            return out;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void seen(String what, boolean shown) {
        doing(() -> {
            try (NativeImage img = Picture.take()) {
                int[] got = average(img, 140, 230);
                say(near(got, GREEN, 6) == shown, "%s（%s）", what, Arrays.toString(got));
            }
        });
    }
}
