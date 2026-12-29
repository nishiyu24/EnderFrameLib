package com.nishiyu.enderframelib.config;

import com.electronwill.nightconfig.core.Config;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.IConfigSpec.ILoadedConfig;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;
import org.jetbrains.annotations.Nullable;

/**
 * サーバーの設定（EF6-3）。運営が {@code config/enderframelib-server.toml} に書く（ワールドの {@code serverconfig/} に同じ名前のファイルを置けば、その
 * ワールドだけの値になる）。保存するとすぐ効く。既定は、設定が無かったころの決め打ちの値。範囲の外の値は、NeoForge が端の値に直してファイルに書き戻す。
 *
 * <p>ファイルを見張るスレッドが全ての値をまとめて差し替えるので、覚えておかずに、使うたびに {@link #now()} から読む。</p>
 *
 * @param maxPages            共有の HTML の頁の数の上限（本人だけの頁は数えない）
 * @param idleMinutes         見る人も更新も無い HTML の頁を片付けるまでの分
 * @param maxPagesPerPlayer   1 人だけのために開いておく UI の数の上限
 * @param maxTemplateStates   持ち主のブロックが無いテンプレートの状態の数の上限
 * @param actionIntervalMs    1 つの UI の操作を、長い平均でこの間隔に 1 回まで受ける（ms）
 * @param pagesAtOnce         1 人の操作の合計の上限。UI 何枚ぶんか
 * @param reach               ワールドに置いた画面の操作を受ける距離（ブロック）
 * @param entityValues        実体の値を、頼んだ HUD と追跡表示へ送るか
 * @param entityIntervalTicks 実体の値を集める間隔（tick）
 * @param entityRadius        実体を探す距離の上限（ブロック）
 * @param maxEntities         1 種類につき、近い順に見る実体の数
 * @param permissionLevel     {@code /ef} に要る権限の段
 */
public record ServerSettings(int maxPages, int idleMinutes, int maxPagesPerPlayer, int maxTemplateStates,
                             int actionIntervalMs, int pagesAtOnce, int reach,
                             boolean entityValues, int entityIntervalTicks, int entityRadius, int maxEntities,
                             int permissionLevel) {

    /** {@link #permissionLevel} の一番小さい値。ほかの人に画面を開かせるコマンドなので、OP でない人には許せない。 */
    public static final int MIN_PERMISSION = 2;

    private static final String FILE_NAME = "enderframelib-server.toml";
    private static final Keys KEYS;
    static final ModConfigSpec FILE;
    private static volatile ServerSettings now;

    static {
        var built = new ModConfigSpec.Builder().configure(Keys::new);
        KEYS = built.getLeft();
        FILE = built.getRight();
        use(null);
    }

    /** 今の値。サーバーが動いていない間は既定。 */
    public static ServerSettings now() {
        return now;
    }

    /** @param reloaded サーバーが動いている間にファイルが替わった（どのスレッドから呼ばれるかは決まっていない） */
    public static void register(ModContainer mod, IEventBus modEventBus, Runnable reloaded) {
        mod.registerConfig(ModConfig.Type.SERVER, FILE, FILE_NAME); // 任せると、26.3 では別の名前になり、運営が書いた値を読まない
        modEventBus.addListener(ModConfigEvent.class, event -> {
            if (event.getConfig().getSpec() != FILE) return;
            ILoadedConfig file = event.getConfig().getLoadedConfig();
            use(file != null ? file.config() : null);
            if (event instanceof ModConfigEvent.Reloading) reloaded.run();
        });
    }

    /** {@code file} の値を {@link #now()} にする（null なら既定）。 */
    static void use(@Nullable Config file) {
        now = new ServerSettings(of(KEYS.maxPages, file), of(KEYS.idleMinutes, file), of(KEYS.maxPagesPerPlayer, file), of(KEYS.maxTemplateStates, file),
                of(KEYS.actionIntervalMs, file), of(KEYS.pagesAtOnce, file), of(KEYS.reach, file),
                of(KEYS.entityValues, file), of(KEYS.entityIntervalTicks, file), of(KEYS.entityRadius, file), of(KEYS.maxEntities, file),
                of(KEYS.permissionLevel, file));
    }

    private static <T> T of(ConfigValue<T> key, @Nullable Config file) {
        return file != null ? key.getRaw(file, key.getPath(), key::getDefault) : key.getDefault();
    }

    /** ファイルの項目。説明は運営が読むので英語で、既定と範囲は NeoForge が書き足す。 */
    private static final class Keys {
        final IntValue maxPages, idleMinutes, maxPagesPerPlayer, maxTemplateStates, actionIntervalMs, pagesAtOnce, reach,
                entityIntervalTicks, entityRadius, maxEntities, permissionLevel;
        final BooleanValue entityValues;

        Keys(ModConfigSpec.Builder b) {
            b.push("pages");
            maxPages = b.comment("How many HTML pages shared by players the server keeps. Over this, it closes the unused ones first.")
                    .defineInRange("maxPages", 256, 16, 4096);
            idleMinutes = b.comment("Minutes before the server closes an HTML page that nobody views and nothing updates.")
                    .defineInRange("idleMinutes", 10, 1, 1440);
            maxPagesPerPlayer = b.comment("How many UIs that belong to one player only can stay open for that player. Over this, the oldest is closed.")
                    .defineInRange("maxPagesPerPlayer", 64, 8, 1024);
            maxTemplateStates = b.comment("How many states of client templates the server keeps when no block owns them. Over this, it closes the ones that nobody views, oldest first.")
                    .defineInRange("maxTemplateStates", 4096, 256, 65536);
            b.pop().push("input");
            actionIntervalMs = b.comment("Milliseconds between two actions (clicks, typed text) on one UI, on average. Short bursts still pass.")
                    .defineInRange("actionIntervalMs", 30, 10, 1000);
            pagesAtOnce = b.comment("How many UIs one player can use at full speed at the same time.")
                    .defineInRange("pagesAtOnce", 3, 1, 16);
            reach = b.comment("Blocks from which a player can use a screen in the world.")
                    .defineInRange("reach", 12, 8, 64);
            b.pop().push("entities");
            entityValues = b.comment("Send the values of creatures and blocks (health, progress, ...) that HUDs and boards over creatures ask for.")
                    .define("sendValues", true);
            entityIntervalTicks = b.comment("Ticks between two updates of these values.")
                    .defineInRange("intervalTicks", 5, 1, 100);
            entityRadius = b.comment("How far, in blocks, a page can ask for the creatures around a player.")
                    .defineInRange("radius", 64, 8, 128);
            maxEntities = b.comment("How many of the nearest creatures of each kind the server reads for one player.")
                    .defineInRange("maxEntities", 128, 1, 128); // 上限は EntityValuesS2CPacket に入る数
            b.pop().push("commands");
            permissionLevel = b.comment("Permission level for /ef and /enderframe. Command blocks have level 2. Functions of data packs always work.")
                    .defineInRange("permissionLevel", MIN_PERMISSION, MIN_PERMISSION, 4);
            b.pop();
        }
    }
}
