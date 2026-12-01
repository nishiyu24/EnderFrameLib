package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.core.dom.node.HtmlNode;

/** セッションの追跡表示（設定とテンプレート。M4-6a で {@code WebHudRenderer} の入れ子の型から出した。{@link HudBindings}）。 */
public final class TrackerEntry {
    public final TrackerTemplateConfig config;
    public final HtmlNode templateNode;

    public TrackerEntry(TrackerTemplateConfig config, HtmlNode templateNode) {
        this.config = config;
        this.templateNode = templateNode;
    }
}
