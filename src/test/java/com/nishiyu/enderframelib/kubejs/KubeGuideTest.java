package com.nishiyu.enderframelib.kubejs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** 台本の手引き（{@code docs/kubejs.html}）と、台本から呼べる口が、過不足なく合う（EF12-2）。 */
class KubeGuideTest {
    /** 手引きの中の名前と、その型。 */
    private static final Map<String, Class<?>> NAMED = Map.of("EnderFrame", ScriptPages.class, "menu", ScriptMenu.class, "slot", ScriptSlot.class,
            "page", ScriptPage.class, "event", PageAction.class);
    /** {@code KubeEvent} の口と、頁の話でない出来事（コマンドの登録・ログイン）の口。 */
    private static final Set<String> OF_OTHERS = Set.of("cancel", "register", "has", "get", "keys", "values");

    private static String guide() throws IOException {
        return Files.readString(Path.of("docs/kubejs.html")).replace("&quot;", "\"").replace("&#x27;", "'").replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&");
    }

    /** 台本から見える名前。{@code getPlayers} は {@code players}、{@code isClosed} は {@code closed}。 */
    private static Set<String> names(Class<?> type) {
        return Arrays.stream(type.getDeclaredMethods()).filter(m -> Modifier.isPublic(m.getModifiers()) && !Modifier.isStatic(m.getModifiers()) && !m.isSynthetic())
                .map(Method::getName).filter(name -> !name.equals("toString"))
                .map(name -> name.replaceFirst("^(?:get|is)(?=[A-Z])", "")).map(name -> Character.toLowerCase(name.charAt(0)) + name.substring(1))
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static Stream<String> uses(String text, String pattern) { return Pattern.compile(pattern).matcher(text).results().map((MatchResult m) -> m.group(1)); }

    @Test
    @DisplayName("手引きが呼ぶ名前は、全てある")
    void everythingInTheGuideExists() throws IOException {
        String text = guide();
        NAMED.forEach((name, type) -> {
            Set<String> known = names(type);
            List<String> wrong = uses(text, "\\b" + name + "\\.(\\w+)").filter(used -> !known.contains(used) && !(name.equals("event") && OF_OTHERS.contains(used))).distinct().toList();
            assertEquals(List.of(), wrong, name + " に無い名前");
        });
        assertEquals(Set.of("opened", "closed", "valueChanged", "action"), uses(text, "EnderFrameEvents\\.(\\w+)").collect(Collectors.toSet()));
    }

    @Test
    @DisplayName("台本から呼べる口は、全て手引きにある")
    void everyMethodIsInTheGuide() throws IOException {
        String text = guide();
        NAMED.forEach((name, type) -> {
            List<String> missing = names(type).stream().filter(method -> !Pattern.compile("\\." + method + "\\b").matcher(text).find()).toList();
            assertEquals(List.of(), missing, name + " の、手引きに無い口");
        });
        for (Class<?> event : List.of(PageOpened.class, PageClosed.class, PageValues.class)) {
            for (String method : names(event)) assertTrue(Pattern.compile("event\\." + method + "\\b").matcher(text).find(), event.getSimpleName() + "." + method + " が手引きに無い");
        }
    }
}
