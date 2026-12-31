package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.Element;

import java.util.List;

/** セッションの HUD テンプレートの結び（{@code data-hud}。M4-6a で {@code WebHudRenderer} の入れ子の型から出した。{@link HudBindings}）。 */
public final class HudTemplateConfig {
    /** HUD の器（文書の要素。論理の側だけが触る）。 */
    public Element container;
    public String origDisplay;
    /** 結んだ時の器のコピー（子が雛形。文書の外）。 */
    public Element templateRoot;
    /** サーバーに頼む NBT のパス。 */
    public List<String> requireNbt = List.of();
    public TemplateUse use = new TemplateUse(false, false, false);
}
