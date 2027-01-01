package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.api.HudOptions;
import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionUser;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 出している HUD の一覧（EF2-9）。出した順に下から重ね、頭に着けたアイテムの HUD は一番下に敷く。以前は枠が 1 つで、2 つの MOD が使うと後の方だけが
 * 出た。持ち主はセッションの持ち主で決まる: クライアントの API が出したもの（{@link SessionContext#ofServer} でないもの）は出した MOD かスクリプトだけが、
 * ほかはサーバーだけが消せる。画面の手前に出すもの・時間で消えるものは {@link HudOptions}（EF14-3）。
 */
public final class HudList {
    /**
     * 出している HUD 1 つ。
     *
     * @param until 消す時刻（{@code Util.getMillis}。消さないなら最大の値）
     * @param seen  絵が出て、時間を数え始めたか
     */
    private record Shown(String id, HudOptions options, long until, boolean seen) {
        static Shown of(String id, HudOptions options, boolean seen) {
            return new Shown(id, options, options.seconds() > 0 ? Util.getMillis() + Math.round(options.seconds() * 1000) : Long.MAX_VALUE, seen);
        }
    }

    /** サーバーか MOD が出した HUD（下から上へ）。替えるのは {@link #put} と {@link #drop} だけ。 */
    private static final List<Shown> SHOWN = new CopyOnWriteArrayList<>();
    private static final FrontRule FRONT = new FrontRule();

    private HudList() {}

    /** 開いているセッション {@code sessionId} を HUD に足す（もう出ていれば、重なる順は変えず、出し方と残りの時間を替える）。 */
    public static void show(String sessionId, HudOptions options) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return;
        session.use().take(SessionUser.HUD);
        put(Shown.of(sessionId, options, false));
    }

    private static synchronized void put(Shown shown) {
        int at = indexOf(shown.id());
        if (at < 0) SHOWN.add(shown);
        else SHOWN.set(at, shown);
    }

    private static synchronized boolean drop(String sessionId) { return SHOWN.removeIf(shown -> shown.id().equals(sessionId)); }

    /** サーバーが出した HUD の出し方を替える。クライアントの MOD の HUD には触らない。 */
    public static void optionsFromServer(String sessionId, HudOptions options) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session != null && session.ofServer() && find(sessionId) != null) show(sessionId, options);
    }

    private static int indexOf(String sessionId) {
        for (int i = 0; i < SHOWN.size(); i++) if (SHOWN.get(i).id().equals(sessionId)) return i;
        return -1;
    }

    private static @Nullable Shown find(String sessionId) {
        for (Shown shown : SHOWN) if (shown.id().equals(sessionId)) return shown;
        return null;
    }

    /** 絵が出た: 決めた秒数は、ここから数える（ページを読む時間で短くならない）。 */
    static synchronized void seen(String sessionId) {
        Shown shown = find(sessionId);
        if (shown != null && !shown.seen()) put(Shown.of(sessionId, shown.options(), true));
    }

    /** 時間の過ぎた HUD を消す（tick ごと）。 */
    public static void expire(long now) {
        for (Shown shown : SHOWN) {
            if (now < shown.until()) continue;
            SessionContext session = ClientWebManager.getSession(shown.id());
            if (session != null) clear(session);
            else drop(shown.id());
        }
    }

    /** サーバーが、出した HUD を消す（空なら、サーバーが出したもの全部）。クライアントの MOD の HUD には触らない。 */
    public static void clearFromServer(String sessionId) {
        for (String id : shown()) {
            if (!sessionId.isEmpty() && !sessionId.equals(id)) continue;
            SessionContext session = ClientWebManager.getSession(id);
            if (session != null && session.ofServer()) clear(session);
        }
    }

    /** 出した側が、自分の HUD {@code session} を消す（画面にも出ていれば、セッションは残る）。 */
    public static void clear(SessionContext session) {
        if (!drop(session.sessionId())) return;
        session.use().giveBack(SessionUser.HUD);
        ClientWebManager.closeIfUnused(session);
    }

    /** ページ {@code sessionId} を閉じた。残すと、同じ ID で次に開いた画面が、HUD にも出る。 */
    public static void closed(String sessionId) {
        drop(sessionId);
    }

    /** サーバーか MOD が出した HUD のセッション（下から上へ）。 */
    public static List<String> shown() {
        return SHOWN.stream().map(Shown::id).toList();
    }

    /** 今のフレームで描く HUD のセッション（下から上へ）。 */
    static List<String> visible(Minecraft mc) {
        if (mc.player == null || mc.options.hideGui || !EnderFrameBuiltInConfig.CURRENT.showHud) return List.of();
        List<String> ids = new ArrayList<>(shown());
        String worn = worn(mc);
        if (worn != null && !ids.contains(worn)) ids.addFirst(worn);
        return ids;
    }

    /** 1 フレームの初めに、画面の手前に出すかを決め直す。 */
    static void frame(@Nullable Screen screen) { FRONT.frame(screen, screen instanceof PauseScreen, Util.getMillis()); }

    /** 手前に出すと決めた HUD があるか（今、画面が開いているかは問わない）。 */
    public static boolean anyForFront() {
        for (Shown shown : SHOWN) if (shown.options().inFront()) return true;
        return false;
    }

    /** {@code visible} のうち、開いている画面の手前に出すもの（{@code front} でなければ、その残り）。手前に出すと決めたものは、画面が無いときも、ほかより上に重ねる。 */
    static List<String> layer(List<String> visible, boolean front) {
        List<String> ids = new ArrayList<>(), above = new ArrayList<>();
        for (String id : visible) {
            Shown shown = find(id);
            HudOptions options = shown != null ? shown.options() : HudOptions.DEFAULT;
            SessionContext session = options.inFront() ? ClientWebManager.getSession(id) : null;
            boolean now = session != null && EnderFrameBuiltInConfig.CURRENT.hudInFront && FRONT.inFront(options, session.ofServer());
            if (now == front) (options.inFront() ? above : ids).add(id);
        }
        ids.addAll(above);
        return ids;
    }

    /** 頭に着けたアイテムの HUD のセッション（無ければ null）。 */
    private static @Nullable String worn(Minecraft mc) {
        ItemStack head = mc.player.getItemBySlot(EquipmentSlot.HEAD);
        if (head.isEmpty() || !ItemSessions.mayShow(mc, head)) return null;
        String id = ItemSessions.sessionOf(head);
        return id == null || id.isEmpty() ? null : id;
    }

    /**
     * 描く HUD のセッション。サーバーか MOD が出した HUD は、出した側が開く。頭に着けたアイテムの HUD は、ワールドの面と同じく描く側が開く。
     */
    public static @Nullable SessionContext open(String sessionId) {
        if (find(sessionId) == null) return SurfaceRenderer.open(sessionId);
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session != null) ClientScreenInteractionManager.ensureSynced(sessionId);
        return session;
    }
}
