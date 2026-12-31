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
 * 出している HUD の一覧（EF2-9）。出した順に下から重ね、頭に着けたアイテムの HUD は一番下に敷く。以前は枠が 1 つで、2 つの MOD が使うと後の方だけが
 * 出た。持ち主はセッションの持ち主で決まる: クライアントの API が出したもの（{@link SessionContext#ofServer} でないもの）は出した MOD かスクリプトだけが、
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
            if (session != null && session.ofServer()) clear(session);
        }
    }

    /** 出した側が、自分の HUD {@code session} を消す（画面にも出ていれば、セッションは残る）。 */
    public static void clear(SessionContext session) {
        if (!SHOWN.remove(session.sessionId())) return;
        session.use().giveBack(SessionUser.HUD);
        ClientWebManager.closeIfUnused(session);
    }

    /** ページ {@code sessionId} を閉じた。残すと、同じ ID で次に開いた画面が、HUD にも出る。 */
    public static void closed(String sessionId) {
        SHOWN.remove(sessionId);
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
        if (!SHOWN.contains(sessionId)) return SurfaceRenderer.open(sessionId);
        SessionContext session = ClientWebManager.getSession(sessionId);
        if (session != null) ClientScreenInteractionManager.ensureSynced(sessionId);
        return session;
    }
}
