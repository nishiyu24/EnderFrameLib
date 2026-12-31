package com.nishiyu.enderframelib.dom;

import io.github.bulixengine.web.Element;
import io.github.bulixengine.web.HTMLTemplateElement;

import java.util.List;

/**
 * {@link Declarations#scan} が見つけた MOD の宣言（{@code data-bind}＋{@code data-channel}・{@code data-list}・{@code data-hud}・
 * {@code data-tracker}）の受け手。M6f-7D でエンジンの内部の {@code DeclarativeBindings.Handler} から MOD へ移した。
 */
public interface DeclarationSink {
    /** pub/sub のチャンネル {@code channel} の値 {@code path} を要素 {@code el} の {@code targetAttr}（{@code text} なら中身の文字）へコピーする。 */
    void bindData(Element el, String channel, String path, String targetAttr);

    /** チャンネル {@code channel} の一覧を、{@code template} の行で {@code el} へ仮想リストとして並べる。 */
    void bindVirtualList(Element el, String channel, HTMLTemplateElement template, int itemW, int itemH);

    /** 要素 {@code el} を照準の先の HUD の器にする（中身が雛形）。 */
    void bindHud(Element el, String origDisplay, List<String> requireNbt);

    /** 要素 {@code el} を追跡表示の雛形にする。 */
    void bindTracker(Element el, double radius, double yOffset, String targetType, List<String> requireNbt);
}
