package com.nishiyu.enderframelib.api.template;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Nullable;

import java.util.function.Supplier;

/**
 * インタラクティブなブロック画面のひな形（ブロック側）。
 *
 * <p>置いたときにプレイヤーの方を向く。描く命令（{@link EnderScreenBlockEntity#draw}）で、隣り合うブロックと 1 枚の画面にまとまる。1 つでも壊すと、
 * 画面は消える。</p>
 *
 * <p>向きは、ブロックの状態の {@link BlockStateProperties#HORIZONTAL_FACING}（{@code facing}）が持つので、構造物を回しても反転しても、画面が
 * 一緒に回る。継承したブロックが状態を足すときは、{@link #createBlockStateDefinition} で {@code super} も呼び、{@code facing} は足さない。モデルは
 * 向きによらず 1 枚でよい（blockstates の {@code ""} が、全ての向きに当たる）。</p>
 *
 * <p>ページが映っている間、正面への攻撃・使用・ホイールはページへ届き、ブロックには届かない。しゃがんでいるプレイヤーは、普通に壊せて使える
 * （見るだけの画面にするには {@link com.nishiyu.enderframelib.api.WebScreenBlockEntity#isInteractive} で false を返す）。</p>
 *
 * <pre>{@code
 * // 登録（RegisterEvent の中。Block と BlockEntityType は相互に参照する）
 * SCREEN = new EnderScreenBlock(BlockBehaviour.Properties.of().strength(1.0f), () -> SCREEN_ENTITY);
 * SCREEN_ENTITY = BlockEntityType.Builder.of(MyScreenEntity::new, SCREEN).build(null);
 * // クライアント: Surfaces.block(() -> SCREEN_ENTITY);
 * }</pre>
 */
@ApiStatus.AvailableSince("1.1")
public class EnderScreenBlock extends Block implements EntityBlock {

    private final Supplier<? extends BlockEntityType<? extends EnderScreenBlockEntity>> entityType;

    public EnderScreenBlock(Properties properties, Supplier<? extends BlockEntityType<? extends EnderScreenBlockEntity>> entityType) {
        super(properties);
        this.entityType = entityType;
        registerDefaultState(defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH));
    }

    @Override
    public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return entityType.get().create(pos, state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> states) {
        super.createBlockStateDefinition(states);
        states.add(BlockStateProperties.HORIZONTAL_FACING);
    }

    /** 置いたとき、プレイヤーの方を向く。画面にするには draw の命令が要る。 */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING, rotation.rotate(state.getValue(BlockStateProperties.HORIZONTAL_FACING)));
    }

    /** 向きだけを反転する。逆になった左右の並びは、ブロックエンティティが、画面がそろっているかを確かめるときに直す。 */
    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(BlockStateProperties.HORIZONTAL_FACING, mirror.mirror(state.getValue(BlockStateProperties.HORIZONTAL_FACING)));
    }
}
