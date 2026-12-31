package com.nishiyu.enderframelib.devtools.display;

import com.nishiyu.enderframelib.api.UiProvider;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.network.UiPlacement;
import com.nishiyu.enderframelib.server.BlockScreens;
import com.nishiyu.enderframelib.server.UiOpener;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ディスプレイ制御棒のメニュー。サーバーが HTML を組み立て、プレイヤー専用のページで開く（EnderFrame 自身の UI）。
 *
 * <p>ボタンは {@code server:<名前>:<値>} のアクションを送り、{@link #onAction} に届く。値はクライアントが
 * 書き換えられるので、サイトは選べる一覧にあるか、ホログラムは近くにあるか、ブロックは届く距離にあるかを、
 * 毎回ここで確かめる。</p>
 *
 * <ul>
 *   <li>ブロック: クリックしたディスプレイの画面（隣とつなぎ直す）にサイトを映す／消す。</li>
 *   <li>空中・フローティング: 目の前にサイトのホログラムを出す。近くのホログラムを消す。</li>
 *   <li>空中・アイテム: 手に持った空アイテムにサイトを設定する／外す。</li>
 *   <li>空中・自分: 自分の画面として開く／自分の HUD に出す・消す（{@link SelfDisplay}）。</li>
 * </ul>
 */
public final class DisplayRodMenu implements UiProvider {

    static final String SESSION_PREFIX = "efrod_";
    static final DisplayRodMenu INSTANCE = new DisplayRodMenu();
    private static final String TEXTS = "enderframelib_devtools.rod.";

    private static final int WIDTH = 600;
    private static final int HEIGHT = 400;
    /** ブロックを設定できる距離（の 2 乗）。 */
    private static final double BLOCK_REACH_SQR = 10.0 * 10.0;
    /** メニューに並べ、消せるフローティング画面の範囲。 */
    private static final double NEARBY_RADIUS = 24.0;
    private static final int NEARBY_LIMIT = 6;
    /** 目の前のどこにフローティング画面を出すか（目からの距離）。 */
    private static final double SPAWN_DISTANCE = 2.5;

    enum Kind { BLOCK, AIR }

    enum Tab { FLOAT, ITEM, SELF }

    /** 画面の大きさの選択肢（4:3）。 */
    enum Size {
        S(1.6f, 1.2f), M(2.4f, 1.8f), L(3.6f, 2.7f);

        final float width;
        final float height;

        Size(float width, float height) {
            this.width = width;
            this.height = height;
        }
    }

    /** 1 人ぶんのメニューの状態（何に対して開いたか、選んでいる項目）。 */
    static final class Context {
        final Kind kind;
        final ResourceKey<Level> dimension;
        final @Nullable BlockPos blockPos;
        final Vec3 spawnPos;
        final float facePlayerYaw;
        Tab tab = Tab.FLOAT;
        Size size = Size.M;
        boolean billboard = true;
        /** 「自分」の出し方: 真なら HUD、偽なら操作できる画面。 */
        boolean selfHud;
        /** 上に出す知らせの鍵（{@link #text}）。 */
        @Nullable String notice;

        Context(Kind kind, ResourceKey<Level> dimension, @Nullable BlockPos blockPos, Vec3 spawnPos, float facePlayerYaw) {
            this.kind = kind;
            this.dimension = dimension;
            this.blockPos = blockPos;
            this.spawnPos = spawnPos;
            this.facePlayerYaw = facePlayerYaw;
        }
    }

    private static final Map<UUID, Context> CONTEXTS = new ConcurrentHashMap<>();

    private DisplayRodMenu() {}

    // ------------------------------------------------------------------ 開く

    public static void openForBlock(ServerPlayer player, BlockPos pos) {
        Context ctx = new Context(Kind.BLOCK, player.level().dimension(), pos.immutable(), Vec3.atCenterOf(pos), 0f);
        CONTEXTS.put(player.getUUID(), ctx);
        open(player, ctx);
    }

    public static void openForAir(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Vec3 spawn = eye.add(player.getLookAngle().scale(SPAWN_DISTANCE));
        // 正面を +Z（yaw 0）とするホログラムを、プレイヤーの方へ向ける
        float yaw = (float) (((player.getYRot() + 180f) % 360f + 360f) % 360f);
        Context ctx = new Context(Kind.AIR, player.level().dimension(), null, spawn, yaw);
        // 空アイテムを手に持っているなら、最初からアイテムのタブを開く
        if (findBlankItem(player) != null) ctx.tab = Tab.ITEM;
        CONTEXTS.put(player.getUUID(), ctx);
        open(player, ctx);
    }

    private static void open(ServerPlayer player, Context ctx) {
        String sessionId = sessionId(player);
        UIStateImpl state = UIStateManager.getOrCreatePage(sessionId);
        state.setPersonal(player); // ID をこちらで決めたので、本人だけのものにする（ログアウトと、見終わったときに捨てられる）
        state.loadHtml(render(player, ctx)).resize(WIDTH, HEIGHT);
        state.show(player, UiPlacement.SCREEN);
    }

    private static void refresh(ServerPlayer player, Context ctx) {
        UIStateImpl state = UIStateManager.find(sessionId(player));
        if (state == null) open(player, ctx);
        else state.loadHtml(render(player, ctx));
    }

    private static void close(ServerPlayer player) {
        CONTEXTS.remove(player.getUUID());
        UIStateManager.close(sessionId(player));
    }

    static String sessionId(ServerPlayer player) {
        return SESSION_PREFIX + player.getUUID().toString().replace("-", "");
    }

    /** ログアウト・サーバー停止で状態を捨てる（セッション自体は所有者付きなのでライブラリが捨てる）。 */
    static void forget(ServerPlayer player) {
        CONTEXTS.remove(player.getUUID());
    }

    static void clearAll() {
        CONTEXTS.clear();
    }

    // ------------------------------------------------------------------ アクション

    @Override
    public boolean matches(String id) {
        return id != null && id.startsWith(SESSION_PREFIX);
    }

    @Override
    public boolean allowsPlayer(ServerPlayer player, String sessionId) {
        return sessionId(player).equals(sessionId);
    }

    @Override
    public void onAction(ServerPlayer player, String sessionId, String action, String value, CompoundTag payload) {
        if (!sessionId(player).equals(sessionId)) return;
        Context ctx = CONTEXTS.get(player.getUUID());
        if (ctx == null) return;

        ctx.notice = null;
        switch (action) {
            case "close" -> close(player);
            case "tab" -> {
                if (ctx.kind == Kind.AIR) ctx.tab = switch (value) {
                    case "item" -> Tab.ITEM;
                    case "self" -> Tab.SELF;
                    default -> Tab.FLOAT;
                };
                refresh(player, ctx);
            }
            case "size" -> {
                for (Size s : Size.values()) if (s.name().equalsIgnoreCase(value)) ctx.size = s;
                refresh(player, ctx);
            }
            case "self" -> {
                ctx.selfHud = "hud".equals(value);
                refresh(player, ctx);
            }
            case "orient" -> {
                ctx.billboard = !"fixed".equals(value);
                refresh(player, ctx);
            }
            case "pick" -> pick(player, ctx, ResourceLocation.tryParse(value));
            case "clear" -> clear(player, ctx);
            case "remove" -> {
                String floatingId = value;
                boolean near = FloatingScreens.nearby(player, NEARBY_RADIUS).stream().anyMatch(e -> e.id().equals(floatingId));
                if (near && FloatingScreens.remove(player.server, floatingId)) {
                    ctx.notice = "notice.removed";
                }
                refresh(player, ctx);
            }
            default -> { }
        }
    }

    private static void pick(ServerPlayer player, Context ctx, @Nullable ResourceLocation site) {
        if (!SiteSessions.isSelectable(site)) {
            ctx.notice = "notice.no_site";
            refresh(player, ctx);
            return;
        }
        if (ctx.kind == Kind.AIR && ctx.tab == Tab.SELF && !ctx.selfHud) { // 自分の画面: メニューを閉じてから開く
            close(player);
            SelfDisplay.openScreen(player, site);
            return;
        }
        String error = switch (ctx.kind) {
            case BLOCK -> applyToBlock(player, ctx, site);
            case AIR -> switch (ctx.tab) {
                case ITEM -> applyToItem(player, site);
                case SELF -> SelfDisplay.showHud(player, site);
                case FLOAT -> spawnFloating(player, ctx, site);
            };
        };
        if (error != null) {
            ctx.notice = error;
            refresh(player, ctx);
            return;
        }
        close(player);
        String done = ctx.kind == Kind.BLOCK ? "block" : ctx.tab.name().toLowerCase(Locale.ROOT);
        player.displayClientMessage(Component.translatable(TEXTS + "done." + done, site.toString()).withStyle(ChatFormatting.AQUA), true);
    }

    private static void clear(ServerPlayer player, Context ctx) {
        if (ctx.kind == Kind.BLOCK) {
            EnderScreenBlockEntity be = blockInReach(player, ctx);
            if (be == null) {
                ctx.notice = "notice.unreachable";
            } else {
                be.clearScreen();
                ctx.notice = "notice.cleared";
            }
        } else if (ctx.tab == Tab.SELF) {
            SelfDisplay.clearHud(player);
            ctx.notice = "notice.hud_cleared";
        } else if (ctx.tab == Tab.ITEM) {
            ItemStack stack = findBlankItem(player);
            if (stack == null) {
                ctx.notice = "notice.hold_item";
            } else {
                BlankDisplaySite.setSite(stack, null, null);
                ctx.notice = "notice.item_cleared";
            }
        }
        refresh(player, ctx);
    }

    // ------------------------------------------------------------------ 対象ごとの適用（失敗は知らせの鍵を返す）

    private static @Nullable String applyToBlock(ServerPlayer player, Context ctx, ResourceLocation site) {
        EnderScreenBlockEntity be = blockInReach(player, ctx);
        if (be == null) return "notice.unreachable";
        ServerLevel level = player.serverLevel();
        // 同じ向きで隣り合うディスプレイをつなぎ直してから、まとまった画面（master）にサイトを持たせる
        EnderScreenBlockEntity.draw(level, ctx.blockPos);
        if (!(level.getBlockEntity(be.getScreenMasterPos()) instanceof EnderScreenBlockEntity master)) {
            return "notice.not_formed";
        }
        int[] size = blockLayoutSize(master);
        master.setCustomTemplateId(null);
        master.setDatapackUi(site.toString(), size[0], size[1]);
        if (!BlockScreens.reloadPage(master)) {
            return "notice.not_loaded";
        }
        return null;
    }

    /** 画面のブロック数から、レイアウトの画素数を決める（大きすぎるときは比を保って縮める）。 */
    static int[] blockLayoutSize(EnderScreenBlockEntity master) {
        double w = (double) master.getScreenWidth() * master.getPixelsPerBlock();
        double h = (double) master.getScreenHeight() * master.getPixelsPerBlock();
        double scale = Math.min(1.0, Math.min(3840.0 / w, 2160.0 / h));
        return new int[]{(int) Math.max(32, Math.round(w * scale)), (int) Math.max(32, Math.round(h * scale))};
    }

    private static @Nullable String applyToItem(ServerPlayer player, ResourceLocation site) {
        ItemStack stack = findBlankItem(player);
        if (stack == null) return "notice.hold_item";
        String sessionId = SiteSessions.itemSession(site);
        if (SiteSessions.ensureLoaded(sessionId) == null) return "notice.not_loaded";
        BlankDisplaySite.setSite(stack, site, sessionId);
        UiOpener.showContent(player, sessionId);
        return null;
    }

    private static @Nullable String spawnFloating(ServerPlayer player, Context ctx, ResourceLocation site) {
        if (!player.level().dimension().equals(ctx.dimension)) {
            return "notice.dimension";
        }
        if (player.getEyePosition().distanceToSqr(ctx.spawnPos) > 64.0) {
            return "notice.too_far";
        }
        FloatingScreens.Entry entry = FloatingScreens.spawn(player.serverLevel(), ctx.spawnPos, site,
                ctx.size.width, ctx.size.height, ctx.facePlayerYaw, ctx.billboard);
        return entry == null ? "notice.not_loaded" : null;
    }

    private static @Nullable EnderScreenBlockEntity blockInReach(ServerPlayer player, Context ctx) {
        if (ctx.blockPos == null || !player.level().dimension().equals(ctx.dimension)) return null;
        if (player.getEyePosition().distanceToSqr(Vec3.atCenterOf(ctx.blockPos)) > BLOCK_REACH_SQR) return null;
        return player.level().getBlockEntity(ctx.blockPos) instanceof EnderScreenBlockEntity be ? be : null;
    }

    /** 手に持っている空アイテム（メインハンドを先に見る）。無ければ null。 */
    static @Nullable ItemStack findBlankItem(ServerPlayer player) {
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (BlankDisplaySite.isBlank(stack)) return stack;
        }
        return null;
    }

    // ------------------------------------------------------------------ HTML

    private static final String STYLE = """
            body { margin: 0; background: #12151d; color: #e6e9ef; font-family: sans-serif; font-size: 14px; }
            #root { padding: 14px 18px; display: flex; flex-direction: column; gap: 9px; }
            .head { display: flex; align-items: center; justify-content: space-between; }
            h1 { margin: 0; font-size: 18px; color: #9fd3ff; }
            .sub { color: #8b93a7; font-size: 12px; }
            .row { display: flex; gap: 6px; align-items: center; flex-wrap: wrap; }
            .label { color: #8b93a7; font-size: 12px; }
            button { padding: 5px 11px; background: #1e2433; border: 1px solid #343b50; border-radius: 4px;
                     color: #dfe4f0; font-size: 13px; }
            button:hover { background: #2a3350; border-color: #4b8cff; }
            button.on { background: #2f6fde; border-color: #2f6fde; color: #ffffff; }
            button.current { border-color: #46c37b; color: #7ee2a5; }
            button.danger { background: #3a1e24; border-color: #6b2f3a; color: #ffb4bf; }
            button.danger:hover { background: #4d242c; }
            .sites { display: flex; flex-wrap: wrap; gap: 6px; max-height: 150px; overflow-y: scroll;
                     padding: 6px; background: #0d1017; border: 1px solid #252b3a; border-radius: 4px; }
            .item { display: flex; align-items: center; justify-content: space-between; gap: 8px;
                    padding: 3px 8px; background: #181d29; border-radius: 4px; font-size: 12px; }
            .notice { color: #ffcf6b; font-size: 13px; }
            .hint { color: #6f7890; font-size: 11px; }
            """;

    static String render(ServerPlayer player, Context ctx) {
        StringBuilder b = new StringBuilder(4096);
        b.append("<html><head><title>").append(text("title")).append("</title><style>").append(STYLE).append("</style></head><body><div id=\"root\">");

        b.append("<div class=\"head\"><div><h1>").append(text("title"))
                .append("</h1><div class=\"sub\">").append(subtitle(ctx)).append("</div></div>")
                .append("<button id=\"close\" onclick=\"server:close\">").append(text("close"))
                .append("</button></div>");

        if (ctx.notice != null) b.append("<div class=\"notice\">").append(text(ctx.notice)).append("</div>");

        ResourceLocation current = null;
        if (ctx.kind == Kind.BLOCK) {
            current = renderBlock(b, player, ctx);
        } else {
            b.append("<div class=\"row\">");
            tabButton(b, "tab-float", "tab:float", text("tab.float"), ctx.tab == Tab.FLOAT);
            tabButton(b, "tab-item", "tab:item", text("tab.item"), ctx.tab == Tab.ITEM);
            tabButton(b, "tab-self", "tab:self", text("tab.self"), ctx.tab == Tab.SELF);
            b.append("</div>");
            switch (ctx.tab) {
                case FLOAT -> renderFloat(b, player, ctx);
                case ITEM -> current = renderItem(b, player);
                case SELF -> SelfDisplay.render(b, ctx.selfHud);
            }
        }

        renderSites(b, current);
        b.append("</div></body></html>");
        return b.toString();
    }

    private static String subtitle(Context ctx) {
        return ctx.kind == Kind.BLOCK && ctx.blockPos != null ? text("block", ctx.blockPos.toShortString()) : text("air");
    }

    private static @Nullable ResourceLocation renderBlock(StringBuilder b, ServerPlayer player, Context ctx) {
        EnderScreenBlockEntity be = blockInReach(player, ctx);
        ResourceLocation current = null;
        if (be != null && player.level().getBlockEntity(be.getScreenMasterPos()) instanceof EnderScreenBlockEntity master
                && be.isActive() && master.getDatapackUiId() != null) {
            current = ResourceLocation.tryParse(master.getDatapackUiId());
        }
        b.append("<div class=\"row\"><span class=\"label\">").append(text("now")).append("</span><span>");
        if (be == null) {
            b.append(text("block.unreachable"));
        } else if (current != null) {
            b.append(text("block.shows", current, be.getScreenWidth(), be.getScreenHeight()));
        } else {
            b.append(text("nothing"));
        }
        b.append("</span>");
        if (be != null && be.isActive()) {
            b.append("<button id=\"clear\" class=\"danger\" onclick=\"server:clear\">")
                    .append(text("block.clear")).append("</button>");
        }
        b.append("</div><div class=\"hint\">").append(text("block.hint"))
                .append("</div>");
        return current;
    }

    private static void renderFloat(StringBuilder b, ServerPlayer player, Context ctx) {
        b.append("<div class=\"row\"><span class=\"label\">").append(text("float.size")).append("</span>");
        for (Size s : Size.values()) {
            String label = s.name() + " (" + trim(s.width) + "×" + trim(s.height) + ")";
            tabButton(b, "size-" + s.name().toLowerCase(Locale.ROOT), "size:" + s.name().toLowerCase(Locale.ROOT), label, ctx.size == s);
        }
        b.append("<span class=\"label\">").append(text("float.facing")).append("</span>");
        tabButton(b, "orient-billboard", "orient:billboard", text("float.billboard"), ctx.billboard);
        tabButton(b, "orient-fixed", "orient:fixed", text("float.fixed"), !ctx.billboard);
        b.append("</div>");

        List<FloatingScreens.Entry> nearby = FloatingScreens.nearby(player, NEARBY_RADIUS);
        if (!nearby.isEmpty()) {
            b.append("<div class=\"label\">").append(text("float.nearby")).append("</div>");
            for (FloatingScreens.Entry e : nearby.subList(0, Math.min(NEARBY_LIMIT, nearby.size()))) {
                int dist = (int) Math.round(Math.sqrt(e.position().distanceToSqr(player.getEyePosition())));
                b.append("<div class=\"item\"><span>").append(text("float.entry", e.site(), dist)).append("</span>")
                        .append("<button id=\"rm-").append(esc(e.id())).append("\" class=\"danger\" onclick=\"server:remove:")
                        .append(esc(e.id())).append("\">").append(text("float.remove")).append("</button></div>");
            }
        }
        b.append("<div class=\"label\">").append(text("float.hint"))
                .append("</div>");
    }

    private static @Nullable ResourceLocation renderItem(StringBuilder b, ServerPlayer player) {
        ItemStack stack = findBlankItem(player);
        ResourceLocation current = stack != null ? BlankDisplaySite.getSite(stack) : null;
        b.append("<div class=\"row\"><span class=\"label\">").append(text("now")).append("</span><span>");
        if (stack == null) {
            b.append(text("item.hold"));
        } else {
            b.append(current != null ? esc(current.toString()) : text("nothing"));
        }
        b.append("</span>");
        if (current != null) {
            b.append("<button id=\"clear\" class=\"danger\" onclick=\"server:clear\">")
                    .append(text("item.clear")).append("</button>");
        }
        b.append("</div>");
        return current;
    }

    private static void renderSites(StringBuilder b, @Nullable ResourceLocation current) {
        List<ResourceLocation> sites = SiteSessions.availableSites();
        b.append("<div class=\"label\">").append(text("sites", sites.size())).append("</div>");
        b.append("<div class=\"sites\">");
        if (sites.isEmpty()) {
            b.append("<span class=\"hint\">").append(text("sites.none")).append("</span>");
        }
        int i = 0;
        for (ResourceLocation site : sites) {
            b.append("<button id=\"site-").append(i++).append("\"")
                    .append(site.equals(current) ? " class=\"current\"" : "")
                    .append(" onclick=\"server:pick:").append(esc(site.toString())).append("\">")
                    .append(esc(site.getNamespace().equals("minecraft") ? site.getPath() : site.toString()))
                    .append("</button>");
        }
        b.append("</div>");
    }

    /** @param label HTML */
    static void tabButton(StringBuilder b, String id, String action, String label, boolean on) {
        b.append("<button id=\"").append(id).append("\"").append(on ? " class=\"on\"" : "").append(" aria-pressed=\"").append(on).append('"')
                .append(" onclick=\"server:").append(action).append("\">").append(label).append("</button>");
    }

    private static String trim(float f) {
        return f == Math.round(f) ? Integer.toString(Math.round(f)) : String.format(Locale.ROOT, "%.1f", f);
    }

    /**
     * 言語ファイルの文 {@code enderframelib_devtools.rod.<key>} を指す HTML。訳すのは見る人のクライアント（サーバーは、どの言語があるかを知らない）。
     * {@code args} は ID・位置・数だけ（ページの字句の {@code '} と {@code }} を含まない）。
     */
    static String text(String key, Object... args) {
        StringBuilder out = new StringBuilder("{{i18n:").append(TEXTS).append(key);
        for (Object arg : args) out.append(", '").append(esc(String.valueOf(arg))).append('\'');
        return out.append("}}").toString();
    }

    static String esc(String s) {
        StringBuilder out = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> out.append("&amp;");
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '"' -> out.append("&quot;");
                default -> out.append(c);
            }
        }
        return out.toString();
    }
}
