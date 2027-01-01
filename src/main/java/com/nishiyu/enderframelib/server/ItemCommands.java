package com.nishiyu.enderframelib.server;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.nishiyu.enderframelib.api.template.EnderScreenItem;
import com.nishiyu.enderframelib.server.state.UIStateImpl;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

import java.util.Collection;
import java.util.List;

/** {@code /ef item}（手持ちのスクリーンアイテム）の木の組み立てと実装。{@link EnderFrameCommands} から分けた（M5-9b）。 */
final class ItemCommands {

    private ItemCommands() {}

    // ==========================================
    // 4. item — 手持ちスクリーンアイテム操作
    // ==========================================

    static ArgumentBuilder<CommandSourceStack, ?> buildItem() {
        return Commands.literal("item")
                // /ef item bind <ui_id> [<targets> [<px_w> <px_h> [<session_id>]]]
                .then(Commands.literal("bind")
                        .then(Commands.argument("ui_id", ResourceLocationArgument.id())
                                .suggests(EnderFrameCommands.SUGGEST_DATAPACK_UIS)
                                .executes(ctx -> bindHeldItemUi(
                                        ctx.getSource(),
                                        List.of(ctx.getSource().getPlayerOrException()),
                                        CommandArgs.uiId(ctx),
                                        EnderFrameCommands.SURFACE_DEFAULT_WIDTH, EnderFrameCommands.SURFACE_DEFAULT_HEIGHT, ""))
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> bindHeldItemUi(
                                                ctx.getSource(),
                                                CommandArgs.targets(ctx),
                                                CommandArgs.uiId(ctx),
                                                EnderFrameCommands.SURFACE_DEFAULT_WIDTH, EnderFrameCommands.SURFACE_DEFAULT_HEIGHT, ""))
                                        .then(Commands.argument("px_w", IntegerArgumentType.integer(EnderFrameCommands.MIN_SIZE, EnderFrameCommands.MAX_WIDTH))
                                                .then(Commands.argument("px_h", IntegerArgumentType.integer(EnderFrameCommands.MIN_SIZE, EnderFrameCommands.MAX_HEIGHT))
                                                        .executes(ctx -> bindHeldItemUi(
                                                                ctx.getSource(),
                                                                CommandArgs.targets(ctx),
                                                                CommandArgs.uiId(ctx),
                                                                CommandArgs.num(ctx, "px_w"), CommandArgs.num(ctx, "px_h"), ""))
                                                        .then(Commands.argument("session_id", IdArgument.id())
                                                                .executes(ctx -> bindHeldItemUi(
                                                                        ctx.getSource(),
                                                                        CommandArgs.targets(ctx),
                                                                        CommandArgs.uiId(ctx),
                                                                        CommandArgs.num(ctx, "px_w"), CommandArgs.num(ctx, "px_h"),
                                                                        CommandArgs.str(ctx, "session_id"))))
                                                )
                                        )
                                )
                        )
                )
                // /ef item session <session_id> [<targets>]
                .then(Commands.literal("session")
                        .then(Commands.argument("session_id", IdArgument.id())
                                .suggests(EnderFrameCommands.SUGGEST_SESSIONS)
                                .executes(ctx -> bindHeldItemSession(
                                        ctx.getSource(),
                                        List.of(ctx.getSource().getPlayerOrException()),
                                        CommandArgs.str(ctx, "session_id")))
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> bindHeldItemSession(
                                                ctx.getSource(),
                                                CommandArgs.targets(ctx),
                                                CommandArgs.str(ctx, "session_id"))))
                        )
                );
    }

    // ==========================================
    // 実装: 手持ちアイテムスクリーン操作
    // ==========================================

    static int bindHeldItemUi(
            CommandSourceStack source,
            Collection<ServerPlayer> targets,
            ResourceLocation uiId,
            int pxW,
            int pxH,
            String customSessionId
    ) {
        String sessionId = sessionFor(uiId, customSessionId);
        if (targets.stream().allMatch(p -> p.getMainHandItem().isEmpty())) return Replies.fail(source, "item.not_held");
        if (!CommandArgs.canLoad(source, sessionId, uiId)) return 0;
        UiOpener.loadSavedUi(source.getServer(), sessionId, uiId, pxW, pxH);

        return bindHeldItemSession(source, targets, sessionId);
    }

    /** 手に持ったアイテムに映すページの ID。省けば UI の名前から作る。 */
    private static String sessionFor(ResourceLocation uiId, String customSessionId) {
        return customSessionId.isEmpty() ? UiOpener.nameOf("item_", uiId) : customSessionId;
    }

    static int bindHeldItemSession(CommandSourceStack source, Collection<ServerPlayer> targets, String sessionId) {
        int count = 0;
        for (ServerPlayer player : targets) {
            ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
            if (held.isEmpty()) continue;
            setSessionId(held, sessionId); // アイテムは替えない: どのアイテムに面があるかは、クライアントの MOD だけが知っている
            UiOpener.showContent(player, sessionId);
            count++;
        }
        if (count == 0) {
            return Replies.fail(source, "item.not_held");
        }
        Replies.done(source, "item.bound", sessionId, count);
        UIStateImpl page = UIStateManager.find(sessionId);
        if (page != null && page.hasPage() && !page.isPublic()) Replies.tell(source, "item.not_public", sessionId); // 渡した人の先では空になる（EF1-15）
        return count;
    }

    private static void setSessionId(ItemStack stack, String sessionId) {
        CompoundTag tag = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        tag.putString(EnderScreenItem.SESSION_KEY, sessionId);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }
}
