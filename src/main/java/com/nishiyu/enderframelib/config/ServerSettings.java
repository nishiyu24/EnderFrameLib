package com.nishiyu.enderframelib.config;

import com.nishiyu.enderframelib.loader.Registration;
import com.nishiyu.enderframelib.loader.SettingsFile;
import com.nishiyu.enderframelib.loader.SettingsFile.Setting;
import com.nishiyu.enderframelib.loader.SettingsFile.Values;

/**
 * サーバーの設定（EF6-3）。運営が {@code config/enderframelib-server.toml} に書く（ワールドの {@code serverconfig/} に同じ名前のファイルを置けば、その
 * ワールドだけの値になる）。保存するとすぐ効く。既定は、設定が無かったころの決め打ちの値。範囲の外の値は、端の値に直してファイルに書き戻す。
 *
 * <p>ファイルを見張るスレッドが全ての値をまとめて差し替えるので、覚えておかずに、使うたびに {@link #now()} から読む。</p>
 *
 * @param maxPages            共有の HTML のページの数の上限（本人だけのページは数えない）
 * @param idleMinutes         見る人も更新も無い HTML のページを片付けるまでの分
 * @param maxPagesPerPlayer   1 人だけのために開いておく UI の数の上限
 * @param maxTemplateStates   持ち主のブロックが無いテンプレートの状態の数の上限
 * @param actionIntervalMs    1 つの UI の操作を、長い平均でこの間隔に 1 回まで受ける（ms）
 * @param pagesAtOnce         1 人の操作の合計の上限。UI 何枚ぶんか
 * @param reach               ワールドに置いた画面の操作を受ける距離（ブロック）
 * @param entityValues        エンティティの値を、頼んだ HUD と追跡表示へ送るか
 * @param entityIntervalTicks エンティティの値を集める間隔（tick）
 * @param entityRadius        エンティティを探す距離の上限（ブロック）
 * @param maxEntities         1 種類につき、近い順に見るエンティティの数
 * @param permissionLevel     {@code /ef} に要る権限の段
 */
public record ServerSettings(int maxPages, int idleMinutes, int maxPagesPerPlayer, int maxTemplateStates,
                             int actionIntervalMs, int pagesAtOnce, int reach,
                             boolean entityValues, int entityIntervalTicks, int entityRadius, int maxEntities,
                             int permissionLevel) {

    /** {@link #permissionLevel} の一番小さい値。ほかの人に画面を開かせるコマンドなので、OP でない人には許せない。 */
    public static final int MIN_PERMISSION = 2;

    /** ファイルの項目。説明は運営が読むので英語で、既定と範囲はローダーが書き足す。 */
    static final SettingsFile FILE = new SettingsFile("enderframelib-server.toml");
    private static final Setting<Integer> MAX_PAGES = FILE.number("pages.maxPages", 256, 16, 4096,
            "How many HTML pages shared by players the server keeps. Over this, it closes the unused ones first.");
    private static final Setting<Integer> IDLE_MINUTES = FILE.number("pages.idleMinutes", 10, 1, 1440,
            "Minutes before the server closes an HTML page that nobody views and nothing updates.");
    private static final Setting<Integer> MAX_PAGES_PER_PLAYER = FILE.number("pages.maxPagesPerPlayer", 64, 8, 1024,
            "How many UIs that belong to one player only can stay open for that player. Over this, the oldest is closed.");
    private static final Setting<Integer> MAX_TEMPLATE_STATES = FILE.number("pages.maxTemplateStates", 4096, 256, 65536,
            "How many states of client templates the server keeps when no block owns them. Over this, it closes the ones that nobody views, oldest first.");
    private static final Setting<Integer> ACTION_INTERVAL_MS = FILE.number("input.actionIntervalMs", 30, 10, 1000,
            "Milliseconds between two actions (clicks, typed text) on one UI, on average. Short bursts still pass.");
    private static final Setting<Integer> PAGES_AT_ONCE = FILE.number("input.pagesAtOnce", 3, 1, 16,
            "How many UIs one player can use at full speed at the same time.");
    private static final Setting<Integer> REACH = FILE.number("input.reach", 12, 8, 64,
            "Blocks from which a player can use a screen in the world.");
    private static final Setting<Boolean> ENTITY_VALUES = FILE.flag("entities.sendValues", true,
            "Send the values of creatures and blocks (health, progress, ...) that HUDs and boards over creatures ask for.");
    private static final Setting<Integer> ENTITY_INTERVAL_TICKS = FILE.number("entities.intervalTicks", 5, 1, 100,
            "Ticks between two updates of these values.");
    private static final Setting<Integer> ENTITY_RADIUS = FILE.number("entities.radius", 64, 8, 128,
            "How far, in blocks, a page can ask for the creatures around a player.");
    private static final Setting<Integer> MAX_ENTITIES = FILE.number("entities.maxEntities", 128, 1, 128, // 上限は EntityValuesS2CPacket に入る数
            "How many of the nearest creatures of each kind the server reads for one player.");
    private static final Setting<Integer> PERMISSION_LEVEL = FILE.number("commands.permissionLevel", MIN_PERMISSION, MIN_PERMISSION, 4,
            "Permission level for /ef and /enderframe. Command blocks have level 2. Functions of data packs always work.");

    private static volatile ServerSettings now;

    static { use(Values.NORMAL); }

    /** 今の値。サーバーが動いていない間は既定。 */
    public static ServerSettings now() {
        return now;
    }

    /** @param reloaded サーバーが動いている間にファイルが替わった（どのスレッドから呼ばれるかは決まっていない） */
    public static void register(Registration mod, Runnable reloaded) { mod.serverSettings(FILE, ServerSettings::use, reloaded); }

    /** {@code file} の値を {@link #now()} にする。 */
    static void use(Values file) {
        now = new ServerSettings(MAX_PAGES.in(file), IDLE_MINUTES.in(file), MAX_PAGES_PER_PLAYER.in(file), MAX_TEMPLATE_STATES.in(file),
                ACTION_INTERVAL_MS.in(file), PAGES_AT_ONCE.in(file), REACH.in(file),
                ENTITY_VALUES.in(file), ENTITY_INTERVAL_TICKS.in(file), ENTITY_RADIUS.in(file), MAX_ENTITIES.in(file),
                PERMISSION_LEVEL.in(file));
    }
}
