package com.nishiyu.enderframelib.client.renderer;

import com.nishiyu.enderframelib.client.ClientScreenInteractionManager;
import com.nishiyu.enderframelib.client.ClientWebManager;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.client.SessionUser;
import com.nishiyu.enderframelib.config.EnderFrameBuiltInConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 出している HUD の一覧（EF2-9）。出した順に下から重ね、頭に着けた品物の HUD は一番下に敷く。以前は枠が 1 つで、2 つの MOD が使うと後の方だけが
 * 出た。持ち主はセッションの持ち主で決まる: クライアントの API が出したもの（{@link SessionContext#ofServer} でないもの）は出した MOD か台本だけが、
 * ほかはサーバーだけが消せる。
 */
public final class HudList {
    /** サーバーか MOD が出した HUD のセッション（下から上へ）。 */
    private static final List<String> SHOWN = new CopyOnWriteArrayList<>();

    private HudList() {}

    /** 開いているセッション {@code sessionId} を HUD に足す（もう出ていれば、重なる順は変えない）。 */
    public static void show(String sessionId) {
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) return;
        session.use().take(SessionUser.HUD);
        if (!SHOWN.contains(sessionId)) SHOWN.add(sessionId);
    }

    /** サーバーが、出した HUD を消す（空なら、サーバーが出したもの全部）。クライアントの MOD の HUD には触らない。 */
    public static void clearFromServer(String sessionId) {
        for (String id : SHOWN) {
            if (!sessionId.isEmpty() && !sessionId.equals(id)) continue;
            SessionContext session = ClientWebManager.getSession(id);
            if (session != null && !session.ofServer()) continue;
            if (session == null) SHOWN.remove(id);
            else clear(session);
        }
    }

    /** 出した側が、自分の HUD {@code session} を消す（画面にも出ていれば、セッションは残る）。 */
    public static void clear(SessionContext session) {
        if (!SHOWN.remove(session.sessionId())) return;
        session.use().giveBack(SessionUser.HUD);
        ClientWebManager.closeIfUnused(session);
    }

    /** サーバーか MOD が出した HUD のセッション（下から上へ）。 */
    public static List<String> shown() {
        return List.copyOf(SHOWN);
    }

    /** 今のフレームで描く HUD のセッション（下から上へ）。 */
    static List<String> visible(Minecraft mc) {
        if (mc.player == null || mc.options.hideGui || !EnderFrameBuiltInConfig.CURRENT.showHud) return List.of();
        List<String> ids = new ArrayList<>(SHOWN);
        String worn = worn(mc);
        if (worn != null && !ids.contains(worn)) ids.addFirst(worn);
        return ids;
    }

    /** 頭に着けた品物の HUD のセッション（無ければ null）。 */
    private static @Nullable String worn(Minecraft mc) {
        ItemStack head = mc.player.getItemBySlot(EquipmentSlot.HEAD);
        if (head.isEmpty() || !ItemSessions.mayShow(mc, head)) return null;
        String id = ItemSessions.sessionOf(head);
        return id == null || id.isEmpty() ? null : id;
    }

    /**
     * 描く HUD のセッション。サーバーか MOD が出した HUD は、出した側が開く。閉じていれば一覧からも外して null を返す（空で復活させて
     * サーバーへ頁を頼み続けない）。頭に着けた品物の HUD は、世界の面と同じく描く側が開く。
     */
    public static @Nullable SessionContext open(String sessionId) {
        if (!SHOWN.contains(sessionId)) return SurfaceRenderer.open(sessionId);
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session == null) SHOWN.remove(sessionId);
        else ClientScreenInteractionManager.ensureSynced(sessionId);
        return session;
    }

    /** ワールドを離れた。閉じたセッションだけを外す（クライアントの API の HUD は残る）。 */
    static void leaveWorld() {
        SHOWN.removeIf(id -> ClientWebManager.getSession(id) == null);
    }
}
