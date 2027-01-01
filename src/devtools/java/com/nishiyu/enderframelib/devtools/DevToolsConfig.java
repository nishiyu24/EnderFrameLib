package com.nishiyu.enderframelib.devtools;

import com.nishiyu.enderframelib.api.config.ConfigEntry;
import com.nishiyu.enderframelib.api.config.EnderConfig;
import com.nishiyu.enderframelib.resource.McResources;

/** DevTools の設定（Mods → EnderFrameLib DevTools → Config）。文は言語ファイルの {@code enderframelib_devtools.configuration.*}。 */
@EnderConfig(fileName = DevTools.MODID)
public final class DevToolsConfig {
    /** 設定ファイルと設定の画面が書き、パネルが読む値。 */
    public static final DevToolsConfig CURRENT = new DevToolsConfig();
    /** {@link #panelTheme} の、パネルの初めの見た目。 */
    public static final String OWN = "devtools";

    /** F12 のパネルのテーマ（EF15-3）。初めの見た目か、組み込みのテーマの名前（{@link McResources#THEMES} と同じ並び）。 */
    @ConfigEntry(category = "Panel", options = {OWN, "dark", "light", "vanilla", "stone", "oak", "copper", "nether", "ender", "brass", "slate", "forest", "paper", "blueprint", "terminal", "sakura", "contrast"})
    public volatile String panelTheme = OWN;

    /** パネルのページが読む CSS の名前。設定ファイルに知らない名前があれば、初めの見た目。 */
    public String panelStyle() {
        String theme = panelTheme;
        return McResources.THEMES.contains(theme) ? "enderframelib:" + theme + ".css" : "panel.css";
    }
}
