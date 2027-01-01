package com.nishiyu.enderframelib.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.api.ItemText;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 候補が 2 つ以上あるアイテムの文字（EF14-1）: 分け方・替わる順・長さの上限。本物のタグと材料は {@code RecipeTextGameTest}。 */
class ItemChoicesTest {
    /** 番 0 からの {@code count} 回に見せるもの。 */
    private static List<String> shown(String text, int count) { return IntStream.range(0, count).mapToObj(turn -> ItemChoices.at(text, turn)).toList(); }

    @Test
    @DisplayName("並べた順に 1 つずつ見せ、終わりまで行ったら初めに戻る。1 つだけなら、いつもそれ")
    void oneAfterTheOther() {
        assertEquals(List.of("minecraft:coal", "minecraft:charcoal*2", "minecraft:coal"), shown(" minecraft:coal | minecraft:charcoal*2 ", 3));
        assertEquals("minecraft:charcoal", ItemChoices.at("minecraft:coal|minecraft:charcoal", -1), "時刻が負でも");
        assertEquals(List.of("minecraft:coal", "minecraft:coal"), shown("minecraft:coal", 2));
        assertEquals(List.of("", ""), shown("", 2));
        assertEquals(List.of("", ""), shown("|", 2));
        assertEquals(List.of(3L, 3L, 4L), List.of(ItemChoices.turn(3000), ItemChoices.turn(3999.9), ItemChoices.turn(4000)));
    }

    @Test
    @DisplayName("アイテムの名前の中の | と括弧と引用符では分けない")
    void namesAreNotTakenApart() {
        String named = "minecraft:oak_sign[minecraft:custom_name='\"a|b ]\\\\\" \\' | {\"',minecraft:custom_data={a:[\"|\"],b:{c:'|'}}]*2";
        assertEquals(List.of(named), ItemChoices.of(named));
        assertEquals(List.of("minecraft:stone*3", named, "minecraft:dirt"), ItemChoices.of("minecraft:stone*3|" + named + "|minecraft:dirt"));
        assertEquals(List.of("it's", "b"), ItemChoices.of("it's|b"), "括弧の外の引用符は、ただの文字");
        assertEquals(List.of("a[", "b"), List.of(ItemChoices.split("a[").getFirst(), ItemChoices.split("b]|c").getFirst().replace("]", "")), "閉じない括弧でも止まらない");
    }

    @Test
    @DisplayName("タグは中のアイテムに開く。中身が替われば、次の番から従う")
    void tagsAreOpened() {
        List<String> inside = new ArrayList<>(List.of("test:one", "test:two"));
        ItemChoices.Memory memory = new ItemChoices.Memory(tag -> tag.toString().equals("test:fuel") ? inside : List.of());
        String text = "m:stick|#test:fuel*4|#test:none";
        assertEquals(List.of("m:stick", "test:one*4", "test:two*4"), memory.of(text, 10));
        inside.removeFirst();
        assertEquals(List.of("m:stick", "test:one*4", "test:two*4"), memory.of(text, 10), "同じ番の間は、作り直さない");
        assertEquals(List.of("m:stick", "test:two*4"), memory.of(text, 11));
        assertEquals(List.of("m:stick"), memory.of(" m:stick ", 11));
        for (String wrong : List.of("#Not A Name", "#a:b:c")) assertEquals(List.of(), ItemChoices.of(wrong, tag -> List.of("test:one")), wrong);
    }

    @Test
    @DisplayName("並べた文字にも長さの上限がある。入らない候補は落とし、同じ候補は 1 度だけ")
    void theLengthHasALimit() {
        String big = "a".repeat(ItemText.MAX_LENGTH - 10);
        String text = ItemText.join(List.of(big, "b".repeat(50), "", "stone", "stone"));
        assertEquals(List.of(big, "stone"), ItemChoices.of(text));
        assertTrue(text.length() <= ItemText.MAX_LENGTH, "長さ " + text.length());
        assertEquals("", ItemText.join(List.of()));
        assertEquals(ItemText.MAX_LENGTH, ItemText.join(List.of("c".repeat(ItemText.MAX_LENGTH), "d")).length(), "ちょうどは入る");
    }
}
