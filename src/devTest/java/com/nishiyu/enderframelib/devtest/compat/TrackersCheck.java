package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.showHud;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.pixel;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import com.mojang.blaze3d.platform.NativeImage;
import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.ClientViews;
import com.nishiyu.enderframelib.client.renderer.WebHudRenderer;
import java.util.Arrays;
import net.minecraft.client.Minecraft;

/** 追跡表示の実機の確認（{@code -Dcompat.check=trackers}。EF3-3）: 板の場所・色・重なり・サーバーの値・出入り。 */
final class TrackersCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final double FLOOR = -60, PIG = 0.9, ABOVE = 0.5, HALF = 0.2;
    /** 体力が半分より多ければ緑、少なければ赤、子どもなら青（サーバーだけが知る値）。外側の余白は透けている。 */
    static final String PAGE = """
            <style>.tag{padding:0 20px;color:#fff;font:10px sans-serif} .tag div{width:100px;height:50px} p{margin:0}</style>
            <div data-tracker data-tracker-type="animal" data-tracker-radius="32" data-tracker-y-offset="0.5" data-tracker-require-nbt="Age" style="display:none"><div class="tag">
            <div data-show="nbt.Age < 0" style="background:rgb(0,0,192)">{{name}}</div>
            <div data-show="nbt.Age >= 0" style="background:rgb(0,0,0)"><div data-show="hp > 5" style="background:rgb(0,192,0)">{{name}} {{hp}}/{{max_hp}}</div>
            <div data-show="hp <= 5" style="background:rgb(192,0,0)">{{name}} {{hp}}/{{max_hp}}<p data-list="{{active_effects}}"><template><b>{{id}} {{duration}} </b></template></p></div></div>
            </div></div>""";
    private static final int[] RED = {192, 0, 0}, GREEN = {0, 192, 0}, BLUE = {0, 0, 192};

    private TrackersCheck() {}

    static void run() {
        command("tp @a 0.5 -60 0.5 0 0", "kill @e[type=!player]");
        pig("left", -1.5, 6, 0);
        pig("right", 2.5, 6, 0);
        pig("far", -0.7, 12, 0);
        pig("behind", 0.5, -6, 0);
        doing(() -> showHud(true));
        int views = on(() -> ClientViews.live().size());
        ClientSession page = on(() -> EnderFrameClientAPI.get().hud(Ui.html(PAGE).session("tracker_check")));
        say(until(() -> boards() == 3, 10_000), "目の前の 3 体に板が出て、後ろの 1 体には出ない（%d 枚）", boards());
        sleep(500);
        picture("trackers");
        seen("左の豚", -1.5, 6, GREEN);
        seen("右の豚", 2.5, 6, GREEN);
        seen("遠い豚", -0.7, 12, GREEN);
        say(on(() -> ClientViews.live().size()) == views + 2, "何体いても、増えるビューはページと板の 2 つ（%d → %d）", views, on(() -> ClientViews.live().size()));

        command("data merge entity @e[tag=left,limit=1] {Health:3f}", "effect give @e[tag=left] minecraft:poison 100 0 true");
        command("data merge entity @e[tag=right,limit=1] {Age:-24000}");
        sleep(1000);
        picture("trackers-changed");
        seen("体力の減った豚", -1.5, 6, RED);
        seen("サーバーの値が変わった豚", 2.5, 6, 0.45, BLUE);
        seen("変わらない豚", -0.7, 12, GREEN);

        pig("front", 0.1, 4, 0); // 遠い豚の板と画面の上で重なる
        until(() -> boards() == 4, 5000);
        sleep(500);
        picture("trackers-overlap");
        seen("手前の豚", 0.1, 4, GREEN);

        command("kill @e[tag=left]");
        say(until(() -> boards() == 3, 5000), "いなくなった豚の板は消える（%d 枚）", boards());
        command("tp @a 0.5 -60 0.5 180 0");
        say(until(() -> boards() == 4, 5000), "振り向くと、後ろの豚にも板が出る（%d 枚）", boards());
        command("tp @a 0.5 -60 0.5 0 0");
        doing(page::close);
        say(until(() -> boards() == 0 && on(() -> ClientViews.live().size()) == views, 15_000), "ページを閉じると、板もビューも残らない（板 %d 枚）", boards());
        command("kill @e[type=!player]");
    }

    /** チャットの字は板の上に重なる。 */
    static void picture(String name) {
        doing(() -> MC.gui.getChat().clearMessages(false));
        frames(2);
        shot(name);
    }

    static int boards() {
        return on(WebHudRenderer::trackerBoards);
    }

    private static void pig(String tag, double x, double z, int age) {
        command("summon pig %s -60 %s {NoAI:1b,Silent:1b,Age:%d,Tags:[\"%s\"]}".formatted(x, z, age, tag));
    }

    static void seen(String what, double x, double z, int[] want) {
        seen(what, x, z, PIG, want);
    }

    private static void seen(String what, double x, double z, double height, int[] want) {
        frames(2);
        doing(() -> {
            try (NativeImage img = Picture.take()) {
                int[] got = pixel(img, x + 0.25, FLOOR + height + ABOVE + HALF, z); // 字の無い、板の左寄り
                say(CompatCheck.near(got, want, 6), "%sの頭の上の色（%s）", what, Arrays.toString(got));
            }
        });
    }
}
