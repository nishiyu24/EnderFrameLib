package com.nishiyu.enderframelib.content;

import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.server.display.DisplayRodMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * ディスプレイ制御棒。右クリックで設定メニューを開く。
 *
 * <ul>
 *   <li>ディスプレイブロックへ: その画面に映すサイトを選ぶ（隣り合うブロックとつなぎ直す）。頁が映っていれば、しゃがんで使う（EF5-1）。</li>
 *   <li>それ以外（空中・普通のブロック）へ: 目の前に出すフローティング画面と、オフハンドの空アイテムを設定する。</li>
 * </ul>
 */
public class DisplayRodItem extends Item {

    public DisplayRodItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        if (!(level.getBlockEntity(context.getClickedPos()) instanceof EnderScreenBlockEntity)) {
            // ディスプレイ以外のブロックは空中と同じ扱いにする（use に回る）
            return InteractionResult.PASS;
        }
        if (!level.isClientSide && context.getPlayer() instanceof ServerPlayer player) {
            DisplayRodMenu.openForBlock(player, context.getClickedPos());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!level.isClientSide && player instanceof ServerPlayer serverPlayer) {
            DisplayRodMenu.openForAir(serverPlayer);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("item.enderframelib.display_rod.tip.block").withStyle(net.minecraft.ChatFormatting.GRAY));
        tooltip.add(Component.translatable("item.enderframelib.display_rod.tip.air").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
