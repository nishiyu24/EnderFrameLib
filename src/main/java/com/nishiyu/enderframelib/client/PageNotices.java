package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.client.media.Refusal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;

/**
 * 頁の画像・動画・テンプレートが出ない理由を、遊ぶ人に知らせる（Minecraft の右上の知らせ。EF5-3）。何が出ないかはサーバーの頁が決めるので、数を
 * 抑える: 1 つの画面につき 1 度、1 つのワールドで {@link #PER_WORLD} 度まで、同じ理由はゲームを終えるまで 1 度だけ。Minecraft のスレッドだけで使う。
 */
public final class PageNotices {
    static final int PER_WORLD = 3;
    /** 知らせと次の知らせの間。前の知らせが消えてから出す。 */
    static final double GAP_MS = 12_000;
    /** 画面を見て回る間隔。頁の画像が出揃うのも待つ。 */
    static final double CHECK_MS = 1000;
    private static final SystemToast.SystemToastId TOAST = new SystemToast.SystemToastId(10_000L);
    /** 設定の画面に並べるサイトと、まだ知らせていないテンプレートの数の上限。 */
    private static final int MAX_LISTED = 32;
    private static final int MAX_NAME = 60;

    /**
     * 知らせの中身。
     *
     * @param kind 文の種類（言語ファイルの {@code enderframelib.notice.<kind>}）
     * @param what サイトかテンプレートの名前
     * @param more 同じ理由の、ほかのサイトの数
     */
    record Notice(String kind, String what, int more) {}

    /** 知らせた理由（{@link Refusal} か、テンプレートの名前）。 */
    private final Set<Object> told = new HashSet<>();
    /** このワールドで知らせた画面。 */
    private final Set<String> pages = new HashSet<>();
    /** テンプレートが無くて開けなかった画面。 */
    private final Map<String, String> unopened = new HashMap<>();
    private final Set<Refusal> refused = new LinkedHashSet<>();
    private int left = PER_WORLD;
    private double checkAt, quietUntil;

    /** @param busy 知らせを出さずに、閉じるまで待つ画面（右上の「Allow」を隠す設定の画面） */
    public void register(IEventBus bus, Predicate<Screen> busy) {
        bus.addListener((ClientTickEvent.Post e) -> {
            Minecraft mc = Minecraft.getInstance();
            if (!busy.test(mc.screen)) tick(mc, ClientFrameClock.now());
        });
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> leaveWorld());
    }

    /** サーバーが出そうとした画面 {@code page} のテンプレートが無い。 */
    public void templateMissing(String page, String templateId) {
        if (unopened.size() < MAX_LISTED) unopened.put(page, templateId);
    }

    /** 許せば出るもの（見つかった順。設定の画面が並べる）。 */
    public List<Refusal> allowable() { return refused.stream().filter(r -> r.why().allowable()).toList(); }

    /** 設定の画面を開く: 出ている知らせを引っ込める（右上の「Allow」を隠さない）。 */
    public void dismiss() { SystemToast.forceHide(Minecraft.getInstance().getToasts(), TOAST); }

    /** 外部のメディアの許可が変わった: まだ出ないものを調べ直し、違う理由ならまた知らせる。 */
    public void allowanceChanged() {
        refused.clear();
        pages.clear();
        left = PER_WORLD;
    }

    void leaveWorld() {
        pages.clear();
        unopened.clear();
        left = PER_WORLD;
    }

    private void tick(Minecraft mc, double now) {
        if (now < checkAt) return;
        checkAt = now + CHECK_MS;
        for (SessionContext session : ClientWebManager.sessions()) {
            var images = ClientViews.images(session.view());
            show(mc, look(session.sessionId(), images == null ? List.of() : images.refused().found(), session.missingTemplate(), now));
        }
        for (var page : Map.copyOf(unopened).entrySet()) {
            Notice notice = look(page.getKey(), List.of(), page.getValue(), now);
            if (notice != null || told.contains(page.getValue())) unopened.remove(page.getKey());
            show(mc, notice);
        }
    }

    /** 画面 {@code page} で出なかったものを受け、今知らせる中身を返す（知らせなければ null）。 */
    @Nullable Notice look(String page, List<Refusal> missing, @Nullable String template, double now) {
        for (Refusal r : missing) if (refused.size() < MAX_LISTED) refused.add(r);
        if (left == 0 || now < quietUntil || pages.contains(page)) return null;
        Notice notice;
        if (template != null && told.add(template)) {
            notice = new Notice("template", name(template), 0);
        } else {
            List<Refusal> fresh = missing.stream().filter(r -> !told.contains(r)).toList();
            if (fresh.isEmpty()) return null;
            Refusal first = fresh.getFirst();
            List<Refusal> same = fresh.stream().filter(r -> r.why() == first.why()).toList();
            told.addAll(same);
            notice = new Notice(first.why().name().toLowerCase(java.util.Locale.ROOT), name(first.site()), same.size() - 1);
        }
        pages.add(page);
        left--;
        quietUntil = now + GAP_MS;
        return notice;
    }

    /** サーバーが決めた名前を、知らせに出せる形にする。サイトの持ち主は名前の終わりで分かるので、長ければ前を落とす。 */
    private static String name(String raw) {
        String plain = raw.replaceAll("[^A-Za-z0-9_.:/-]", "?");
        return plain.length() <= MAX_NAME ? plain : "…" + plain.substring(plain.length() - MAX_NAME);
    }

    private static void show(Minecraft mc, @Nullable Notice notice) {
        if (notice == null) return;
        String key = "enderframelib.notice." + notice.kind;
        Component what = notice.more == 0 ? Component.literal(notice.what) : Component.translatable("enderframelib.notice.more", notice.what, notice.more);
        mc.getToasts().addToast(SystemToast.multiline(mc, TOAST, Component.translatable(key), Component.translatable(key + ".text", what)));
    }
}
