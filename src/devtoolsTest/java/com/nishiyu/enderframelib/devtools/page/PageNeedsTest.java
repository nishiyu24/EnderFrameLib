package com.nishiyu.enderframelib.devtools.page;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** ページが読む値の名前（EF13-13）。 */
class PageNeedsTest {
    @Test
    @DisplayName("文字・属性・条件・束縛・CSS の中の名前を、出てきた順に、1 度ずつ")
    void findsEveryPlaceThatReadsAValue() {
        assertEquals(List.of("size", "title", "price", "hp", "max", "bar", "icon", "danger", "open", "mode"), List.copyOf(PageNeeds.of("""
                <style>p { font-size: {{size}}px }</style><p title="{{title}}">{{ price }} {{title}}</p>
                <b data-if="hp > 0"></b><b data-show="!max"></b><i data-bind="style.width:bar, src:icon"></i><i data-class="red:danger, big:open"></i><i data-if="mode == 'a'"></i>
                """).keySet()));
    }

    @Test
    @DisplayName("一覧は、行の項目の名前つき。行の外の値とは混ざらない")
    void listsNameTheFieldsOfTheirRows() {
        assertEquals(Map.of("upgrades", Set.of("id", "look", "name", "cost", "parts"), "gold", Set.of(), "log", Set.of("text")), PageNeeds.of("""
                <div data-for="u in upgrades" data-row-key="id"><p class="{{u.look}}" data-if="u.cost > 5">{{u.name | i18n}} {{gold}} {{_index}}</p><i data-for="p in u.parts">{{p.id}}</i></div>
                <ul data-list="log"><template><li>{{text}}</li></template></ul>
                """));
    }

    @Test
    @DisplayName("ほかから決まる値は、足りない値ではない: 翻訳・テンプレート変数・欄・チャンネル・スクリプト")
    void leavesOutWhatOthersSet() {
        assertEquals(Map.of(), PageNeeds.of("""
                {{i18n:shop.title, name}} {{@lang}} {{'shop.title' | i18n}}<input data-model="search"><p data-channel="stats"><b data-bind="kills">{{deaths}}</b></p>
                <script>let a = "{{b}}";</script><!-- {{old}} -->
                """));
    }
}
