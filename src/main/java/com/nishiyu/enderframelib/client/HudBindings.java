package com.nishiyu.enderframelib.client;

import com.nishiyu.enderframelib.network.TrackedKind;
import io.github.bulixengine.web.Element;

import java.util.List;

/** セッションの HUD テンプレートと追跡表示の結び（論理の側）。結びはセッションが持ち、描画の側がそれを読む。 */
final class HudBindings {
    private HudBindings() {
    }

    /** セッションに HUD テンプレートを結ぶ。 */
    static void bindHud(SessionContext session, Element container, String origDisplay, List<String> requireNbt) {
        HudTemplateConfig config = new HudTemplateConfig();
        config.container = container;
        config.origDisplay = origDisplay;
        config.templateRoot = (Element) container.cloneNode(true); // 器は写すたびに子を入れ替えるので、結んだ時の中身を写しで持つ
        config.use = TemplateUse.of(container);
        config.requireNbt = paths(requireNbt);
        session.setHudConfig(config);
        session.setLastHudData(null);
    }

    /** セッションに追跡表示を結ぶ。 */
    static void bindTracker(SessionContext session, Element templateNode, double radius, double yOffset, String targetType, List<String> requireNbt) {
        TrackerTemplateConfig config = new TrackerTemplateConfig();
        config.radius = radius;
        config.yOffset = yOffset;
        config.kind = TrackedKind.named(targetType);
        config.use = TemplateUse.of(templateNode);
        config.requireNbt = paths(requireNbt);
        session.setTrackerEntry(new TrackerEntry(config, (Element) templateNode.cloneNode(true)));
    }

    /** サーバーと同じ書き方に直す（{@code nbt.Health} と書いても {@code Health}）。 */
    private static List<String> paths(List<String> written) {
        return written.stream().map(String::trim).map(p -> p.startsWith("nbt.") ? p.substring(4) : p).filter(p -> !p.isEmpty()).distinct().toList();
    }
}
