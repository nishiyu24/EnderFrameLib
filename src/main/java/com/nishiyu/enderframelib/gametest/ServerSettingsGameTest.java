package com.nishiyu.enderframelib.gametest;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.network.EntitiesAround;
import com.nishiyu.enderframelib.network.EntityValuesS2CPacket;
import com.nishiyu.enderframelib.network.TrackedKind;
import com.nishiyu.enderframelib.network.WatchEntitiesC2SPacket;
import com.nishiyu.enderframelib.server.EnderFrameCommands;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.EntityValues;
import com.nishiyu.enderframelib.server.EntityWatch;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.config.ModConfigs;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 運営がサーバーの設定を替えて保存すると、起動し直さなくても効く（EF6-3）。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class ServerSettingsGameTest {

    /**
     * {@code values} を書いて保存したことにして {@code test} を動かし、元に戻す。NeoForge がファイルを読んだ後の値を替えて、替わったことを
     * 知らせる（遊んでいる人の設定ファイルには書かない）。
     */
    static void with(Map<String, Object> values, Runnable test) {
        ModConfig file = ModConfigs.getFileMap().get("enderframelib-server.toml");
        CommentedConfig now = file.getLoadedConfig().config();
        Map<String, Object> before = new HashMap<>();
        values.forEach((key, value) -> before.put(key, now.get(key)));
        try {
            values.forEach(now::set);
            tellReloaded(file);
            test.run();
        } finally {
            before.forEach(now::set);
            tellReloaded(file);
        }
    }

    private static void tellReloaded(ModConfig file) {
        ModList.get().getModContainerById(EnderFrameLib.MODID).orElseThrow().acceptEvent(new ModConfigEvent.Reloading(file));
    }

    @GameTest(template = "empty_floor", batch = "server_settings_commands", timeoutTicks = 100)
    public static void theCommandLevelFollowsTheFile(GameTestHelper helper) {
        ServerPlayer player = player(helper, 0);
        CommandSourceStack op = player.createCommandSourceStack().withPermission(2);
        with(Map.of("commands.permissionLevel", 2), () -> helper.assertTrue(canType(op) && !canType(op.withPermission(1)), "level 2 is not what decides"));
        int trees = commandTreesSentTo(player);
        with(Map.of("commands.permissionLevel", 3), () -> {
            helper.assertTrue(!canType(op) && canType(op.withPermission(3)), "level 3 is not what decides");
            helper.assertTrue(commandTreesSentTo(player) == trees + 1, "the player still has the old commands");
            // データパックの function は、サーバーの無い送り手で組まれる（ServerFunctionLibrary）。設定を上げても壊れない
            helper.assertTrue(EnderFrameCommands.canUseCommand(new CommandSourceStack(CommandSource.NULL, Vec3.ZERO, Vec2.ZERO, null, 2, "",
                    CommonComponents.EMPTY, null, null)), "functions of data packs cannot use the commands");
        });
        finish(helper, player);
    }

    /** {@code /ef} を最後まで解釈できるか。 */
    private static boolean canType(CommandSourceStack source) {
        return !source.getServer().getCommands().getDispatcher().parse("ef session list", source).getReader().canRead();
    }

    private static int commandTreesSentTo(ServerPlayer player) {
        EmbeddedChannel wire = (EmbeddedChannel) player.connection.getConnection().channel();
        return (int) wire.outboundMessages().stream().filter(ClientboundCommandsPacket.class::isInstance).count();
    }

    @GameTest(template = "empty_floor", batch = "server_settings_entities", timeoutTicks = 100)
    public static void theValuesOfCreaturesFollowTheFile(GameTestHelper helper) {
        Cow near = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 1, 1)), next = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(2, 1, 1));
        ServerPlayer player = player(helper, -1);
        EntityWatch watch = new EntityWatch(new WatchEntitiesC2SPacket(List.of(), List.of(new EntitiesAround(TrackedKind.ANIMAL, 100, List.of("Health")))));
        Map<String, Object> on = Map.of("entities.sendValues", true, "entities.radius", 16, "entities.maxEntities", 128);

        with(on, () -> helper.assertTrue(sent(watch, player, near, next).keySet().equals(Set.of(near.getId(), next.getId())), "the two cows were not sent"));
        with(Map.of("entities.sendValues", false), () -> {
            Map<Integer, Map<String, String>> gone = sent(watch, player, near, next);
            helper.assertTrue(gone.equals(Map.of(near.getId(), Map.of(), next.getId(), Map.of())), "the values stay after they were turned off: " + gone);
            helper.assertTrue(watch.next(player, new EntityValues()) == null, "values were sent while they were turned off");
        });
        with(Map.of("entities.sendValues", true, "entities.radius", 16, "entities.maxEntities", 1),
                () -> helper.assertTrue(sent(watch, player, near, next).keySet().equals(Set.of(near.getId())), "more than the nearest cow was sent"));

        player.setPos(player.position().add(-11, 0, 0)); // 8 より遠く、16 より近い
        with(Map.of("entities.sendValues", true, "entities.radius", 8, "entities.maxEntities", 128),
                () -> helper.assertTrue(sent(watch, player, near, next).equals(Map.of(near.getId(), Map.of())), "a cow out of the radius was sent"));
        with(on, () -> helper.assertTrue(sent(watch, player, near, next).keySet().equals(Set.of(near.getId(), next.getId())), "the cows in the radius were not sent"));
        finish(helper, player);
    }

    /** 次に送るもののうち、{@code cows} の分（周りに、ほかの試験の牛が残っていることがある）。 */
    private static Map<Integer, Map<String, String>> sent(EntityWatch watch, ServerPlayer player, Cow... cows) {
        EntityValuesS2CPacket packet = watch.next(player, new EntityValues());
        Map<Integer, Map<String, String>> out = new HashMap<>();
        if (packet != null) for (Cow cow : cows) if (packet.entities().containsKey(cow.getId())) out.put(cow.getId(), packet.entities().get(cow.getId()));
        return out;
    }

    @SuppressWarnings({"deprecation", "removal"}) // 1.21.1 時点でこれしかない
    private static ServerPlayer player(GameTestHelper helper, double x) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setPos(helper.absoluteVec(new Vec3(x, 1, 1.5)));
        return player;
    }

    private static void finish(GameTestHelper helper, ServerPlayer player) {
        player.connection.disconnect(Component.literal("gametest done"));
        helper.assertTrue(EnderFrameServerState.isEmpty(), "left over: " + EnderFrameServerState.describeState());
        helper.succeed();
    }
}
