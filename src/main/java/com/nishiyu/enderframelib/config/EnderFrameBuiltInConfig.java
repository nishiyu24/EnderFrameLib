package com.nishiyu.enderframelib.config;

import com.nishiyu.enderframelib.api.config.ConfigEntry;
import com.nishiyu.enderframelib.api.config.EnderConfig;

/**
 * この MOD の設定（プレイヤーの設定。Mods → EnderFrameLib → Config）。画面に出す文は言語ファイルの {@code enderframelib.configuration.*}。使うのは {@link #CURRENT} だけで、試験は別のエンティティで確かめる。専用サーバーでも
 * 読み込むので、クライアントの型を参照しない。
 */
@EnderConfig(
        fileName = "enderframelib",
        theme = "enderframelib:dark.css"
)
public class EnderFrameBuiltInConfig {
    /** 設定ファイルと設定の画面が書き、描画・入力・メディアが読む値。 */
    public static final EnderFrameBuiltInConfig CURRENT = new EnderFrameBuiltInConfig();

    /** {@link #worldDistance} の一番大きい値。距離では切らず、見かけの大きさだけで決める。 */
    static final int FULL_DISTANCE = 64;

    // 設定値はリフレクションで書き込まれ、レンダースレッドなど別のスレッドから読まれる。
    // volatile でないと読み側に happens-before の保証が無い（EnderConfigManager の Javadoc 参照）

    @ConfigEntry(
            category = "Rendering",
            min = 25,
            max = 300,
            step = 5,
            slider = true
    )
    public volatile int uiZoomPercent = 100;

    @ConfigEntry(category = "Rendering")
    public volatile boolean pageZoom = true;

    @ConfigEntry(category = "Rendering")
    public volatile boolean prepareAtStartup = true;

    @ConfigEntry(
            category = "Rendering",
            min = 128,
            max = 4096,
            step = 128,
            slider = true
    )
    public volatile int pageMemoryMb = 512;

    @ConfigEntry(category = "Interaction")
    public volatile boolean enableDefaultUiSounds = true;

    @ConfigEntry(
            category = "Interaction",
            min = 10,
            max = 100,
            step = 5,
            slider = true
    )
    public volatile int scrollSensitivity = 30;

    @ConfigEntry(category = "World Screens")
    public volatile WorldRepaints worldRepaints = WorldRepaints.AUTO;

    @ConfigEntry(category = "World Screens")
    public volatile WorldSharpness worldSharpness = WorldSharpness.AUTO;

    @ConfigEntry(
            category = "World Screens",
            min = 16,
            max = FULL_DISTANCE,
            step = 8,
            slider = true
    )
    public volatile int worldDistance = FULL_DISTANCE;

    @ConfigEntry(category = "HUD")
    public volatile boolean showHud = true;

    @ConfigEntry(category = "HUD")
    public volatile boolean hudInFront = true;

    @ConfigEntry(
            category = "HUD",
            min = 4,
            max = 64,
            step = 4,
            slider = true
    )
    public volatile int trackerLimit = 64;

    // 旧キー名 allowExternalMedia は既定 true だったため、既存の設定ファイルでは
    // 利用者が明示していなくても true が残っている。キー名を変えて既定 false を一度
    // 適用し、外部メディアを使う場合は改めて明示的に有効化してもらう。
    @ConfigEntry(category = "Media")
    public volatile boolean enableExternalWebMedia = false;

    @ConfigEntry(category = "Media")
    public volatile String allowedMediaDomains = "";

    @ConfigEntry(category = "Media")
    public volatile boolean blockPrivateNetworkAccess = true;

    @ConfigEntry(
            category = "Media",
            min = 1,
            max = 4096,
            slider = true
    )
    public volatile int maxVideoDownloadMb = 512;

    @ConfigEntry(category = "Media")
    public volatile boolean allowYtDlp = false;

    @ConfigEntry(
            category = "Media",
            min = 0,
            max = 100,
            step = 5,
            slider = true
    )
    public volatile int mediaVolume = 100;

    @ConfigEntry(category = "Developer Tools")
    public volatile boolean developerMode = false;

    /** ワールドのページを描く距離: ホログラムが決めた距離 {@code own}（決めていなければ無限大）を、設定の距離で切る。一番大きい値なら切らない。 */
    public double drawDistance(double own) {
        return worldDistance >= FULL_DISTANCE ? own : Math.min(own, worldDistance);
    }
}
