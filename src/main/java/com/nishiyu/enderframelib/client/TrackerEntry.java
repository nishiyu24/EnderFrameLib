package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.Element;

/** セッションの追跡表示（設定とテンプレート。M4-6a で {@code WebHudRenderer} の入れ子の型から出した。{@link HudBindings}）。 */
public final class TrackerEntry {
    public final TrackerTemplateConfig config;
    /** 雛形（結んだ時の要素のコピー。文書の外）。 */
    public final Element templateNode;

    public TrackerEntry(TrackerTemplateConfig config, Element templateNode) {
        this.config = config;
        this.templateNode = templateNode;
    }
}
