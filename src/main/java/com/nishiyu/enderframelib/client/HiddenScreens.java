package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.jetbrains.annotations.Nullable;

/**
 * 表示から外れた画面のセッションを、戻らないと分かってから閉じる（EF2-1）。
 *
 * <p>コンテナの画面は、メニューが開いている間は残し、閉じたらすぐ閉じる。ほかの画面は、ブラウザの「戻る」と同じ考え方で決める: 今の画面より前に
 * 開いていて、まだ戻っていない画面は、戻る先かもしれないので残す（新しい方から {@value #MAX_BEHIND} 枚まで）。前の画面へ戻った・画面が無くなった
 * などで戻る先でなくなったら、{@link #GRACE_MS} ミリ秒待って閉じる。クライアントの API で開いたセッションは持ち主が閉じるので触らない。</p>
 */
public final class HiddenScreens {
    /** 戻る先でなくなった画面を閉じるまでの時間（ミリ秒）。一度画面を消してから出し直すものを待つ。 */
    public static final double GRACE_MS = 5000;
    /** 今の画面の下に残す画面の数の上限。 */
    public static final int MAX_BEHIND = 8;

    /** 使わなくなったチャンネルを探す間隔（ミリ秒）。 */
    private static final double CHANNEL_CHECK_MS = 10_000;

    private double channelsCheckedAt = Double.NEGATIVE_INFINITY;
    private final PageMemory memory = new PageMemory();
    /** 今の画面に来るまでに開いた画面（最後が今の画面。戻ったらその先を捨てる。画面が無ければ空）。 */
    private final List<WeakReference<Screen>> path = new ArrayList<>();

    /** tick を受け始める（クライアントの初期化が 1 回呼ぶ）。 */
    public static void register() {
        HiddenScreens screens = new HiddenScreens();
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> screens.tick(Minecraft.getInstance().screen, ClientFrameClock.now()));
        NeoForge.EVENT_BUS.addListener((ScreenEvent.Closing e) -> closing(e.getScreen()));
    }

    /** 画面が表示から外れる。画面の一部に置いた頁へ知らせる。 */
    public static void closing(Screen screen) {
        for (SessionContext session : ClientWebManager.sessions()) {
            if (session.screenHold() != null) session.screenHold().closing(screen);
        }
    }

    /** 1 tick 進める。{@code current} は今表示している画面（無ければ null）、{@code now} は今の時刻（ミリ秒）。 */
    public void tick(@Nullable Screen current, double now) {
        follow(current);
        ClientWebManager.closeUnused(now);
        memory.tick(now, (long) EnderFrameBuiltInConfig.CURRENT.pageMemoryMb << 20);
        if (now - channelsCheckedAt >= CHANNEL_CHECK_MS) {
            channelsCheckedAt = now;
            ClientPubSubManager.dropUnused();
        }
        for (SessionContext session : ClientWebManager.sessions()) {
            ScreenHold hold = session.screenHold();
            if (hold == null || session.clientOwned()) continue;
            try {
                hold.check(this, current, now);
            } catch (RuntimeException e) { // 1 つの画面の失敗で、残りの画面とゲームの tick を止めない
                EnderFrameLib.LOGGER.error("[EnderFrameLib] closing the hidden screen of session '{}' failed", session.sessionId(), e);
            }
        }
    }

    private void follow(@Nullable Screen current) {
        if (current == null) {
            path.clear();
            return;
        }
        for (int i = 0; i < path.size(); i++) {
            if (path.get(i).refersTo(current)) {
                path.subList(i + 1, path.size()).clear();
                return;
            }
        }
        path.add(new WeakReference<>(current));
        if (path.size() > MAX_BEHIND + 1) path.removeFirst();
    }

    /** {@code screen} が、今の画面から戻る先かもしれないか。 */
    boolean leadsBackTo(Screen screen) {
        for (WeakReference<Screen> at : path) if (at.refersTo(screen)) return true;
        return false;
    }
}
