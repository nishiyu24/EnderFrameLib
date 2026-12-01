package com.nishiyu.enderframelib.server;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.nishiyu.enderframelib.api.template.EnderScreenItem;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

import java.util.Collection;
import java.util.List;

/** {@code /ef item}（手持ちのスクリーンアイテム）の木の組み立てと実装。{@link EnderFrameCommands} から分けた（M5-9b）。 */
@org.jetbrains.annotations.ApiStatus.Internal
final class ItemCommands {

    private ItemCommands() {}

    // ==========================================
    // 4. item — 手持ちスクリーンアイテム操作
    // ==========================================

    static ArgumentBuilder<CommandSourceStack, ?> buildItem() {
        return Commands.literal("item")
                // /ef item give [<targets> [<ui_id> [<px_w> <px_h> [<session_id>]]]]
                .then(Commands.literal("give")
                        .executes(ctx -> giveScreenItem(
                                ctx.getSource(),
                                List.of(ctx.getSource().getPlayerOrException()),
                                EnderFrameCommands.DEFAULT_SURFACE_UI,
                                EnderFrameCommands.SURFACE_DEFAULT_WIDTH, EnderFrameCommands.SURFACE_DEFAULT_HEIGHT, ""))
                        .then(Commands.argument("targets", EntityArgument.players())
                                .executes(ctx -> giveScreenItem(
                                        ctx.getSource(),
                                        CommandArgs.targets(ctx),
                                        EnderFrameCommands.DEFAULT_SURFACE_UI,
                                        EnderFrameCommands.SURFACE_DEFAULT_WIDTH, EnderFrameCommands.SURFACE_DEFAULT_HEIGHT, ""))
                                .then(Commands.argument("ui_id", ResourceLocationArgument.id())
                                        .suggests(EnderFrameCommands.SUGGEST_DATAPACK_UIS)
                                        .executes(ctx -> giveScreenItem(
                                                ctx.getSource(),
                                                CommandArgs.targets(ctx),
                                                CommandArgs.uiId(ctx),
                                                EnderFrameCommands.SURFACE_DEFAULT_WIDTH, EnderFrameCommands.SURFACE_DEFAULT_HEIGHT, ""))
                                        .then(Commands.argument("px_w", IntegerArgumentType.integer(EnderFrameCommands.MIN_SIZE, EnderFrameCommands.MAX_WIDTH))
                                                .then(Commands.argument("px_h", IntegerArgumentType.integer(EnderFrameCommands.MIN_SIZE, EnderFrameCommands.MAX_HEIGHT))
                                                        .executes(ctx -> giveScreenItem(
                                                                ctx.getSource(),
                                                                CommandArgs.targets(ctx),
                                                                CommandArgs.uiId(ctx),
                                                                CommandArgs.num(ctx, "px_w"), CommandArgs.num(ctx, "px_h"), ""))
                                                        .then(Commands.argument("session_id", StringArgumentType.word())
                                                                .executes(ctx -> giveScreenItem(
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
                                                        .then(Commands.argument("session_id", StringArgumentType.word())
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
                        .then(Commands.argument("session_id", StringArgumentType.string())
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

    static int giveScreenItem(
            CommandSourceStack source,
            Collection<ServerPlayer> targets,
            ResourceLocation uiId,
            int pxW,
            int pxH,
            String customSessionId
    ) {
        String html = EnderFrameCommands.resolveServerHtml(uiId);
        if (html == null) {
            source.sendFailure(Component.literal("Datapack UI not found: " + uiId));
            return 0;
        }
        String sessionId = (customSessionId == null || customSessionId.isEmpty())
                ? ("item_" + uiId.getNamespace() + "_" + uiId.getPath().replace('/', '_'))
                : customSessionId;
        if (!WebSessionManager.isValidSessionId(sessionId)) {
            source.sendFailure(Component.literal("Invalid session id: " + sessionId));
            return 0;
        }

        WebSession session = WebSessionManager.getOrCreateStandaloneSession(sessionId, pxW, pxH);
        session.loadHtml(html);

        Item item = BuiltInRegistries.ITEM.containsKey(EnderFrameCommands.SCREEN_ITEM_ID)
                ? BuiltInRegistries.ITEM.get(EnderFrameCommands.SCREEN_ITEM_ID)
                : Items.FILLED_MAP;

        for (ServerPlayer player : targets) {
            ItemStack stack = new ItemStack(item);
            setItemSessionId(stack, sessionId);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("EnderScreen [" + uiId + "]"));
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false);
            }
            WebSessionManager.forceSyncToPlayer(player, sessionId);
        }

        source.sendSuccess(() -> Component.literal(
                "Gave screen item (" + uiId + ", session=" + sessionId + ") to " + targets.size() + " player(s)."), true);
        return targets.size();
    }

    static int bindHeldItemUi(
            CommandSourceStack source,
            Collection<ServerPlayer> targets,
            ResourceLocation uiId,
            int pxW,
            int pxH,
            String customSessionId
    ) {
        String html = EnderFrameCommands.resolveServerHtml(uiId);
        if (html == null) {
            source.sendFailure(Component.literal("Datapack UI not found: " + uiId));
            return 0;
        }
        String sessionId = (customSessionId == null || customSessionId.isEmpty())
                ? ("item_" + uiId.getNamespace() + "_" + uiId.getPath().replace('/', '_'))
                : customSessionId;
        if (!WebSessionManager.isValidSessionId(sessionId)) {
            source.sendFailure(Component.literal("Invalid session id: " + sessionId));
            return 0;
        }

        WebSession session = WebSessionManager.getOrCreateStandaloneSession(sessionId, pxW, pxH);
        session.loadHtml(html);

        int updated = bindSessionToHeldItems(source, targets, sessionId);
        if (updated > 0) {
            for (ServerPlayer player : targets) {
                WebSessionManager.forceSyncToPlayer(player, sessionId);
            }
        }
        return updated;
    }

    static int bindHeldItemSession(
            CommandSourceStack source,
            Collection<ServerPlayer> targets,
            String sessionId
    ) {
        if (!WebSessionManager.isValidSessionId(sessionId)) {
            source.sendFailure(Component.literal("Invalid session id: " + sessionId));
            return 0;
        }
        return bindSessionToHeldItems(source, targets, sessionId);
    }

    static int bindSessionToHeldItems(CommandSourceStack source, Collection<ServerPlayer> targets, String sessionId) {
        int count = 0;
        for (ServerPlayer player : targets) {
            ItemStack held = player.getItemInHand(InteractionHand.MAIN_HAND);
            if (held.isEmpty()) continue;
            if (!(held.getItem() instanceof EnderScreenItem) && !held.is(Items.FILLED_MAP)) {
                Item screenItem = BuiltInRegistries.ITEM.containsKey(EnderFrameCommands.SCREEN_ITEM_ID)
                        ? BuiltInRegistries.ITEM.get(EnderFrameCommands.SCREEN_ITEM_ID)
                        : Items.FILLED_MAP;
                ItemStack replaced = new ItemStack(screenItem, held.getCount());
                setItemSessionId(replaced, sessionId);
                player.setItemInHand(InteractionHand.MAIN_HAND, replaced);
            } else {
                setItemSessionId(held, sessionId);
            }
            count++;
        }
        if (count == 0) {
            source.sendFailure(Component.literal("Target player(s) are not holding an item in main hand."));
            return 0;
        }
        int finalCount = count;
        source.sendSuccess(() -> Component.literal("Bound session '" + sessionId + "' to held item for " + finalCount + " player(s)."), true);
        return count;
    }

    static void setItemSessionId(ItemStack stack, String sessionId) {
        CustomData existing = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
        CompoundTag tag = existing.copyTag();
        tag.putString("SessionId", sessionId);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }
}
