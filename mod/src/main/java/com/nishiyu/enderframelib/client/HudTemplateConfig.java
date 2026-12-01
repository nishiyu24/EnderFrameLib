package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.core.dom.node.HtmlNode;

import java.util.ArrayList;
import java.util.List;

/** セッションの HUD テンプレートの結び（{@code data-hud}。M4-6a で {@code WebHudRenderer} の入れ子の型から出した。{@link HudBindings}）。 */
public final class HudTemplateConfig {
    public String containerId;
    public String origDisplay;
    public HtmlNode templateRoot;
    public List<String> requireNbt = new ArrayList<>();
}
