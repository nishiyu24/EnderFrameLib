package com.nishiyu.enderframelib.devtest.compat;

import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.showHud;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.command;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.doing;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.on;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.say;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.sleep;
import static com.nishiyu.enderframelib.devtest.compat.CompatCheck.until;

import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.EnderFrameClientAPI;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.client.ClientViews;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import io.github.bulixengine.host.ResourceUsage;
import java.util.Arrays;
import net.minecraft.client.Minecraft;

/** ページの画素の量の上限の実機の確認（{@code -Dcompat.check=memory}。EF4-2・EF4-4）: 50 枚の画面を見て回る。 */
final class MemoryCheck {
    private static final Minecraft MC = Minecraft.getInstance();
    private static final int SCREENS = 50, APART = 8, LIMIT_MB = 128;
    private static final String EFFECTS = """
            <style>body{margin:0}div{position:absolute;left:40px;width:400px;height:200px;border-radius:20px}</style>
            <div style="top:0;left:0;width:640px;height:480px;border-radius:0;background:linear-gradient(red,blue)"></div>
            <div style="top:20px;background:rgba(255,255,255,.2);backdrop-filter:blur(10px)">blur</div>
            <div style="top:240px;background:#fa0;filter:drop-shadow(0 0 9px #000);will-change:transform">shadow</div>
            """;

    private MemoryCheck() {}

    static void run() {
        int was = EnderFrameBuiltInConfig.CURRENT.pageMemoryMb;
        doing(() -> showHud(false));
        try {
            trimmed();
            EnderFrameBuiltInConfig.CURRENT.pageMemoryMb = LIMIT_MB;
            tour();
        } finally {
            EnderFrameBuiltInConfig.CURRENT.pageMemoryMb = was;
            doing(() -> showHud(true));
        }
    }

    private static long megabytes() {
        ResourceUsage use = on(ClientViews::usage);
        return use.cpuBytes() + use.gpuBytes() >> 20;
    }

    private static SessionContext session(String id) { return ClientWebManager.getSession(id); }

    /** 効果の多い止まったページ: 上限を超えたら作業用の層を返し、絵も休み方も変わらない。上限の内なら返さない。 */
    private static void trimmed() {
        String id = "memory_effects";
        doing(() -> showHud(true));
        ClientSession page = on(() -> EnderFrameClientAPI.get().hud(Ui.html(EFFECTS).session(id)));
        say(until(() -> on(() -> session(id) != null && session(id).stats().repaints() > 0), 10_000), "効果の多い HUD が映る");
        sleep(6500);
        long full = work(id);
        int[] picture = on(() -> session(id).view().pixels().clone());
        sleep(6500);
        say(full > 16 << 20 && work(id) == full, "上限の内では、層を持ち続ける（%d MB）", full >> 20);
        EnderFrameBuiltInConfig.CURRENT.pageMemoryMb = 1;
        say(until(() -> work(id) == 0, 3000), "上限を超えると、止まったページが層を返す（残り %d MB）", work(id) >> 20);
        EnderFrameBuiltInConfig.CURRENT.pageMemoryMb = 4096;
        long logic = on(() -> session(id).stats().logicFrames());
        sleep(1000);
        long after = on(() -> session(id).stats().logicFrames()) - logic;
        say(after == 0 && work(id) == 0, "返した後も、止まったページは休んだまま（論理のフレーム %d 回）", after);
        say(on(() -> Arrays.equals(picture, session(id).view().pixels())), "絵は 1 画素も変わらない");
        doing(page::close);
        doing(() -> showHud(false));
    }

    private static long work(String id) { return on(() -> session(id).view().resourceUsage().categories().getOrDefault("gpu.work", 0L)); }

    /** 横に並べた画面の前へ順に行く。前を向いているので、映るのは近くの数枚だけ。 */
    private static void tour() {
        long most = 0;
        int seen = 0;
        for (int i = 0; i < SCREENS; i++) {
            command("tp @a %.1f -60 0.5 0 0".formatted(at(i)), "ef dev place %d -60 4 north 3 2 %s 1152 768 memory_%d"
                    .formatted(i * APART + 1, i % 2 == 0 ? "enderframelib:devtest_perf_still" : "enderframelib:devtest_perf_moving", i));
            if (appears(i)) seen++;
            sleep(300);
            most = Math.max(most, megabytes());
        }
        say(seen == SCREENS, "%d 枚を置きながら見て回ると、どれも映る（%d 枚）", SCREENS, seen);
        sleep(8000);
        int open = on(() -> ClientWebManager.sessions().size());
        long rest = megabytes();
        say(rest <= LIMIT_MB && open < SCREENS, "見終えたページを閉じて、上限の %d MB に収まる（%d MB、ページは %d 枚。途中の最大 %d MB）", LIMIT_MB, rest, open, most);

        seen = 0;
        for (int i = SCREENS - 1; i >= 0; i -= 7) {
            command("tp @a %.1f -60 0.5 0 0".formatted(at(i)));
            if (appears(i)) seen++;
        }
        say(seen == 8, "戻って見ると、閉じたページもまた映る（%d / 8 枚）", seen);
        sleep(8000);
        rest = megabytes();
        int stays = on(() -> ClientWebManager.sessions().stream().filter(s -> s.stats().shown(com.nishiyu.enderframelib.client.ClientFrameClock.now())).toList().size());
        say(rest <= LIMIT_MB && stays > 0, "見ている画面は閉じない（%d MB、映っているのは %d 枚）", rest, stays);
        command("fill -4 -60 4 100 -58 4 air"); // 続けて流すスクリプトの前に、画面を残さない
        until(() -> on(() -> ClientWebManager.sessions().stream().noneMatch(s -> s.stats().shown(com.nishiyu.enderframelib.client.ClientFrameClock.now()))), 5000);
    }

    private static double at(int screen) { return screen * APART + 0.5; }

    private static boolean appears(int screen) {
        return until(() -> on(() -> {
            SessionContext s = session("memory_" + screen);
            return s != null && s.stats().repaints() > 0 && s.stats().shown(com.nishiyu.enderframelib.client.ClientFrameClock.now());
        }), 6000);
    }
}
