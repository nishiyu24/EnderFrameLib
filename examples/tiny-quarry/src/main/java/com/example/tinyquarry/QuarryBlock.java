package com.example.tinyquarry;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A pedestal with a floating ore. Use the ore to dig, and the pedestal to open the page. */
public class QuarryBlock extends BaseEntityBlock {
    /** The level of the vein. As a part of the block state it reaches every client that sees the block. */
    public static final IntegerProperty VEIN = IntegerProperty.create("vein", 0, Quarry.VEINS.size() - 1);

    private static final MapCodec<QuarryBlock> CODEC = simpleCodec(QuarryBlock::new);
    private static final VoxelShape SHAPE = Shapes.or(box(1, 0, 1, 15, 8, 15), box(4, 8, 4, 12, 16, 12));

    public QuarryBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(VEIN, 0));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof QuarryBlockEntity quarry) {
            boolean ore = hit.getLocation().y - pos.getY() > 0.5;
            if (ore) quarry.dig();
            else quarry.open(serverPlayer);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new QuarryBlockEntity(pos, state); }

    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide ? null : createTickerHelper(type, TinyQuarry.QUARRY_ENTITY.get(), QuarryBlockEntity::tick);
    }

    @Override
    protected MapCodec<QuarryBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(VEIN); }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
}
