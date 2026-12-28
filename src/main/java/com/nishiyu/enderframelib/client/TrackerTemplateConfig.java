package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.network.TrackedKind;

import java.util.List;

/** エンティティの追跡表示の設定（{@code data-tracker}。M4-6a で {@code WebHudRenderer} の入れ子の型から出した。{@link HudBindings}）。 */
public final class TrackerTemplateConfig {
    public double radius = 24.0;
    public double yOffset = 0.8;
    public TrackedKind kind = TrackedKind.LIVING;
    /** サーバーに頼む NBT のパス。 */
    public List<String> requireNbt = List.of();
    public TemplateUse use = new TemplateUse(false, false, false);
}
