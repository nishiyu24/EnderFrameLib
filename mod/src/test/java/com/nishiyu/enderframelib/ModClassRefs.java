package com.nishiyu.enderframelib;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * コンパイル済みクラスファイルの定数プール（{@code CONSTANT_Class}・メンバー参照・UTF-8 定数）を読む検査補助。
 * {@link ModHealthRatchetTest} がテスト・開発用コードのエンジン内部参照を検査するために使う（M6f-7T）。
 */
final class ModClassRefs {
    private ModClassRefs() {}

    record Refs(Set<String> owners, Set<String> classes, Set<String> strings) {}

    /** {@code classesRoot} 配下の全 {@code .class} を外側のソースファイル相対パス（{@code a/b/Foo.java}）ごとに集める。 */
    static Map<String, Refs> scan(Path classesRoot) throws IOException {
        Map<String, Refs> out = new TreeMap<>();
        if (!Files.isDirectory(classesRoot)) return out;
        List<Path> files;
        try (Stream<Path> s = Files.walk(classesRoot)) {
            files = s.filter(p -> p.toString().endsWith(".class")).sorted().toList();
        }
        for (Path f : files) {
            String rel = classesRoot.relativize(f).toString().replace('\\', '/');
            rel = rel.substring(0, rel.length() - ".class".length());
            int slash = rel.lastIndexOf('/');
            int dollar = rel.indexOf('$', slash + 1);
            String source = (dollar < 0 ? rel : rel.substring(0, dollar)) + ".java";
            if (source.startsWith("com/nishiyu/enderframelib/")) {
                source = source.substring("com/nishiyu/enderframelib/".length());
            }
            Refs r;
            try (InputStream in = Files.newInputStream(f)) {
                r = read(in);
            }
            Refs acc = out.computeIfAbsent(source, k -> new Refs(new LinkedHashSet<>(), new LinkedHashSet<>(), new LinkedHashSet<>()));
            acc.owners.addAll(r.owners);
            acc.classes.addAll(r.classes);
            acc.strings.addAll(r.strings);
        }
        return out;
    }

    static Refs read(InputStream raw) throws IOException {
        DataInputStream in = new DataInputStream(raw);
        if (in.readInt() != 0xCAFEBABE) throw new IOException("クラスファイルでない");
        in.readUnsignedShort();
        in.readUnsignedShort();
        int count = in.readUnsignedShort();
        String[] utf8 = new String[count];
        int[] classNameIndex = new int[count];
        int[] memberOwnerClassIndex = new int[count];
        for (int i = 1; i < count; i++) {
            int tag = in.readUnsignedByte();
            switch (tag) {
                case 1 -> utf8[i] = in.readUTF();
                case 3, 4 -> in.readInt();
                case 5, 6 -> {
                    in.readLong();
                    i++;
                }
                case 7 -> classNameIndex[i] = in.readUnsignedShort();
                case 8, 16, 19, 20 -> in.readUnsignedShort();
                case 9, 10, 11 -> {
                    memberOwnerClassIndex[i] = in.readUnsignedShort();
                    in.readUnsignedShort();
                }
                case 12 -> {
                    in.readUnsignedShort();
                    in.readUnsignedShort();
                }
                case 15 -> {
                    in.readUnsignedByte();
                    in.readUnsignedShort();
                }
                case 17, 18 -> in.readInt();
                default -> throw new IOException("知らない定数の種類 " + tag);
            }
        }
        Set<String> owners = new LinkedHashSet<>();
        Set<String> classes = new LinkedHashSet<>();
        Set<String> strings = new LinkedHashSet<>();
        for (int i = 1; i < count; i++) {
            if (utf8[i] != null) strings.add(utf8[i]);
            if (classNameIndex[i] != 0) classes.add(utf8[classNameIndex[i]]);
            if (memberOwnerClassIndex[i] != 0) owners.add(utf8[classNameIndex[memberOwnerClassIndex[i]]]);
        }
        return new Refs(owners, classes, strings);
    }
}
