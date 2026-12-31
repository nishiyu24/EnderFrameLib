package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.network.EntitiesAround;
import com.nishiyu.enderframelib.network.EntityValuesS2CPacket;
import com.nishiyu.enderframelib.network.TrackedKind;
import com.nishiyu.enderframelib.network.WatchEntitiesC2SPacket;
import com.nishiyu.enderframelib.server.EntityValues;
import com.nishiyu.enderframelib.server.EntityWatch;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NumericTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** HUD と追跡表示へ送るエンティティの値（EF3-3・EF3-12）。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class EntityValuesGameTest {

    /** NBT へ書き出さずに読む値。 */
    private static final List<String> DIRECT = List.of("Health", "AbsorptionAmount", "Air", "Fire", "FallDistance", "HurtTime", "DeathTime", "Invulnerable",
            "PortalCooldown", "CustomName", "CustomNameVisible", "Silent", "NoGravity", "Glowing", "NoAI", "Age");

    @GameTest(template = "empty_floor", batch = "entity_values", timeoutTicks = 100)
    public static void directReadsMatchTheSavedData(GameTestHelper helper) {
        int compared = 0;
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE) {
            if (!(type.create(helper.getLevel()) instanceof LivingEntity entity)) continue;
            same(helper, entity);
            entity.setHealth(Math.max(1, entity.getMaxHealth() / 3));
            entity.setCustomName(Component.literal("名前 \"q\""));
            entity.setCustomNameVisible(true);
            entity.setSilent(true);
            entity.setNoGravity(true);
            entity.setGlowingTag(true);
            entity.setInvulnerable(true);
            entity.setAirSupply(17);
            entity.setRemainingFireTicks(31);
            entity.fallDistance = 2.5f;
            entity.hurtTime = 4;
            if (entity instanceof Mob mob) mob.setNoAi(true);
            if (entity instanceof AgeableMob mob) mob.setAge(-1200);
            same(helper, entity);
            compared++;
        }
        helper.assertTrue(compared > 50, "only " + compared + " kinds were compared");
        helper.succeed();
    }

    private static void same(GameTestHelper helper, LivingEntity entity) {
        CompoundTag saved = entity.saveWithoutId(new CompoundTag());
        Map<String, String> expected = new HashMap<>();
        for (String path : DIRECT) if (saved.contains(path)) expected.put(path, saved.get(path).getAsString());
        Map<String, String> read = new EntityValues().of(entity, DIRECT);
        helper.assertTrue(read.equals(expected), entity.getType() + ": read " + read + ", saved " + expected);
    }

    @GameTest(template = "empty_floor", batch = "entity_values", timeoutTicks = 100)
    public static void oneSaveServesEveryPlayer(GameTestHelper helper) {
        List<Sheep> flock = new ArrayList<>();
        for (int i = 0; i < 3; i++) flock.add(helper.spawnWithNoFreeWill(EntityType.SHEEP, new BlockPos(1, 1, 1)));
        List<ServerPlayer> players = new ArrayList<>();
        for (int i = 0; i < 3; i++) players.add(player(helper));

        EntityValues values = new EntityValues();
        for (ServerPlayer player : players) {
            EntityValuesS2CPacket sent = new EntityWatch(around(TrackedKind.ANIMAL, "Color", "Health")).next(player, values);
            for (Sheep sheep : flock) helper.assertTrue(sent.entities().get(sheep.getId()).keySet().equals(Set.of("Color", "Health")), "sent " + sent);
        }
        helper.assertTrue(values.saved() == flock.size(), values.saved() + " saves for " + flock.size() + " sheep and " + players.size() + " players");

        EntityValues common = new EntityValues();
        new EntityWatch(around(TrackedKind.ANIMAL, "Health", "Age")).next(players.getFirst(), common);
        helper.assertTrue(common.saved() == 0, "common values were read through " + common.saved() + " saves");
        finish(helper, players);
    }

    @GameTest(template = "empty_floor", batch = "entity_values", timeoutTicks = 100)
    public static void onlyTheChangedEntityIsSent(GameTestHelper helper) {
        Cow hurt = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 1, 1)), calm = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 1, 2));
        ServerPlayer player = player(helper);
        EntityWatch watch = new EntityWatch(around(TrackedKind.LIVING, "Health"));
        EntityValuesS2CPacket first = watch.next(player, new EntityValues());
        helper.assertTrue(first.fresh() && first.entities().containsKey(hurt.getId()) && first.entities().containsKey(calm.getId()), "first " + first);
        helper.assertTrue(watch.next(player, new EntityValues()) == null, "unchanged values were sent again");

        hurt.setHealth(3);
        EntityValuesS2CPacket second = watch.next(player, new EntityValues());
        helper.assertTrue(second != null && !second.fresh() && second.entities().equals(Map.of(hurt.getId(), Map.of("Health", "3.0f"))), "after the hurt " + second);
        calm.discard();
        EntityValuesS2CPacket third = watch.next(player, new EntityValues());
        helper.assertTrue(third != null && third.entities().equals(Map.of(calm.getId(), Map.of())), "after it left " + third);
        finish(helper, List.of(player));
    }

    @GameTest(template = "empty_floor", batch = "entity_values", timeoutTicks = 100)
    public static void everyKindGetsItsOwnValues(GameTestHelper helper) {
        Cow cow = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 1, 1));
        ServerPlayer player = player(helper), other = player(helper);
        WatchEntitiesC2SPacket asked = new WatchEntitiesC2SPacket(List.of(), List.of(new EntitiesAround(TrackedKind.PLAYER, 4, List.of("Air", "Inventory")),
                new EntitiesAround(TrackedKind.ANIMAL, 4, List.of("Age")), new EntitiesAround(TrackedKind.MONSTER, Double.NaN, List.of("Health"))));
        Map<Integer, Map<String, String>> sent = new EntityWatch(asked).next(player, new EntityValues()).entities();
        helper.assertTrue(sent.get(cow.getId()).equals(Map.of("Age", "0")), "the cow: " + sent);
        helper.assertTrue(sent.get(other.getId()).keySet().equals(Set.of("Air")), "the other player: " + sent);
        helper.assertTrue(!sent.containsKey(player.getId()), "the player itself was sent");
        finish(helper, List.of(player, other));
    }

    /** 照準の先のかまどの進み具合を、その版の Minecraft が付けた名前で読める。かまどの向こうに居る動物は、読まない（EF7-3）。 */
    @GameTest(template = "empty_floor", batch = "furnace_values", timeoutTicks = 100)
    public static void theProgressOfAFurnaceCanBeRead(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 3, 1); // 2 段目までは、試験を囲む見えない壁がある
        helper.setBlock(at, Blocks.FURNACE);
        CompoundTag saved = helper.getBlockEntity(at).saveWithoutMetadata(helper.getLevel().registryAccess());
        List<String> numbers = saved.getAllKeys().stream().filter(name -> saved.get(name) instanceof NumericTag).toList();
        ServerPlayer player = player(helper);
        player.setPos(helper.absoluteVec(new Vec3(1.5, 3, -0.5)));
        player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(helper.absolutePos(at)));
        List<String> asked = new ArrayList<>(numbers);
        asked.add("Health");
        Map<String, String> alone = looking(player, asked);
        Cow behind = helper.spawnWithNoFreeWill(EntityType.COW, new BlockPos(1, 3, 2));
        Map<String, String> read = looking(player, asked);
        helper.setBlock(at, Blocks.AIR);
        Map<String, String> cow = looking(player, asked);
        player.connection.disconnect(Component.literal("gametest done"));
        behind.discard();
        helper.assertTrue(numbers.size() >= 3 && alone.keySet().equals(Set.copyOf(numbers)), "saved " + numbers + ", read " + alone);
        helper.assertTrue(read.equals(alone), "with a cow behind the furnace, read " + read);
        helper.assertTrue(cow.keySet().equals(Set.of("Health")), "of the cow, read " + cow);
        helper.succeed();
    }

    private static Map<String, String> looking(ServerPlayer player, List<String> paths) {
        return new EntityWatch(new WatchEntitiesC2SPacket(paths, List.of())).next(player, new EntityValues()).target().orElse(Map.of());
    }

    private static WatchEntitiesC2SPacket around(TrackedKind kind, String... paths) {
        return new WatchEntitiesC2SPacket(List.of(), List.of(new EntitiesAround(kind, 4, List.of(paths))));
    }

    @SuppressWarnings({"deprecation", "removal"}) // 1.21.1 時点でこれしかない
    private static ServerPlayer player(GameTestHelper helper) {
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setPos(helper.absoluteVec(new Vec3(1.5, 1, 1.5)));
        return player;
    }

    private static void finish(GameTestHelper helper, List<ServerPlayer> players) {
        for (ServerPlayer player : players) player.connection.disconnect(Component.literal("gametest done"));
        helper.succeed();
    }
}
