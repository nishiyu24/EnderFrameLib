package com.nishiyu.enderframelib.devtest.mcworld;

import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.api.template.EnderScreenBlock;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jetbrains.annotations.Nullable;

/**
 * 中の世界で遊べるモニター（{@code mcworld:monitor}）。並べて置くと 1 枚の画面になり、表を右クリックすると、その場で中の世界に入る。EnderFrameLib のブロックの画面を
 * 継ぐので、{@link McWorldScreen} のほかに EnderFrameLib に触ってよい、ただ 1 つの型（ブロックも、このファイルの中に置く）。サーバーとクライアントの両方で動く。
 *
 * <p>遊んでいる本人のクライアントだけが {@link #page} に中の世界を映す。それまでは、本人にもほかの人にも頁を作らない（{@link Idle} が、Minecraft の絵と文字だけで描く）。
 * 置く・並べるだけなら、何も重くならない。</p>
 */
@EventBusSubscriber(modid = McWorld.OWNER)
final class Monitor extends EnderScreenBlockEntity {
    static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(McWorld.NAMESPACE, "monitor");
    /** 描き直しの間隔（ms）: 遊んでいる間と、やめた後の景色（見る位置に、毎フレーム合わせる）。 */
    static final int LIVELY = Integer.getInteger("mcworld.interval", 16), EVERY = 1;
    /** 登録の催しの中で作る。 */
    static Case block;
    static BlockEntityType<Monitor> type;

    /** この画面に映している、クライアントだけの頁（遊び始めてから、景色を消すまで。サーバーでは常に null）と、その描き直しの間隔。 */
    @Nullable
    String page;
    int interval = LIVELY;

    /** 遊んでいる人の名前（いなければ空）。サーバーが決めて届ける。保存しない（遊んでいる間にサーバーが落ちると、名前が残る）。 */
    private String who = "";

    Monitor(BlockPos pos, BlockState state) { super(type, pos, state); }

    /** {@code pos} を左下とする、映っているモニター。塊が読み込まれていなければ null（読み込ませない）。 */
    @Nullable
    static Monitor at(Level level, BlockPos pos) { return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof Monitor m && m.isMaster() ? m : null; }

    /** EnderFrameLib の画面か（中の世界と写しの世界では、消えた画面として描く。画面の中の画面が自分の頁を描くと、終わらなくなりうる）。 */
    static boolean screen(BlockEntity b) { return b instanceof WebScreenBlockEntity; }

    Face face() { return new Face(getScreenMasterPos(), getFacing(), getScreenWidth(), getScreenHeight()); }

    // ------------------------------------------------------------------ 映す頁

    @Override public String getSessionId() { return page != null ? page : super.getSessionId(); }

    @Override public int getPixelsPerBlock() { return face().pageUnits(); }

    @Override public int getFrameIntervalMs() { return page != null ? interval : super.getFrameIntervalMs(); }

    String who() { return who; }

    /** 遊んでいる人の名前を出す（サーバー。null なら、誰も遊んでいない）。 */
    void player(@Nullable String name) {
        who = name == null ? "" : name;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** 組み直したら、遊んでいた人はもう出されている。 */
    @Override protected void onScreenFormed(int width, int height) { if (!who.isEmpty()) player(null); }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        tag.putString("Who", who);
        return tag;
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        who = tag.getString("Who");
    }

    // ------------------------------------------------------------------ ブロック

    static final class Case extends EnderScreenBlock {
        /** 中の世界に置いたモニターか。いつも消えたままにする（中の世界の中で、もう 1 つの中の世界は開けない）。 */
        private static boolean nested(Level level) { return level.dimension() == InnerWorld.KEY; }

        Case() { super(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.5f, 6).sound(SoundType.GLASS), () -> type); }

        /** 置くたびに、つながったモニターを 1 枚に組み直す（四角く並んでいない間は、1 つずつの画面になる）。 */
        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
            super.setPlacedBy(level, pos, state, placer, stack);
            if (!nested(level)) draw(level, pos);
        }

        /**
         * 表には、何も置かせない（押し続けて置くと、置いたばかりのモニターの前に次を置いてしまう）。遊び始めるのは、押した瞬間だけを見る {@link MonitorView}。
         * ほかの面は、隣にモニターを足せるように、何もしない。消えていれば（一部が壊れた後）映し直す。
         */
        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (!(level.getBlockEntity(pos) instanceof Monitor m) || hit.getDirection() != m.getFacing() || nested(level)) return InteractionResult.PASS;
            if (!m.isActive()) draw(level, pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    @SubscribeEvent
    static void onRegister(RegisterEvent event) {
        event.register(Registries.BLOCK, r -> r.register(ID, block = new Case()));
        event.register(Registries.BLOCK_ENTITY_TYPE, r -> r.register(ID, type = BlockEntityType.Builder.of(Monitor::new, block).build(null)));
        event.register(Registries.ITEM, r -> r.register(ID, new BlockItem(block, new Item.Properties().component(DataComponents.ITEM_NAME, Component.literal("遊べるモニター")))));
    }
}
