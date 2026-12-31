package com.nishiyu.enderframelib.devtest.mcworld;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.portal.DimensionTransition;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * 中のワールドと外のワールドの境（サーバー）。中の次元の名前は外と同じなので、名前で物を覚える所が 2 つを取り違えないように、越える物をここで止める。
 * ポータルと画面のブロックは、{@link InnerLevel} も見る。
 */
@EventBusSubscriber(modid = McWorld.OWNER)
final class InnerBounds {
    private InnerBounds() {}

    /** 中から外へも、外から中へも、エンティティは移れない。行き先は名前で来るので、今の表（中の処理の間は中の次元）で引いて見分ける。MOD が足した次元は、いつも外の物。 */
    @SubscribeEvent
    static void onTravel(EntityTravelToDimensionEvent e) {
        var server = e.getEntity().getServer();
        if (server != null && e.getEntity().level() instanceof InnerLevel != server.getLevel(e.getDimension()) instanceof InnerLevel) e.setCanceled(true);
    }

    /** 中の人の復活する所を、ほかの MOD が外の次元に替えても、中の初めの場所にする。 */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onRespawn(PlayerRespawnPositionEvent e) {
        if (e.getEntity().level() instanceof InnerLevel l && !(e.getDimensionTransition().newLevel() instanceof InnerLevel)) {
            e.setDimensionTransition(new DimensionTransition(l.owner().levels().overworld(), e.getEntity(), DimensionTransition.DO_NOTHING));
        }
    }

    /** 持ち主の MOD のアイテム（次元の名前で、外のワールドに画面を出す棒など）と、画面のブロックは、中では使えない。 */
    private static <E extends PlayerInteractEvent & ICancellableEvent> boolean refused(E e) {
        ItemStack held = e.getItemStack();
        if (!(e.getLevel() instanceof InnerLevel l) || held.isEmpty()) return false;
        boolean screen = held.getItem() instanceof BlockItem b && l.screen(b.getBlock().defaultBlockState());
        if (!screen && !BuiltInRegistries.ITEM.getKey(held.getItem()).getNamespace().startsWith(McWorld.OWNER)) return false;
        e.setCanceled(true);
        e.getEntity().containerMenu.sendAllDataToRemote(); // クライアントは、もう置けたつもりで 1 つ減らしている
        e.getEntity().displayClientMessage(Component.literal("中のワールドでは使えません").withStyle(ChatFormatting.RED), true);
        return true;
    }

    @SubscribeEvent static void onUse(PlayerInteractEvent.RightClickItem e) { if (refused(e)) e.setCancellationResult(InteractionResult.FAIL); }

    @SubscribeEvent static void onUse(PlayerInteractEvent.RightClickBlock e) { if (refused(e)) e.setCancellationResult(InteractionResult.FAIL); }

    /** 前の版の中のワールドに置いてある、画面のブロックの中身を捨てる。塊が人に届くとき、画面として覚えられるため。 */
    @SubscribeEvent
    static void onChunk(ChunkEvent.Load e) {
        if (!(e.getLevel() instanceof InnerLevel) || !(e.getChunk() instanceof LevelChunk chunk)) return;
        for (BlockEntity b : List.copyOf(chunk.getBlockEntities().values())) if (Monitor.screen(b)) chunk.removeBlockEntity(b.getBlockPos());
    }

    /**
     * コピーで開いたワールドにあるコマンドブロックと看板の命令は、実行しない。得点・難しさ・予約（{@code /schedule}）などは外のワールドに効くのに、誰が書いた命令か
     * 分からないため。{@code /mcworld run} だけを通す。
     */
    @SubscribeEvent
    static void onCommand(CommandEvent e) {
        if (e.getParseResults().getContext().getSource().getLevel() instanceof InnerLevel l && l.owner().file().copied && !l.owner().commanded()) e.setCanceled(true);
    }

    // ------------------------------------------------------------------ 外の人と同じ UUID の人

    // コピーで開いたワールドの中の人は、外の人と同じ UUID のことがある（{@link Records}）。人を UUID で覚える MOD（EnderFrameLib も）が、中の人の移動や塊の
    // 出入りを外の人の物と取り違えないよう、これらの催しを受け取る間だけ、いつもの中のワールドと同じ別の UUID に見せる。

    @SubscribeEvent(priority = EventPriority.HIGHEST) static void before(PlayerEvent.PlayerChangedDimensionEvent e) { InnerWorld.alias(e.getEntity(), true); }

    @SubscribeEvent(priority = EventPriority.LOWEST) static void after(PlayerEvent.PlayerChangedDimensionEvent e) { InnerWorld.alias(e.getEntity(), false); }

    @SubscribeEvent(priority = EventPriority.HIGHEST) static void before(PlayerTickEvent.Pre e) { InnerWorld.alias(e.getEntity(), true); }

    @SubscribeEvent(priority = EventPriority.LOWEST) static void after(PlayerTickEvent.Pre e) { InnerWorld.alias(e.getEntity(), false); }

    @SubscribeEvent(priority = EventPriority.HIGHEST) static void before(PlayerTickEvent.Post e) { InnerWorld.alias(e.getEntity(), true); }

    @SubscribeEvent(priority = EventPriority.LOWEST) static void after(PlayerTickEvent.Post e) { InnerWorld.alias(e.getEntity(), false); }

    @SubscribeEvent(priority = EventPriority.HIGHEST) static void before(ChunkWatchEvent.Watch e) { InnerWorld.alias(e.getPlayer(), true); }

    @SubscribeEvent(priority = EventPriority.LOWEST) static void after(ChunkWatchEvent.Watch e) { InnerWorld.alias(e.getPlayer(), false); }

    @SubscribeEvent(priority = EventPriority.HIGHEST) static void before(ChunkWatchEvent.Sent e) { InnerWorld.alias(e.getPlayer(), true); }

    @SubscribeEvent(priority = EventPriority.LOWEST) static void after(ChunkWatchEvent.Sent e) { InnerWorld.alias(e.getPlayer(), false); }

    @SubscribeEvent(priority = EventPriority.HIGHEST) static void before(ChunkWatchEvent.UnWatch e) { InnerWorld.alias(e.getPlayer(), true); }

    @SubscribeEvent(priority = EventPriority.LOWEST) static void after(ChunkWatchEvent.UnWatch e) { InnerWorld.alias(e.getPlayer(), false); }
}
