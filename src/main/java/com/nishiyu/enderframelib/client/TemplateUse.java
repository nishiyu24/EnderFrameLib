package com.nishiyu.enderframelib.client;

import io.github.bulixengine.web.Element;

import java.util.regex.Pattern;

/**
 * HUD と追跡表示の雛形が使う値（EF3-3）。使わない値は集めない: 効果の残り時間は毎 tick 変わるので、集めるだけで書き直しになる。
 *
 * @param effects   効果の一覧（{@code active_effects}）
 * @param durations 効果の残り時間（{@code duration}）
 * @param variables テンプレート変数（{@code {{@名前}}}）
 */
public record TemplateUse(boolean effects, boolean durations, boolean variables) {
    private static final Pattern VARIABLE = Pattern.compile("\\{\\{\\s*@");

    static TemplateUse of(Element template) {
        String html = template.getOuterHTML();
        return new TemplateUse(html.contains("active_effects"), html.contains("duration"), VARIABLE.matcher(html).find());
    }
}
