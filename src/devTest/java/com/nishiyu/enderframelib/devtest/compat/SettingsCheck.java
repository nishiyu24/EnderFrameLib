package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.showHud;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.average;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.near;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.pixel;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;
import static com.nishiyu.enderframelib.devtest.compat.ScreensCheck.cleared;
import static com.nishiyu.enderframelib.devtest.compat.ScreensCheck.density;
import static com.nishiyu.enderframelib.devtest.compat.ScreensCheck.place;
import static com.nishiyu.enderframelib.devtest.compat.ScreensCheck.rates;
import static com.nishiyu.enderframelib.devtest.compat.ScreensCheck.shown;

import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.ClientFrameClock;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import com.nishiyu.enderframelib.config.ServerSettings;
import com.nishiyu.enderframelib.config.WorldRepaints;
import com.nishiyu.enderframelib.config.WorldSharpness;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.sounds.SoundSource;
import org.lwjgl.openal.AL10;

/** プレイヤーの設定（EF5-2）とサーバーの設定（EF6-3）が効くことの実機の確認（{@code -Dcompat.check=settings}）: どれも、ページを開いたまま変える。 */
final class SettingsCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final EnderFrameBuiltInConfig CONFIG = EnderFrameBuiltInConfig.CURRENT;
    private static final String MOVING = ScreensCheck.MOVING, STILL = "enderframelib:devtest_perf_still", SWATCHES = "enderframelib:devtest_swatches";
    private static final int[] GREEN = {0, 192, 0};

    private SettingsCheck() {}

    static void run() {
        command("tp @a 0.5 -60 0.5 0 0", "kill @e[type=!player]");
        hud();
        boards();
        doing(() -> showHud(false));
        repaints();
        sharpness();
        distance();
        volume();
        doing(() -> showHud(true));
        server();
        command("tp @a 0.5 -60 0.5 0 0");
    }

    private static void hud() {
        KeyMapping key = on(() -> Arrays.stream(MC.options.keyMappings).filter(k -> k.getName().equals("key.enderframelib.toggle_hud")).findFirst().orElseThrow());
        say(key.isUnbound(), "HUD のキーは、初めは割り当てていない（%s）", key.getTranslatedKeyMessage().getString());
        ClientSession page = on(() -> EnderFrameClientAPI.get().hud(Ui.html("<div style='position:absolute;left:100px;top:200px;width:80px;height:60px;background:rgb(0,192,0)'></div>").session("settings_hud")));
        until(() -> on(() -> session("settings_hud") != null && session("settings_hud").stats().repaints() > 0), 10_000);
        doing(() -> {
            key.setKey(InputConstants.Type.KEYSYM.getOrCreate(InputConstants.KEY_H));
            KeyMapping.resetMapping();
        });
        frames(5);
        hud("初めは", true);
        doing(() -> CompatCheck.key(InputConstants.KEY_H));
        sleep(200);
        hud("キーを押すと", false);
        shot("settings-hud-hidden");
        say(file("enderframelib.json").contains("\"showHud\": false"), "隠したことを設定ファイルに書く");
        sleep(1500);
        say(on(() -> !session("settings_hud").stats().shown(ClientFrameClock.now()) && !session("settings_hud").view().isClosed()), "隠したページは、閉じずに待つ");
        doing(() -> CompatCheck.key(InputConstants.KEY_H));
        sleep(200);
        hud("もう一度押すと", true);
        shot("settings-hud-shown");
        say(file("enderframelib.json").contains("\"showHud\": true"), "出したことを設定ファイルに書く");
        doing(() -> {
            key.setKey(InputConstants.UNKNOWN);
            KeyMapping.resetMapping();
            page.close();
        });
    }

    private static String file(String name) {
        try {
            return Files.readString(Path.of("config", name));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** 遊んでいる間に、運営がサーバーの設定ファイルを書き換えて保存する。 */
    private static void server() {
        String name = "enderframelib-server.toml", before = file(name);
        ServerSettings was = ServerSettings.now();
        var commands = on(() -> MC.getConnection().getCommands());
        try {
            write(name, before.replaceAll("reach = \\d+", "reach = 500").replaceAll("permissionLevel = \\d+", "permissionLevel = 3"));
            say(until(() -> ServerSettings.now().permissionLevel() == 3 && ServerSettings.now().reach() == 64, 10_000), "サーバーの設定は、保存すると効く（%s）", ServerSettings.now());
            say(until(() -> file(name).contains("reach = 64"), 5000), "範囲の外の値は、端の値に直して書き戻す");
            say(until(() -> on(() -> MC.getConnection().getCommands()) != commands, 5000), "使えるコマンドを、クライアントへ送り直す");
        } finally {
            write(name, before);
        }
        say(until(() -> ServerSettings.now().equals(was), 10_000), "戻すと、元の値になる（%s）", ServerSettings.now());
    }

    private static void write(String name, String text) {
        try {
            Files.writeString(Path.of("config", name), text);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void hud(String when, boolean visible) {
        doing(() -> {
            try (NativeImage img = Picture.take()) {
                int[] got = average(img, 140, 230);
                say(near(got, GREEN, 6) == visible, "%s、HUD が%s（%s）", when, visible ? "出ている" : "隠れる", Arrays.toString(got));
            }
        });
    }

    /** 追跡表示の数の上限。 */
    private static void boards() {
        for (int i = 0; i < 8; i++) command("summon pig %s -60 %d {NoAI:1b,Silent:1b}".formatted(-3.5 + i, 8 + i));
        ClientSession page = on(() -> EnderFrameClientAPI.get().hud(Ui.html("<div data-tracker data-tracker-type='animal' data-tracker-radius='32' style='display:none'>{{name}}</div>").session("settings_boards")));
        say(until(() -> on(WebHudRenderer::trackerBoards) == 8, 10_000), "8 体に板が出る（%d 枚）", on(WebHudRenderer::trackerBoards));
        CONFIG.trackerLimit = 4;
        say(until(() -> on(WebHudRenderer::trackerBoards) == 4, 3000), "上限を 4 にすると、4 枚になる（%d 枚）", on(WebHudRenderer::trackerBoards));
        CONFIG.trackerLimit = 64;
        say(until(() -> on(WebHudRenderer::trackerBoards) == 8, 3000), "戻すと、また 8 枚になる（%d 枚）", on(WebHudRenderer::trackerBoards));
        doing(page::close);
        command("kill @e[type=!player]");
    }

    /** 1 秒の描き直しの回数。 */
    private static void repaints() {
        place(1, -60, 5, MOVING, "1152 768", "settings_moving");
        shown(1);
        double auto = rate(WorldRepaints.AUTO), five = rate(WorldRepaints.FPS_5), sixty = rate(WorldRepaints.FPS_60);
        CONFIG.worldRepaints = WorldRepaints.AUTO;
        int fps = on(MC::getFps);
        say(five > 3.5 && five < 6, "5 にすると、約 5 回/秒（%.1f）", five);
        say(auto > 24 && auto < 34, "自動は、約 30 回/秒（%.1f）", auto);
        say(sixty > 1.5 * auto, "60 にすると、自動より多い（%.1f。%d fps）", sixty, fps);
        cleared();
    }

    private static double rate(WorldRepaints setting) {
        CONFIG.worldRepaints = setting;
        sleep(300);
        return rates(2000).get("settings_moving");
    }

    private static void sharpness() {
        CONFIG.worldSharpness = WorldSharpness.ONE;
        place(1, -60, 12, STILL, "1152 768", "settings_dense");
        place(5, -60, 12, SWATCHES, "96 64", "settings_plain"); // 自動なら 2 倍で作るページ（screens のスクリプト）
        shown(2);
        command("tp @a 0.5 -60 11.2 0 0");
        sleep(1500);
        say(density("settings_dense") == 1f && density("settings_plain") == 1f, "1 倍にすると、寄っても 1 倍のまま（%.1f 倍と %.1f 倍）", density("settings_dense"), density("settings_plain"));
        command("tp @a 0.5 -60 0.5 0 0");
        CONFIG.worldSharpness = WorldSharpness.TWO;
        say(until(() -> density("settings_dense") == 2f && density("settings_plain") == 2f, 3000), "2 倍にすると、開いているページも離れたまま 2 倍になる（%.1f 倍と %.1f 倍）",
                density("settings_dense"), density("settings_plain"));
        CONFIG.worldSharpness = WorldSharpness.AUTO;
        cleared();
    }

    /** 設定の距離より遠い画面は、ページを頼まず、消えている。近いホログラムは残る。 */
    private static void distance() {
        CONFIG.worldDistance = 32;
        place(1, -60, 48, MOVING, "1152 768", "settings_far");
        sleep(2000);
        say(on(() -> session("settings_far")) == null, "遠い画面のページを開かない");
        say(on(SettingsCheck::blank), "遠い画面は、消えている");
        shot("settings-far-hidden");
        CONFIG.worldDistance = 64;
        say(until(() -> on(() -> session("settings_far") != null && session("settings_far").stats().repaints() > 0), 10_000) && until(() -> !on(SettingsCheck::blank), 3000), "距離を戻すと、ページが映る");
        shot("settings-far-shown");
        CONFIG.worldDistance = 32;
        sleep(500);
        say(rates(1500).getOrDefault("settings_far", 0.0) == 0, "また縮めると、開いたページも描かない");
        CONFIG.worldDistance = 64;
        cleared();

        command("ef hologram spawn settings_near 0.5 -58.5 8.0 " + MOVING + " 1.5 1 north", "ef hologram spawn settings_away 0.5 -56.5 24.0 " + MOVING + " 3 2 north");
        shown(2);
        CONFIG.worldDistance = 16;
        sleep(500);
        var r = rates(1500);
        say(r.get("holo_settings_near") > 10 && r.get("holo_settings_away") == 0, "近いホログラムだけが動く（%.1f 回/秒と %.1f 回/秒）", r.get("holo_settings_near"), r.get("holo_settings_away"));
        CONFIG.worldDistance = 64;
        command("ef hologram remove settings_near", "ef hologram remove settings_away");
        until(() -> on(() -> ClientWebManager.sessions().isEmpty()), 10_000);
    }

    /** 動画の音の大きさ。OpenAL の音源に入った値を読む（この起動は、主音量が 0 なので聞こえない）。 */
    private static void volume() {
        var records = MC.options.getSoundSourceOptionInstance(SoundSource.RECORDS);
        double was = on(records::get);
        doing(() -> records.set(1.0));
        place(1, -60, 3, SWATCHES, "96 64", "settings_video");
        shown(1);
        doing(() -> {
            SessionContext s = session("settings_video");
            s.onLogic(() -> s.dom().getBody().setInnerHTML("<video src='enderframelib:media/h264_aac.mp4' autoplay loop style='width:96px;height:64px'></video>"));
        });
        boolean heard = until(() -> gain() > 0, 10_000);
        float full = gain();
        CONFIG.mediaVolume = 50;
        float half = settled(() -> Math.abs(gain() - full / 2) < 0.01f);
        doing(() -> records.set(0.5));
        float quarter = settled(() -> Math.abs(gain() - full / 4) < 0.01f);
        CONFIG.mediaVolume = 0;
        float none = settled(() -> gain() == 0);
        CONFIG.mediaVolume = 100;
        CONFIG.worldRepaints = WorldRepaints.FPS_5;
        sleep(1000);
        boolean playing = true;
        for (int i = 0; i < 100; i++, sleep(20)) playing &= on(() -> source() >= 0); // 緩衝が空になると、音源が止まる
        CONFIG.worldRepaints = WorldRepaints.AUTO;
        say(heard, "動画の音が鳴る（大きさ %.3f）", full);
        say(Math.abs(half - full / 2) < 0.01f, "設定で半分になる（%.3f）", half);
        say(Math.abs(quarter - full / 4) < 0.01f, "ジュークボックスの音量も掛かる（%.3f）", quarter);
        say(none == 0, "0 にすると消える（%.3f）", none);
        say(playing, "描き直しを 5 回/秒にしても、音が途切れない");
        int before = on(SettingsCheck::source);
        doing(() -> MC.getSoundManager().reload()); // F3+T の後と、出力先が替わったときに、Minecraft がすること
        say(until(() -> gain() > 0, 5000), "Minecraft が音の装置を開き直しても、動画の音が戻る（音源 %d → %d）", before, on(SettingsCheck::source));
        doing(() -> records.set(was));
        cleared();
    }

    private static float settled(java.util.function.BooleanSupplier done) {
        until(done, 2000);
        return gain();
    }

    private static float gain() {
        return on(() -> source() < 0 ? 0f : AL10.alGetSourcef(source(), AL10.AL_GAIN));
    }

    /** 鳴っているページの動画の音源（無ければ -1）。Minecraft の音源は、距離で弱める割合が 1、ページは 2。 */
    private static int source() {
        for (int s = 1; s < 2048; s++) {
            if (AL10.alIsSource(s) && AL10.alGetSourcef(s, AL10.AL_ROLLOFF_FACTOR) == 2f && AL10.alGetSourcei(s, AL10.AL_SOURCE_STATE) == AL10.AL_PLAYING) return s;
        }
        return -1;
    }

    private static SessionContext session(String id) { return ClientWebManager.getSession(id); }

    /** 遠い画面の面が、どこも同じ暗い色か（ページの中身が無い）。26 の Minecraft は遠いブロックに薄い霧をかけるので、色は決め打ちしない。 */
    private static boolean blank() {
        try (NativeImage img = Picture.take()) {
            int[] first = pixel(img, 0.5, -59, 48);
            for (double x = -0.5; x <= 1.5; x += 0.25) {
                if (!near(pixel(img, x, -59, 48), first, 4)) return false;
            }
            return first[0] + first[1] + first[2] < 90;
        }
    }
}
