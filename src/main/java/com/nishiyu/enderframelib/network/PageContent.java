package com.nishiyu.enderframelib.network;

import io.netty.buffer.ByteBufUtil;
import net.minecraft.network.FriendlyByteBuf;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

/**
 * 「開く」パケットが運ぶ頁の元（EF8-2）。クライアントの資源にあるテンプレートの名前か、サーバーが持つ HTML の本文。
 * どちらも、値はサーバーの {@code UIState} が別に送る。
 *
 * @param templateId テンプレートの名前（HTML の頁なら null）
 * @param html       HTML の本文（テンプレートなら空）
 * @param css        頁の {@code <link>} の先のうち、サーバーで読めた CSS（クライアントに無いことがある。無ければ空）
 */
@ApiStatus.Internal
public record PageContent(@Nullable String templateId, String html, String css) {

    public static PageContent template(String templateId) {
        return new PageContent(templateId, "", "");
    }

    public static PageContent html(String html, String css) {
        return new PageContent(null, html, css);
    }

    public boolean isTemplate() {
        return templateId != null;
    }

    /** パケットに書く本文のバイト数（テンプレートは名前だけなので 0 とみなす）。 */
    public long bytes() {
        return isTemplate() ? 0 : (long) ByteBufUtil.utf8Bytes(html) + ByteBufUtil.utf8Bytes(css);
    }

    void write(FriendlyByteBuf buf) {
        buf.writeBoolean(isTemplate());
        if (isTemplate()) {
            buf.writeUtf(templateId, 256);
        } else {
            buf.writeUtf(html, WireLimit.TO_CLIENT.bytes());
            buf.writeUtf(css, WireLimit.TO_CLIENT.bytes());
        }
    }

    static PageContent read(FriendlyByteBuf buf) {
        if (buf.readBoolean()) return template(buf.readUtf(256));
        return html(buf.readUtf(WireLimit.TO_CLIENT.bytes()), buf.readUtf(WireLimit.TO_CLIENT.bytes()));
    }
}
