package com.nishiyu.enderframelib.client.template;

import com.nishiyu.enderframelib.resource.SourcedText;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * クライアントのテンプレート（id と HTML）。セッションは {@code SessionContext#loadTemplate} で HTML をビューに読ませる（M6f-7E。以前は解析した
 * 内部の木と CSS を持ち、木をコピーしてビューへ入れていた）。
 *
 * @param file 読んだファイルを読み直す口（MOD が Java で渡したものなら null）
 */
public record ClientTemplate(String templateId, SourcedText page, @Nullable Supplier<@Nullable String> file) {
    public ClientTemplate {
        Objects.requireNonNull(templateId, "templateId cannot be null");
        Objects.requireNonNull(page, "page cannot be null");
    }

    public String html() { return page.text(); }
}
