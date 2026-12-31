package com.nishiyu.enderframelib.devtools.page;

/**
 * 規則と、その書いてある所（EF13-1）。
 *
 * @param sheet 書いてある本文
 * @param index 本文の中の、何番目の規則か（0 から）
 * @param place 見せる場所（{@code ns:ui/shop.css:12}。どこか分からなければ空）
 * @param rule  規則の中身
 */
public record WrittenRule(SheetId sheet, int index, String place, CssRule rule) {
    /** 同じ所の同じ規則か（書き替えた後の中身とは比べない）。 */
    public boolean isAt(WrittenRule other) { return sheet.equals(other.sheet) && index == other.index; }

    /** 場所の決まっている {@code style="…"} でないもの（書き替えはページに出るが、ファイルへは書けない）か。 */
    public boolean nowhere() { return sheet.kind() == SheetId.Kind.ATTRIBUTE && sheet.index() < 0; }
}
