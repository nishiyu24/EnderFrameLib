package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.frames;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.note;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.shot;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.showHud;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.math.Axis;
import com.nishiyu.enderframelib.api.Hologram;
import com.nishiyu.enderframelib.api.client.Surfaces;
import com.nishiyu.enderframelib.api.state.EntityPose;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.devtest.compat.mc.Picture;
import com.nishiyu.enderframelib.devtools.game.OsInput;
import com.nishiyu.enderframelib.server.Holograms;
import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.MouseEvent;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * 傾けたホログラム・エンティティに付いて動くホログラム・向きを決めた {@code <mc-entity>} の実機の確認（{@code -Dcompat.check=tilt}。EF14-2）: 本物の入力で押した所に
 * ページが印を付け、印が照準の真ん中に描かれることを画素で見る。付いて動くものは、絵の中の場所を測る。エンティティは、描き直しの回数と、画像（人が見る）。
 */
final class TiltCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final String PAGE = "enderframelib:devtest_input", TAG = "tilt_tag", MOBS = "tilt_mobs";
    private static final float WIDE = 1.5f, HIGH = 1f;
    /** 押す点（CSS px）: ボタンと、何も無い所 2 つ。 */
    private static final int[][] POINTS = {{64, 64}, {320, 40}, {300, 220}};
    private static volatile double[] hit;

    private TiltCheck() {}

    static void run() {
        command("kill @e[type=!player]", "clear @a", "tp @a 0.5 -60 5.0 0 0");
        doing(() -> OsInput.grab(true));
        // 倒した動物は、消えるまで 1 秒ほど残り、前の台本の豚が照準の手前にいると、押下はそちらへ行く
        until(() -> on(() -> MC.level.getEntitiesOfClass(Entity.class, MC.player.getBoundingBox().inflate(16), e -> e != MC.player).isEmpty()), 5000);
        Map<String, Hologram> tilted = new LinkedHashMap<>();
        tilted.put("desk", Hologram.at("", new Vec3(0.5, -59.3, 6.6), WIDE, HIGH).withYaw(180).withTilt(-60, 0));
        tilted.put("ceiling", Hologram.at("", new Vec3(0.5, -56.7, 5.9), WIDE, HIGH).withYaw(180).withTilt(75, 0));
        tilted.put("board", Hologram.at("", new Vec3(0.5, -58.4, 7), WIDE, HIGH).withYaw(150).withTilt(-20, 30));
        tilted.put("billboard", Hologram.at("", new Vec3(0.5, -58.4, 7), WIDE, HIGH).withTilt(-25, -15).asBillboard());
        tilted.forEach(TiltCheck::pressed);
        followed();
        creatures();
        command("kill @e[type=!player]", "tp @a 0.5 -60 0.5 0 0");
        doing(() -> showHud(true));
    }

    // ------------------------------------------------------------------ 押した所と、描いた所

    private static void pressed(String name, Hologram shape) {
        String id = "tilt_" + name, page = Holograms.ownSession(id);
        Hologram holo = new Hologram(page, null, shape.center(), WIDE, HIGH, shape.yawDegrees(), shape.pitchDegrees(), shape.rollDegrees(), shape.billboard(), null, shape.maxDistance(), true);
        MinecraftServer server = MC.getSingleplayerServer();
        server.submit(() -> {
            Holograms.loadOwnPage(server, id, ResourceLocation.parse(PAGE), 384, 256);
            Holograms.spawn(server.overworld(), id, holo);
        }).join();
        aimAt(holo, new int[] {192, 128});
        if (!until(() -> painted(page), 10_000)) {
            say(false, "%s: ページが映らない", name);
            return;
        }
        doing(() -> session(page).onLogic(() -> session(page).view().window().getDocument().addEventListener("click", e -> mark(session(page), (MouseEvent) e))));
        sleep(200);
        for (int[] at : POINTS) {
            hit = null;
            aimAt(holo, at);
            InputCheck.click(InputConstants.MOUSE_BUTTON_LEFT);
            until(() -> hit != null, 1000);
            double[] got = hit;
            doing(() -> showHud(false));
            frames(5);
            int[] middle = on(() -> { try (NativeImage img = Picture.take()) { return CompatCheck.average(img, img.getWidth() / 2, img.getHeight() / 2); } });
            doing(() -> showHud(true));
            boolean there = got != null && Math.hypot(got[0] - at[0], got[1] - at[1]) < 1.5, drawn = middle[0] > 200 && middle[1] < 60 && middle[2] > 200;
            say(there && drawn, "%s: 狙った点 (%d, %d) がページに届き（%s）、そこに付けた印が照準の真ん中に見える（色 %d, %d, %d）", name, at[0], at[1],
                    got == null ? "届かない" : "%.1f, %.1f".formatted(got[0], got[1]), middle[0], middle[1], middle[2]);
        }
        shot("tilt-" + name);
        command("ef hologram remove " + id);
    }

    private static void mark(SessionContext s, MouseEvent e) {
        hit = new double[] {e.getClientX(), e.getClientY()};
        Element dot = s.view().window().getDocument().createElement("div");
        dot.setAttribute("style", "position:absolute;left:%.1fpx;top:%.1fpx;width:12px;height:12px;background:#ff00ff;pointer-events:none".formatted(e.getClientX() - 6, e.getClientY() - 6));
        s.view().window().getDocument().getBody().appendChild(dot);
    }

    /** ページの点 {@code px} へ照準を合わせる。見る人の方を向くものは、向くと面も動くので、落ち着くまで繰り返す。 */
    private static void aimAt(Hologram holo, int[] px) {
        for (int i = 0; i < (holo.billboard() ? 5 : 1); i++) InputCheck.aim(on(() -> point(holo, px)));
    }

    private static Vec3 point(Hologram holo, int[] px) {
        float yaw = holo.billboard() ? MC.player.getYRot() + 180 : holo.yawDegrees();
        Quaternionf turn = Axis.YP.rotationDegrees(-yaw).mul(Axis.XP.rotationDegrees(holo.pitchDegrees())).mul(Axis.ZP.rotationDegrees(-holo.rollDegrees()));
        return holo.center().add(new Vec3(turn.transform(new Vector3f((px[0] / 384f - 0.5f) * WIDE, (0.5f - px[1] / 256f) * HIGH, 0))));
    }

    // ------------------------------------------------------------------ 付いて動く

    private static void followed() {
        command("tp @a 0.5 -60 5.0 0 0", "summon minecraft:pig -1.5 -60 9.0 {NoAI:1b,Silent:1b}");
        if (!until(() -> on(() -> pig() != null), 5000)) {
            say(false, "豚が来ない");
            return;
        }
        doing(() -> {
            MC.player.setXRot(0);
            MC.player.xRotO = 0;
            MC.player.setYRot(0);
            MC.player.yRotO = 0;
            showHud(false);
            ClientWebManager.getOrCreateSession(TAG).loadLocalHtml("<body style='margin:0;background:#ff00ff'></body>", 128, 64);
            Surfaces.hologram(TAG, Hologram.at(TAG, new Vec3(0, 1.5, 0), 1f, 0.5f).following(pig()).asBillboard());
        });
        say(until(() -> painted(TAG), 5000), "付いて動くホログラムのページが映る");
        say(until(() -> CompatCheck.atFrameEnd(() -> { double[] o = offset(); return o != null && o[2] >= 127 && o[0] < 0.02; }), 3000), "止まっている豚の真上に、ホログラムがある");
        MinecraftServer server = MC.getSingleplayerServer();
        double worst = 0, moved = 0;
        int missing = 0;
        for (int i = 0; i < 40; i++) {
            double x = -1.5 + i * 0.1;
            server.submit(() -> server.overworld().getEntitiesOfClass(Pig.class, MC.player.getBoundingBox().inflate(16)).forEach(p -> p.setPos(x, -60, 9))).join();
            sleep(50);
            double[] off = CompatCheck.atFrameEnd(TiltCheck::offset);
            if (off == null) missing++;
            else worst = Math.max(worst, off[0]);
            if (off != null) moved = Math.max(moved, off[1]);
            if (i == 20) shot("tilt-follow");
        }
        say(missing == 0 && worst < 0.02 && moved > 1, // 1 画素は 0.008 ブロック
                "動く豚の上に、いつもホログラムがある（見えない %d 回、ずれ 最大 %.3f ブロック、豚は x=%.1f まで動いた）", missing, worst, moved);
        Entity pig = on(TiltCheck::pig);
        server.submit(() -> server.overworld().getEntitiesOfClass(Pig.class, MC.player.getBoundingBox().inflate(16)).forEach(Entity::discard)).join();
        until(() -> on(() -> MC.level.getEntity(pig.getId()) == null), 5000);
        frames(2);
        say(CompatCheck.atFrameEnd(TiltCheck::offset) == null, "豚がいなくなると、ホログラムも見えない");
        doing(() -> {
            Surfaces.removeHologram(TAG);
            ClientWebManager.clearSession(TAG);
            showHud(true);
        });
    }

    private static Pig pig() { return MC.level.getEntitiesOfClass(Pig.class, MC.player.getBoundingBox().inflate(16)).stream().findFirst().orElse(null); }

    /** 絵の中のホログラム（桃色）の真ん中と、豚の真上との、横のずれ（ブロック）と、豚の x、ホログラムの幅（画素）。見えなければ null。 */
    private static double[] offset() {
        try (NativeImage img = Picture.take()) {
            var eye = MC.gameRenderer.getMainCamera().getPosition();
            double perBlock = img.getHeight() / 2.0 / Math.tan(Math.toRadians(MC.options.fov().get() / 2.0)) / (9 - eye.z);
            int y = (int) (img.getHeight() / 2.0 + (eye.y + 60 - 1.5) * perBlock), n = 0;
            double sum = 0;
            for (int x = 0; x < img.getWidth(); x++) {
                int abgr = Picture.abgr(img, x, y);
                if ((abgr & 255) < 200 || (abgr >> 8 & 255) > 60 || (abgr >> 16 & 255) < 200) continue;
                n++;
                sum += x;
            }
            Pig pig = pig();
            if (n < 10) return null;
            double x = eye.x - (sum / n - img.getWidth() / 2.0) / perBlock;
            return pig == null ? new double[] {99, 99, n} : new double[] {Math.abs(x - pig.getPosition(MC.getTimer().getGameTimeDeltaPartialTick(true)).x), pig.getX(), n};
        }
    }

    // ------------------------------------------------------------------ エンティティの向き

    private static void creatures() {
        Map<String, EntityPose> poses = new LinkedHashMap<>();
        poses.put("front", EntityPose.facing(0));
        poses.put("right", EntityPose.facing(90));
        poses.put("left", EntityPose.facing(-90));
        poses.put("back", EntityPose.facing(180));
        poses.put("above", EntityPose.facing(0).withPitch(70));
        poses.put("below", EntityPose.facing(0).withPitch(-50));
        poses.put("big", EntityPose.facing(30).withScale(1.5f));
        poses.put("self", EntityPose.facing(20).asStill());
        StringBuilder html = new StringBuilder("<body style='margin:0;background:#223;color:#fff;font:14px sans-serif'><div style='display:grid;grid-template-columns:repeat(4,1fr)'>");
        poses.forEach((id, pose) -> html.append("<div style='text-align:center'><mc-entity id='").append(id).append("' style='width:150px;height:150px;border:1px solid #567'")
                .append(id.equals("self") ? "" : " entity='minecraft:villager'").append("></mc-entity><br>").append(id).append("</div>"));
        doing(() -> {
            MC.player.setXRot(0);
            MC.player.xRotO = 0;
            showHud(false);
            SessionContext s = ClientWebManager.getOrCreateSession(MOBS);
            s.loadLocalHtml(html.append("</div></body>").toString(), 640, 360);
            poses.forEach((id, pose) -> s.stateStore().entityPose(id, pose));
            Surfaces.hologram(MOBS, Hologram.at(MOBS, new Vec3(0.5, -58.4, 7), 3.2f, 1.8f).withYaw(180));
        });
        say(until(() -> painted(MOBS), 5000), "エンティティのページが映る");
        sleep(1000);
        shot("tilt-creatures");
        int still = repaints(() -> { });
        say(still == 0, "向きを決めて止めたエンティティ（自分も）のページは、2 秒の間 1 度も描き直さない（%d 回）", still);
        int once = repaints(() -> session(MOBS).stateStore().entityPose("front", EntityPose.facing(45)));
        say(once >= 1 && once <= 2, "1 体の向きを変えると、1 度だけ描き直す（%d 回）", once);
        int turning = repaints(() -> session(MOBS).stateStore().entityPose("front", null));
        say(turning > 30, "向きを外すと、また回る（2 秒に %d 回）", turning);
        note("止めたページ %d 回、回るページ %d 回（2 秒）", still, turning);
        doing(() -> {
            Surfaces.removeHologram(MOBS);
            ClientWebManager.clearSession(MOBS);
        });
    }

    /** {@code change} をしてから 2 秒の間に描き直した回数。 */
    private static int repaints(Runnable change) {
        long from = on(() -> {
            long before = session(MOBS).stats().repaints();
            change.run();
            return before;
        });
        sleep(2000);
        return (int) (on(() -> session(MOBS).stats().repaints()) - from);
    }

    private static SessionContext session(String id) { return ClientWebManager.getSession(id); }

    private static boolean painted(String id) { return on(() -> session(id) != null && session(id).stats().repaints() > 0); }
}
