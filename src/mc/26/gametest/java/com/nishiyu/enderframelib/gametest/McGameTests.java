package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.gametest.framework.TestEnvironmentDefinition;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.lang.annotation.ElementType;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

/** {@link McGameTest} の付いたメソッドを、26 の形で登録する。1.21.1 の試験（{@code src/gametest}）も、ここで 26 のサーバーに載る。 */
@EventBusSubscriber(modid = GameTestMod.MODID)
public final class McGameTests {
    private McGameTests() {}

    @SubscribeEvent
    static void registerBodies(RegisterEvent event) {
        if (!GameTestHooks.isGametestEnabled()) return;
        event.register(Registries.TEST_FUNCTION, bodies -> tests().forEach(test -> bodies.register(name(test), helper -> run(test, helper))));
    }

    @SubscribeEvent
    static void registerTests(RegisterGameTestsEvent event) {
        Map<String, Holder<TestEnvironmentDefinition<?>>> batches = new HashMap<>();
        for (Method test : tests()) {
            McGameTest asked = test.getAnnotation(McGameTest.class);
            var batch = batches.computeIfAbsent(asked.batch(), made -> event.registerEnvironment(id(made)));
            var data = new TestData<>(batch, id(asked.template()), asked.timeoutTicks(), 0, true);
            event.registerTest(name(test), new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, name(test)), data));
        }
    }

    /** MOD の中の、{@link McGameTest} の付いたメソッド。1.21.1 と同じく、KubeJS のある起動ではその試験だけ、無い起動ではほかの全て（DevTools の要る試験は、それがあるときだけ）。 */
    private static List<Method> tests() {
        return ModList.get().getModFileById(GameTestMod.MODID).getFile().getScanResult().getAnnotatedBy(McGameTest.class, ElementType.METHOD)
                .map(found -> found.clazz().getClassName()).distinct().filter(type -> type.endsWith(".KubeScriptGameTest") == ModList.get().isLoaded("kubejs"))
                .filter(type -> !type.contains(".gametest.devtools.") || ModList.get().isLoaded("enderframelib_devtools")).sorted().flatMap(McGameTests::declared).toList();
    }

    private static Stream<Method> declared(String type) {
        try {
            return Arrays.stream(Class.forName(type).getDeclaredMethods()).filter(m -> m.isAnnotationPresent(McGameTest.class));
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 1.21.1 と同じ名前（{@code <クラス>.<メソッド>}）。 */
    private static Identifier name(Method test) {
        return id((test.getDeclaringClass().getSimpleName() + "." + test.getName()).toLowerCase(Locale.ROOT));
    }

    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath(EnderFrameLib.MODID, path); }

    private static void run(Method test, GameTestHelper helper) {
        try {
            test.invoke(null, helper);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException failed) throw failed;
            throw new IllegalStateException(e.getCause());
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(e);
        }
    }
}
