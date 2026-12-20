package com.nishiyu.enderframelib.client.template;

import java.util.Objects;

/**
 * クライアントのテンプレート（id と HTML）。セッションは {@code SessionContext#loadTemplate} で HTML をビューに読ませる（M6f-7E。以前は解析した
 * 内部の木と CSS を持ち、木を写してビューへ入れていた）。
 */
public record ClientTemplate(String templateId, String html) {
    public ClientTemplate {
        Objects.requireNonNull(templateId, "templateId cannot be null");
        Objects.requireNonNull(html, "html cannot be null");
    }
}
