package com.nishiyu.enderframelib.client;

import io.github.bulixengine.core.dom.node.HtmlNode;

import java.util.List;

/**
 * セッションの HUD テンプレートと追跡表示の結び（M4-6a。以前は描画の {@code WebHudRenderer} が持ち、セッション {@link SessionContext} が描画の
 * パッケージを呼んでいた）。結びはセッションが持ち、サーバーへの購読の送り直しの要求だけをここに立てる。描画の {@code WebHudRenderer} は
 * {@link #takeSubscriptionSync()} で要求を受け取って送る。
 */
public final class HudBindings {
    /** HUD・追跡表示の結びが変わったので、サーバーへの購読を送り直す。 */
    private static final java.util.concurrent.atomic.AtomicBoolean pendingSubscriptionSync = new java.util.concurrent.atomic.AtomicBoolean();

    private HudBindings() {
    }

    /** サーバーへの購読を次の描画で送り直す。 */
    public static void requestSubscriptionSync() {
        pendingSubscriptionSync.set(true);
    }

    /** 送り直しの要求があったか（読むと下ろす）。 */
    public static boolean takeSubscriptionSync() {
        return pendingSubscriptionSync.getAndSet(false);
    }

    /** セッションに HUD テンプレートを結ぶ。 */
    static void bindHud(SessionContext session, String containerId, String origDisplay, HtmlNode templateRoot, List<String> requireNbt) {
        HudTemplateConfig config = new HudTemplateConfig();
        config.containerId = containerId;
        config.origDisplay = origDisplay;
        config.templateRoot = templateRoot.cloneNode(true); // 器は写すたびに子を入れ替えるので、結んだ時の中身を写しで持つ
        config.requireNbt.addAll(requireNbt);
        session.setHudConfig(config);
        session.setLastHudData(null);
        requestSubscriptionSync();
    }

    /** セッションに追跡表示を結ぶ。 */
    static void bindTracker(SessionContext session, HtmlNode templateNode, double radius, double yOffset, String targetType, List<String> requireNbt) {
        TrackerTemplateConfig config = new TrackerTemplateConfig();
        config.radius = radius;
        config.yOffset = yOffset;
        config.targetType = targetType;
        config.requireNbt.addAll(requireNbt);
        session.setTrackerEntry(new TrackerEntry(config, templateNode));
        requestSubscriptionSync();
    }
}
