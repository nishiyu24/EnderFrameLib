package com.nishiyu.enderframelib.client;

import java.util.ArrayList;
import java.util.List;

/** エンティティの追跡表示の設定（{@code data-tracker}。M4-6a で {@code WebHudRenderer} の入れ子の型から出した。{@link HudBindings}）。 */
public final class TrackerTemplateConfig {
    public double radius = 24.0;
    public double yOffset = 0.8;
    public String targetType = "living";
    public List<String> requireNbt = new ArrayList<>();
}
