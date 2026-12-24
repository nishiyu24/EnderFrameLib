package com.nishiyu.enderframelib.server.state;

import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import sun.misc.Unsafe;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * ユニットテスト用: ワールドやブロックエンティティタイプを初期化せずに BlockEntity を生成するヘルパー。
 */
public final class TestBlockEntityHelper {

    private static final Unsafe UNSAFE;

    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        try {
            Field f = Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            UNSAFE = (Unsafe) f.get(null);
        } catch (Exception e) {
            throw new RuntimeException("Failed to obtain Unsafe", e);
        }
    }

    private static final Map<ResourceKey<Level>, Level> LEVELS = new ConcurrentHashMap<>();

    private TestBlockEntityHelper() {}

    /**
     * allocateInstance 可能な BlockEntity 具象サブクラス。
     */
    private static class DummyBlockEntity extends BlockEntity {
        public DummyBlockEntity() {
            super(null, BlockPos.ZERO, null);
        }

        /** 保存が要ると伝えられた回数（{@code setChanged}）。 */
        private int changes;

        @Override
        public void setChanged() {
            changes++;
        }

        /** 仮のレベルは能力の表を持たない。 */
        @Override
        public void invalidateCapabilities() {
        }
    }

    /** {@link #createMockBlockEntity} の作ったものに {@code setChanged} が呼ばれた回数。 */
    public static int changesOf(BlockEntity be) {
        return ((DummyBlockEntity) be).changes;
    }

    /** オーバーワールドの {@code pos} に置いたブロックエンティティ。 */
    public static BlockEntity createMockBlockEntity(BlockPos pos) {
        return createMockBlockEntity(Level.OVERWORLD, pos);
    }

    /** {@code dimension} の {@code pos} に置いたブロックエンティティ。レベルはディメンションの名前だけを答える。 */
    public static BlockEntity createMockBlockEntity(ResourceKey<Level> dimension, BlockPos pos) {
        BlockEntity be = allocate(DummyBlockEntity.class, pos);
        be.setLevel(LEVELS.computeIfAbsent(dimension, TestBlockEntityHelper::createMockLevel));
        return be;
    }

    /** オーバーワールドの {@code pos} に置いた、セッション {@code sessionId} を映す 1×1 の画面。 */
    public static BlockEntity createMockScreen(BlockPos pos, String sessionId) {
        DummyScreen be = (DummyScreen) allocate(DummyScreen.class, pos);
        be.setLevel(LEVELS.computeIfAbsent(Level.OVERWORLD, TestBlockEntityHelper::createMockLevel));
        be.sessionId = sessionId;
        return be;
    }

    private static final class DummyScreen extends DummyBlockEntity implements WebScreenBlockEntity {
        private String sessionId;

        @Override public boolean isMaster() { return true; }
        @Override public BlockPos getScreenMasterPos() { return getBlockPos(); }
        @Override public Direction getFacing() { return Direction.SOUTH; }
        @Override public int getScreenWidth() { return 1; }
        @Override public int getScreenHeight() { return 1; }
        @Override public String getSessionId() { return sessionId; }
    }

    private static Level createMockLevel(ResourceKey<Level> dimension) {
        try {
            Level level = (Level) UNSAFE.allocateInstance(ServerLevel.class);
            Field f = Level.class.getDeclaredField("dimension");
            f.setAccessible(true);
            f.set(level, dimension);
            return level;
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("Failed to allocate Level mock", e);
        }
    }

    private static BlockEntity allocate(Class<? extends DummyBlockEntity> type, BlockPos pos) {
        try {
            DummyBlockEntity be = (DummyBlockEntity) UNSAFE.allocateInstance(type);
            Class<?> clazz = BlockEntity.class;
            while (clazz != null && clazz != Object.class) {
                for (Field f : clazz.getDeclaredFields()) {
                    if (f.getType() == BlockPos.class) {
                        f.setAccessible(true);
                        f.set(be, pos);
                        return be;
                    }
                }
                clazz = clazz.getSuperclass();
            }
            return be;
        } catch (Exception e) {
            throw new RuntimeException("Failed to allocate BlockEntity mock", e);
        }
    }
}
