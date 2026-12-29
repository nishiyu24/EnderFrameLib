package com.nishiyu.enderframelib.config;

import com.nishiyu.enderframelib.api.config.ConfigEntry;
import com.nishiyu.enderframelib.api.config.EnderConfig;

/**
 * この MOD の設定（遊ぶ人の設定。Mods → EnderFrameLib → Config）。使うのは {@link #CURRENT} だけで、試験は別の実体で確かめる。専用サーバーでも
 * 読み込むので、クライアントの型を参照しない。
 */
@EnderConfig(
        fileName = "enderframelib",
        title = "EnderFrameLib Engine Settings",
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
            label = "Web UI Zoom (%)",
            description = "Page zoom for full-screen Web UIs, like a browser's zoom. The CSS viewport is the window size divided by (OS display scale x zoom), so larger windows show more content.",
            min = 25,
            max = 300,
            step = 5,
            slider = true
    )
    public volatile int uiZoomPercent = 100;

    @ConfigEntry(
            category = "Rendering",
            label = "Prepare Pages at Startup",
            description = "Load the page engine while the game starts, so that the first page opens without a freeze. Turn this off only if startup itself is a problem. Takes effect at the next start."
    )
    public volatile boolean prepareAtStartup = true;

    @ConfigEntry(
            category = "Rendering",
            label = "Page Memory (MB)",
            description = "Pixel memory for all open pages, mostly on the graphics card. When pages need more, pages out of sight are closed first and load again when you look back. If that is not enough, screens that look small fade out until there is room. Screens that look big are always drawn, even above this value. Lower it on a computer with little graphics memory. /ef debug shows the current use.",
            min = 128,
            max = 4096,
            step = 128,
            slider = true
    )
    public volatile int pageMemoryMb = 512;

    @ConfigEntry(
            category = "Interaction",
            label = "Enable Default UI Sounds",
            description = "Play standard click sounds when interacting with buttons, selects, and toggles."
    )
    public volatile boolean enableDefaultUiSounds = true;

    @ConfigEntry(
            category = "Interaction",
            label = "Scroll Speed Multiplier",
            description = "Sensitivity multiplier for mouse wheel scrolling inside overflow:auto/scroll containers.",
            min = 10,
            max = 100,
            step = 5,
            slider = true
    )
    public volatile int scrollSensitivity = 30;

    @ConfigEntry(
            category = "World Screens",
            label = "Repaints per Second",
            description = "How often a page that keeps moving is drawn again on blocks, holograms and items, videos included. Auto is 30, or what the mod chose for its screen. The other values are upper limits: lower ones save the graphics card, higher ones look smoother."
    )
    public volatile WorldRepaints worldRepaints = WorldRepaints.AUTO;

    @ConfigEntry(
            category = "World Screens",
            label = "Sharpness",
            description = "Auto opens detailed pages at 1x and makes them 2x when you look closely. 1x never does that: it saves graphics memory, but small text is blurred up close. 2x is always sharp. A page that is already open at 2x stays so until it loads again."
    )
    public volatile WorldSharpness worldSharpness = WorldSharpness.AUTO;

    @ConfigEntry(
            category = "World Screens",
            label = "Distance (blocks)",
            description = "How far away pages on blocks and holograms are drawn. At 64, the highest value, distance does not matter: a page is drawn for as long as it looks big enough to make out, and fades out when it gets too small. Lower values hide every page beyond that distance.",
            min = 16,
            max = FULL_DISTANCE,
            step = 8,
            slider = true
    )
    public volatile int worldDistance = FULL_DISTANCE;

    @ConfigEntry(
            category = "HUD",
            label = "Show HUD Pages",
            description = "Draw the HUD pages of mods and servers, and their boards over creatures. A key can switch this too: Options, Controls, Key Binds, EnderFrameLib (no key is set at first)."
    )
    public volatile boolean showHud = true;

    @ConfigEntry(
            category = "HUD",
            label = "Boards over Creatures",
            description = "The most boards one HUD page shows over creatures at once. The nearest creatures come first.",
            min = 4,
            max = 64,
            step = 4,
            slider = true
    )
    public volatile int trackerLimit = 64;

    // 旧キー名 allowExternalMedia は既定 true だったため、既存の設定ファイルでは
    // 利用者が明示していなくても true が残っている。キー名を変えて既定 false を一度
    // 適用し、外部メディアを使う場合は改めて明示的に有効化してもらう。
    @ConfigEntry(
            category = "Media",
            label = "Allow External Web Media",
            description = "Allow downloading and rendering images/videos from public HTTP/HTTPS URLs. Disabled by default: only mod:/mc: media works until this is enabled. To allow single sites instead of all, use the Allow buttons at the top of this screen (they appear once a page has tried to use a blocked site) or list the sites in Allowed Media Domains."
    )
    public volatile boolean enableExternalWebMedia = false;

    @ConfigEntry(
            category = "Media",
            label = "Allowed Media Domains",
            description = "Comma-separated hostnames (subdomains included) allowed for external media. Leave empty to allow any public host while external media is enabled. When using yt-dlp, include youtube.com (or youtu.be) and the resolved media host (for example googlevideo.com). The yt-dlp binary itself is fetched from the official GitHub release separately, so GitHub does not need to be listed here. Loopback/LAN/link-local addresses are blocked while Block Private Network Media is enabled."
    )
    public volatile String allowedMediaDomains = "";

    @ConfigEntry(
            category = "Media",
            label = "Block Private Network Media",
            description = "Refuse to connect to loopback, LAN, link-local, carrier-grade NAT, and other non-public addresses. Keep enabled to prevent server-side request forgery (SSRF)."
    )
    public volatile boolean blockPrivateNetworkAccess = true;

    @ConfigEntry(
            category = "Media",
            label = "Max Video Stream (MB)",
            description = "Videos are streamed through a loopback relay and are never saved to disk. This limits the size of each relayed response (range); increase it for long or high-bitrate videos.",
            min = 1,
            max = 4096,
            slider = true
    )
    public volatile int maxVideoDownloadMb = 512;

    @ConfigEntry(
            category = "Media",
            label = "Enable YouTube Playback (yt-dlp)",
            description = "Allow EnderFrameLib to download the official yt-dlp executable from GitHub (SHA-256 verified) and run it to resolve YouTube video streams. Requires Allow External Web Media. While this is on, EnderFrameLib looks for a newer official release when the game starts (at most once a day) and when a video cannot be read, and replaces the old one. A yt-dlp you put in <game dir>/enderframelib/ yourself is used as it is and never replaced. Only YouTube URLs are passed to the program."
    )
    public volatile boolean allowYtDlp = false;

    @ConfigEntry(
            category = "Media",
            label = "Media Volume (%)",
            description = "Loudness of videos on pages. The Master Volume and the Jukebox/Note Blocks volume of Minecraft apply as well.",
            min = 0,
            max = 100,
            step = 5,
            slider = true
    )
    public volatile int mediaVolume = 100;

    /** 世界の頁を描く距離: ホログラムが決めた距離 {@code own}（決めていなければ無限大）を、設定の距離で切る。一番大きい値なら切らない。 */
    public double drawDistance(double own) {
        return worldDistance >= FULL_DISTANCE ? own : Math.min(own, worldDistance);
    }
}
