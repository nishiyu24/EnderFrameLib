package com.nishiyu.enderframelib.guide;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.nishiyu.enderframelib.ThirdPartyCompiler;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 手引きの Java の例 1 つを、1 つのファイルにした物（EF13-6）。1 つのファイルの形の例は、書いてあるとおりに。短い例は、文脈の中で決まっている物（プレイヤーなど）を
 * {@code guide/GuideContext.java} で補い、{@link #USUAL} を import する。
 *
 * @param guide 手引きのファイル
 * @param type  ファイルの型の名前（パッケージは {@code com.example.mymod}）
 * @param code  手引きに書いてあるコード
 * @param file  組むファイルの中身
 */
record GuideJava(String guide, String type, String code, String file) {
    private static final String FOLDER = "com/example/mymod/";
    /** 1 つのファイルの形の例。名前は、初めの型の名前。 */
    private static final Pattern WHOLE = Pattern.compile("package com\\.example\\.mymod;.*?^(?:public |final )*class (\\w+)", Pattern.DOTALL | Pattern.MULTILINE);
    private static final Pattern IMPORT = Pattern.compile("^import .*;\\n", Pattern.MULTILINE), CLASS = Pattern.compile("^(?:public |final |abstract )*class ", Pattern.MULTILINE);

    /** 短い例が、書かずに使ってよい型。 */
    private static final List<String> USUAL = List.of("com.mojang.blaze3d.vertex.PoseStack", "com.nishiyu.enderframelib.api.*", "com.nishiyu.enderframelib.api.client.*", "com.nishiyu.enderframelib.api.state.*",
            "com.nishiyu.enderframelib.api.template.*", "java.util.*", "net.minecraft.client.gui.screens.inventory.InventoryScreen", "net.minecraft.client.renderer.MultiBufferSource",
            "net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider", "net.minecraft.commands.Commands", "net.minecraft.core.BlockPos", "net.minecraft.network.chat.Component",
            "net.minecraft.resources.ResourceLocation", "net.minecraft.server.level.ServerPlayer", "net.minecraft.tags.ItemTags", "net.minecraft.world.inventory.Slot", "net.minecraft.world.item.*",
            "net.minecraft.world.item.crafting.Ingredient", "net.minecraft.world.level.block.state.BlockState", "net.minecraft.world.phys.Vec3", "net.neoforged.neoforge.client.event.ScreenEvent",
            "net.neoforged.neoforge.common.NeoForge");

    /** 全ての手引きの例。同じ物が 2 つの手引きにあれば、2 つとも返す。 */
    static List<GuideJava> all() throws IOException {
        List<GuideJava> out = new ArrayList<>();
        for (String guide : Guides.WITH_JAVA) {
            int part = 0;
            for (Guides.Example example : Guides.examples(guide)) {
                if (!example.language().equals("java")) continue;
                String code = example.text();
                Matcher whole = WHOLE.matcher(code);
                if (whole.lookingAt()) out.add(new GuideJava(guide, whole.group(1), code, code));
                else {
                    String type = guide.replaceFirst("\\.\\w+$", "").replace('-', '_') + "_" + ++part;
                    out.add(new GuideJava(guide, type, code, file(type, code)));
                }
            }
        }
        return out;
    }

    /** {@code examples} を、配布 JAR と公開の API だけで組んだときのエラー。組めた物は {@code folder/out} に置く。 */
    static List<String> errors(Path folder, List<GuideJava> examples) throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        for (GuideJava example : examples) sources.put(FOLDER + example.type + ".java", example.file);
        sources.put(FOLDER + "GuideContext.java", Files.readString(Path.of("src/test/resources/guide/GuideContext.java")));
        return ThirdPartyCompiler.errors(folder, sources, new ThirdPartyCompiler().modClasspath());
    }

    /** {@code examples} を組んで、この JVM で動かせるようにする。動く相手は、試験のクラスパスの MOD。 */
    static URLClassLoader load(Path folder, List<GuideJava> examples) throws IOException {
        assertEquals("", String.join("\n", errors(folder, examples)));
        return new URLClassLoader(new URL[] {folder.resolve("out").toUri().toURL()}, GuideJava.class.getClassLoader());
    }

    /** 短い例 {@code code} を、{@code name} という型の 1 つのファイルにする。文・型・メソッドのどれだけの例かで、置く所を選ぶ。 */
    private static String file(String name, String code) {
        StringBuilder out = new StringBuilder("package com.example.mymod;\n");
        for (String type : USUAL) out.append("import ").append(type).append(";\n");
        IMPORT.matcher(code).results().forEach(m -> out.append(m.group()));
        String body = IMPORT.matcher(code).replaceAll("");
        out.append("class ").append(name).append(" extends GuideContext {\n");
        if (body.contains("readInputValue(")) out.append(screen("void run() {\n" + body + "}"));
        else if (body.contains("void placeSlots()")) out.append(screen(body));
        else if (body.startsWith("@Override")) out.append("static class Panel extends PanelBase {\nPanel(BlockPos pos, BlockState state) { super(TYPE.get(), pos, state); }\n").append(body).append("}");
        else if (CLASS.matcher(body).find()) out.append(body.replaceAll("(?m)^public class", "static class"));
        else out.append("void run() throws Exception {\n").append(body).append("}");
        return out.append("\n}\n").toString();
    }

    private static String screen(String body) {
        return "static class Screen extends ScreenBase {\nScreen() { super(null, null, null); }\n" + body + "}";
    }
}
