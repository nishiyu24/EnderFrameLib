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

/** スクリプトの手引き（{@code docs/kubejs.html}）と、スクリプトから呼べる口が、過不足なく合う（EF12-2）。 */
class KubeGuideTest {
    /** 手引きの中の名前と、その型。クライアントのスクリプトの節では、同じ名前が別の型を指す（EF12-4）。 */
    private static final Map<String, List<Class<?>>> SERVER = Map.of("EnderFrame", List.of(ServerPages.class), "menu", List.of(ScriptMenu.class), "slot", List.of(ScriptSlot.class),
            "page", List.of(ServerScriptPage.class, ScriptPage.class), "event", List.of(PageAction.class));
    private static final Map<String, List<Class<?>>> CLIENT = Map.of("EnderFrame", List.of(ClientPages.class), "page", List.of(ClientScriptPage.class, ScriptPage.class),
            "event", List.of(PageAction.class), "file", List.of(PickedFile.class));
    /** {@code KubeEvent} の口と、ページの話でない出来事（コマンドとブロックの登録・ログイン）の口。 */
    private static final Set<String> OF_OTHERS = Set.of("cancel", "register", "create", "has", "get", "keys", "values");

    private static String guide() throws IOException {
        return Files.readString(Path.of("docs/kubejs.html")).replace("\r\n", "\n").replace("&quot;", "\"").replace("&#x27;", "'").replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&");
    }

    /** 手引きのうち、クライアントのスクリプトの節（{@code client}）か、それ以外。 */
    private static String guide(boolean client) throws IOException {
        String all = guide();
        int start = all.indexOf("<h2 id=\"section-8\">Pages without the server"), end = all.indexOf("<h2 id=\"section-9\">");
        assertTrue(start > 0 && end > start, "クライアントのスクリプトの節");
        return client ? all.substring(start, end) : all.substring(0, start) + all.substring(end);
    }

    private static Set<String> names(List<Class<?>> types) { return types.stream().flatMap(type -> names(type).stream()).collect(Collectors.toCollection(TreeSet::new)); }

    /** スクリプトから見える名前。{@code getPlayers} は {@code players}、{@code isClosed} は {@code closed}。 */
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
        for (boolean client : new boolean[] {false, true}) {
            String text = guide(client);
            (client ? CLIENT : SERVER).forEach((name, types) -> {
                Set<String> known = names(types);
                List<String> wrong = uses(text, "\\b" + name + "\\.(\\w+)").filter(used -> !known.contains(used) && !(name.equals("event") && OF_OTHERS.contains(used))).distinct().toList();
                assertEquals(List.of(), wrong, name + " に無い名前（クライアントのスクリプト " + client + "）");
            });
        }
        assertEquals(Set.of("opened", "closed", "valueChanged", "action"), uses(guide(), "EnderFrameEvents\\.(\\w+)").collect(Collectors.toSet()));
    }

    @Test
    @DisplayName("スクリプトから呼べる口は、全て手引きにある")
    void everyMethodIsInTheGuide() throws IOException {
        String text = guide();
        SERVER.forEach((name, types) -> {
            List<String> missing = names(types).stream().filter(method -> !Pattern.compile("\\." + method + "\\b").matcher(text).find()).toList();
            assertEquals(List.of(), missing, name + " の、手引きに無い口");
        });
        String client = guide(true);
        for (Class<?> types : List.of(ClientPages.class, ClientScriptPage.class, PickedFile.class)) {
            Set<String> own = names(types);
            own.removeAll(names(ScriptPage.class)); // サーバーのスクリプトのページと同じ口は、上で見た
            for (String method : own) assertTrue(Pattern.compile("[.>]" + method + "\\b").matcher(client).find(), types + " の " + method + " が、クライアントのスクリプトの節に無い");
        }
        for (Class<?> event : List.of(PageOpened.class, PageClosed.class, PageValues.class)) {
            for (String method : names(event)) assertTrue(Pattern.compile("event\\." + method + "\\b").matcher(text).find(), event.getSimpleName() + "." + method + " が手引きに無い");
        }
    }

    @Test
    @DisplayName("クライアントのスクリプトのサンプルは、実機で確かめているスクリプトと同じ")
    void theClientSamplesAreTheTestedOnes() throws IOException {
        String text = guide(true).replace("mypack:", "kubetest:");
        for (String file : List.of("startup_scripts/keys.js", "client_scripts/journal.js", "client_scripts/depth.js", "assets/kubetest/enderframe_ui/journal.html")) {
            assertTrue(text.contains(Files.readString(Path.of("src/devTest/kubejs", file)).replace("\r\n", "\n").strip()), file);
        }
    }
}
