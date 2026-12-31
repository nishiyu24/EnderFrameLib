package com.nishiyu.enderframelib.network;

import io.netty.buffer.ByteBufUtil;
import net.minecraft.network.FriendlyByteBuf;
import org.jetbrains.annotations.Nullable;

/**
 * 「開く」パケットが運ぶページの元（EF8-2）。クライアントの資源にあるテンプレートの名前か、サーバーが持つ HTML の本文。
 * どちらも、値はサーバーの {@code UIState} が別に送る。
 *
 * @param templateId テンプレートの名前（HTML のページなら null）
 * @param html       HTML の本文（テンプレートなら空）
 * @param css        ページの {@code <link>} の先のうち、サーバーで読めた CSS（クライアントに無いことがある。無ければ空）
 * @param at         サーバーが読んだファイルの名前（ページの中の相対の名前は、ここから見る。ファイルでなければ null）
 */
public record PageContent(@Nullable String templateId, String html, String css, @Nullable String at) {
    private static final int MOST_NAME = 256;

    public static PageContent template(String templateId) {
        return new PageContent(templateId, "", "", null);
    }

    public static PageContent html(String html, String css, @Nullable String at) {
        return new PageContent(null, html, css, at);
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
            buf.writeUtf(templateId, MOST_NAME);
        } else {
            buf.writeUtf(html, WireLimit.TO_CLIENT.bytes());
            buf.writeUtf(css, WireLimit.TO_CLIENT.bytes());
            buf.writeUtf(at == null || at.length() > MOST_NAME ? "" : at, MOST_NAME);
        }
    }

    static PageContent read(FriendlyByteBuf buf) {
        if (buf.readBoolean()) return template(buf.readUtf(MOST_NAME));
        String html = buf.readUtf(WireLimit.TO_CLIENT.bytes()), css = buf.readUtf(WireLimit.TO_CLIENT.bytes()), at = buf.readUtf(MOST_NAME);
        return html(html, css, at.isEmpty() ? null : at);
    }
}
