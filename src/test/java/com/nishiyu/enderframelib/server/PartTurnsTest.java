package com.nishiyu.enderframelib.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.nishiyu.enderframelib.server.PartTurns.Part;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 頼まれた画像の切れを渡す順と量（EF11-5）。 */
class PartTurnsTest {
    private final PartTurns<String> turns = new PartTurns<>();
    private final Map<String, Integer> given = new HashMap<>();

    private void ask(String who, int parts) { for (int i = 0; i < parts; i++) turns.add(who, new Part("a.png", i)); }

    private void tick() {
        given.clear();
        turns.next((who, part) -> given.merge(who, 1, Integer::sum) > 0);
    }

    @Test
    @DisplayName("1 人には 1 tick に決まった数まで。頼んだ順に渡し、溜めすぎた分は受けない")
    void oneAskerIsLimited() {
        ask("a", 100);
        List<Integer> order = new ArrayList<>();
        for (int t = 0; !turns.isEmpty(); t++) {
            int before = order.size();
            turns.next((who, part) -> order.add(part.from()));
            assertTrue(order.size() - before <= PartTurns.EACH);
            assertTrue(t < 20);
        }
        assertEquals(java.util.stream.IntStream.range(0, PartTurns.MOST_WAITING).boxed().toList(), order);
    }

    @Test
    @DisplayName("大勢が一斉に頼んでも、1 tick の合計は決まっていて、全員が順に受け取る")
    void everyoneGetsATurn() {
        for (int p = 0; p < 50; p++) ask("p" + p, 20);
        Map<String, Integer> all = new HashMap<>();
        for (int t = 0; t < 4; t++) {
            tick();
            assertEquals(PartTurns.EVERYONE, given.values().stream().mapToInt(Integer::intValue).sum());
            given.forEach((who, n) -> all.merge(who, n, Integer::sum));
        }
        assertEquals(50, all.size());
        assertTrue(all.values().stream().allMatch(n -> n == 2 || n == 3), all.toString());
    }

    @Test
    @DisplayName("ファイルを読んでいる途中の人は次の tick に回し、ほかの人を待たせない。いなくなった人の分は捨てる")
    void waitingForAFileDoesNotBlockOthers() {
        ask("slow", 3);
        ask("b", 3);
        ask("gone", 3);
        turns.remove("gone");
        List<String> got = new ArrayList<>();
        turns.next((who, part) -> !who.equals("slow") && got.add(who));
        assertEquals(List.of("b", "b", "b"), got);
        assertFalse(turns.isEmpty());
        tick();
        assertEquals(Map.of("slow", 3), given);
    }
}
