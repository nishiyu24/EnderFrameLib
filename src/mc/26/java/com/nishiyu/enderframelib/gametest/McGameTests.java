package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.mc.McSavedData;
import com.nishiyu.enderframelib.server.HologramRegistry;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.FunctionGameTestInstance;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.TestData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.GameTestHooks;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.function.Consumer;

/** 26 のサーバーでの GameTest。26 には {@code @GameTest} が無いので、ここで登録する（1.21.1 の試験は、まだ移していない）。 */
@EventBusSubscriber(modid = EnderFrameLib.MODID)
public final class McGameTests {
    private static final Map<String, Consumer<GameTestHelper>> TESTS = Map.of(
            "saves_of_the_old_minecraft_are_read", McGameTests::savesOfTheOldMinecraftAreRead,
            "a_broken_old_save_is_left_alone", McGameTests::aBrokenOldSaveIsLeftAlone,
            "displays_are_saved", McGameTests::displaysAreSaved,
            "the_settings_keep_their_file", McGameTests::theSettingsKeepTheirFile);

    private McGameTests() {}

    @SubscribeEvent
    static void registerBodies(RegisterEvent event) {
        if (GameTestHooks.isGametestEnabled()) event.register(Registries.TEST_FUNCTION, bodies -> TESTS.forEach((name, body) -> bodies.register(name(name), body)));
    }

    @SubscribeEvent
    static void registerTests(RegisterGameTestsEvent event) {
        var data = new TestData<>(event.registerEnvironment(name("plain")), Identifier.withDefaultNamespace("empty"), 100, 0, true);
        for (String test : TESTS.keySet()) event.registerTest(name(test), new FunctionGameTestInstance(ResourceKey.create(Registries.TEST_FUNCTION, name(test)), data));
    }

    private static Identifier name(String path) { return Identifier.fromNamespaceAndPath(EnderFrameLib.MODID, path); }

    /** 1.21.1 の保存（{@code data/enderframelib_*.dat}）は、26 の置き場所にまだ無いときだけ読み、元のファイルは残す。 */
    private static void savesOfTheOldMinecraftAreRead(GameTestHelper helper) {
        var storage = helper.getLevel().getDataStorage();
        String name = "enderframelib_probe_" + System.nanoTime();
        Path old = writeOld(helper, name, "from 1.21.1");
        Probe read = McSavedData.open(storage, Probe.FACTORY, name);
        helper.assertTrue("from 1.21.1".equals(read.text), "1.21.1 の保存を読まない: " + read.text);
        helper.assertTrue(McSavedData.open(storage, Probe.FACTORY, name) == read, "2 度目に、別の保存を開いた");
        helper.assertTrue(Files.isRegularFile(old), "1.21.1 の保存を消した");
        storage.saveAndJoin();
        helper.assertTrue("from 1.21.1".equals(saved(helper, name).getStringOr("Text", "")), "読んだ中身を、26 の置き場所へ保存しない");
        helper.succeed();
    }

    private static void aBrokenOldSaveIsLeftAlone(GameTestHelper helper) {
        String name = "enderframelib_probe_" + System.nanoTime();
        Path old = oldFile(helper, name);
        try {
            Files.write(old, new byte[] {1, 2, 3});
            helper.assertTrue("new".equals(McSavedData.open(helper.getLevel().getDataStorage(), Probe.FACTORY, name).text), "読めない保存で、新しい保存を始めない");
            helper.assertTrue(Files.size(old) == 3, "読めない保存を書き替えた");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        helper.succeed();
    }

    /** コマンドで出したホログラムが、ワールドの保存に入る。 */
    private static void displaysAreSaved(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        run(server, "ef hologram spawn mc_saved 0 80 0 enderframelib:hud_test");
        helper.assertTrue(HologramRegistry.all().stream().anyMatch(h -> h.id().equals("mc_saved")), "ホログラムを出せない");
        helper.getLevel().getDataStorage().saveAndJoin();
        helper.assertTrue(saved(helper, "enderframelib_displays").toString().contains("mc_saved"), "ホログラムが保存に無い");
        run(server, "ef hologram remove mc_saved");
        helper.assertTrue(HologramRegistry.all().isEmpty(), "ホログラムが残った");
        helper.succeed();
    }

    /** 運営の設定は、どの版の Minecraft でも同じ名前のファイルに書く（26.3 は、設定の種類の名前が変わった）。 */
    private static void theSettingsKeepTheirFile(GameTestHelper helper) {
        helper.assertTrue(ModConfigs.getFileMap().containsKey("enderframelib-server.toml"), "設定のファイル: " + ModConfigs.getModConfigs(EnderFrameLib.MODID));
        helper.succeed();
    }

    private static void run(MinecraftServer server, String command) {
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
    }

    private static Path writeOld(GameTestHelper helper, String name, String text) {
        CompoundTag data = new CompoundTag(), file = new CompoundTag();
        data.putString("Text", text);
        file.put("data", data);
        Path path = oldFile(helper, name);
        try {
            NbtIo.writeCompressed(file, path);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return path;
    }

    /** 1.21.1 の置き場所。 */
    private static Path oldFile(GameTestHelper helper, String name) {
        try {
            return Files.createDirectories(helper.getLevel().getServer().getWorldPath(LevelResource.DATA)).resolve(name + ".dat");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** 26 の置き場所（{@code <ディメンション>/data/enderframelib/<名前>.dat}）の中身。 */
    private static CompoundTag saved(GameTestHelper helper, String name) {
        Path file = helper.getLevel().getServer().getWorldPath(LevelResource.ROOT)
                .resolve("dimensions/minecraft/overworld/data/enderframelib").resolve(name.substring("enderframelib_".length()) + ".dat");
        try {
            return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()).getCompoundOrEmpty("data");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** 試しの保存。 */
    private static final class Probe extends McSavedData {
        static final Factory<Probe> FACTORY = new Factory<>(() -> new Probe("new"), (tag, registries) -> new Probe(tag.getStringOr("Text", "")), null);
        final String text;

        Probe(String text) { this.text = text; }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putString("Text", text);
            return tag;
        }
    }
}
