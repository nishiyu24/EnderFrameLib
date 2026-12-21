package com.nishiyu.enderframelib;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * MOD のパッケージの依存グラフと循環（SCC）。M6f-7T で :core の {@code testFixtures}（{@code PackageGraph}）への
 * 依存を外すため MOD 側に持つ。MOD 自身のパッケージ（{@value #BASE}）の依存を調べる。
 */
final class ModPackageGraph {
    private static final String BASE = "com.nishiyu.enderframelib.";
    private static final Pattern PACKAGE = Pattern.compile("^\\s*package\\s+([\\w.]+);", Pattern.MULTILINE);
    private static final Pattern IMPORT = Pattern.compile("^\\s*import\\s+(?:static\\s+)?([\\w.]+?)(?:\\.\\*)?;", Pattern.MULTILINE);
    private static final Pattern FQN = Pattern.compile(Pattern.quote(BASE) + "([a-z]\\w*(?:\\.[a-z]\\w*)*)(?:\\.[A-Z]\\w*)?");

    private ModPackageGraph() {}

    static Map.Entry<String, Set<String>> packageRefs(String src) {
        Matcher pm = PACKAGE.matcher(src);
        if (!pm.find()) return null;
        String ownPkg = pm.group(1);
        if (!ownPkg.startsWith(BASE) && !ownPkg.equals("com.nishiyu.enderframelib")) return null;
        String own = ownPkg.startsWith(BASE) ? ownPkg.substring(BASE.length()) : "";
        String body = ModRatchetSupport.stripCommentsAndStrings(src, false);
        Set<String> refs = new TreeSet<>();
        Matcher im = IMPORT.matcher(body);
        while (im.find()) {
            String name = im.group(1);
            if (!name.startsWith(BASE)) continue;
            String pkg = packageOf(name.substring(BASE.length()));
            if (!pkg.isEmpty()) refs.add(pkg);
        }
        Matcher fm = FQN.matcher(body.replaceAll("(?m)^\\s*(import|package)\\s[^;]*;", ""));
        while (fm.find()) refs.add(fm.group(1));
        refs.remove(own);
        return Map.entry(own, refs);
    }

    static String packageOf(String dotted) {
        StringBuilder sb = new StringBuilder();
        for (String part : dotted.split("[.]")) {
            if (part.isEmpty() || Character.isUpperCase(part.charAt(0))) break;
            if (sb.length() > 0) sb.append('.');
            sb.append(part);
        }
        return sb.toString();
    }

    static Map<String, Set<String>> graph(Path root) throws IOException {
        Map<String, Set<String>> g = new TreeMap<>();
        for (Path f : ModRatchetSupport.javaFiles(root)) {
            var e = packageRefs(Files.readString(f));
            if (e == null) continue;
            g.computeIfAbsent(e.getKey(), k -> new TreeSet<>()).addAll(e.getValue());
        }
        for (Set<String> refs : g.values()) refs.retainAll(g.keySet());
        return g;
    }

    static List<TreeSet<String>> cycles(Map<String, Set<String>> g) {
        Map<String, Integer> index = new HashMap<>(), low = new HashMap<>();
        Deque<String> stack = new ArrayDeque<>();
        Set<String> on = new TreeSet<>();
        List<TreeSet<String>> out = new ArrayList<>();
        int[] counter = {0};
        for (String v : g.keySet()) if (!index.containsKey(v)) strong(v, g, index, low, stack, on, counter, out);
        out.sort((a, b) -> a.first().compareTo(b.first()));
        return out;
    }

    private static void strong(String v, Map<String, Set<String>> g, Map<String, Integer> index, Map<String, Integer> low,
                               Deque<String> stack, Set<String> on, int[] counter, List<TreeSet<String>> out) {
        index.put(v, counter[0]);
        low.put(v, counter[0]++);
        stack.push(v);
        on.add(v);
        for (String w : g.getOrDefault(v, Set.of())) {
            if (!index.containsKey(w)) {
                strong(w, g, index, low, stack, on, counter, out);
                low.put(v, Math.min(low.get(v), low.get(w)));
            } else if (on.contains(w)) {
                low.put(v, Math.min(low.get(v), index.get(w)));
            }
        }
        if (low.get(v).equals(index.get(v))) {
            TreeSet<String> comp = new TreeSet<>();
            String w;
            do {
                w = stack.pop();
                on.remove(w);
                comp.add(w);
            } while (!w.equals(v));
            if (comp.size() > 1) out.add(comp);
        }
    }
}
