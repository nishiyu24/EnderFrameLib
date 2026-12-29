package com.nishiyu.enderframelib.server;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.nishiyu.enderframelib.api.Ui;
import com.nishiyu.enderframelib.api.WebScreenBlockEntity;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/** {@code /ef state}（テンプレート駆動の UIState）の木の組み立てと実装。{@link EnderFrameCommands} から分けた（M5-9b）。 */
final class StateCommands {

    private StateCommands() {}

    // ==========================================
    // 7. state — テンプレート駆動 UIState 操作
    // ==========================================

    static ArgumentBuilder<CommandSourceStack, ?> buildState() {
        return Commands.literal("state")
                // /ef state set <instance_id> <key> <value>
                .then(Commands.literal("set")
                        .then(Commands.argument("instance_id", StringArgumentType.string())
                                .suggests(EnderFrameCommands.SUGGEST_STATES)
                                .then(Commands.argument("key", StringArgumentType.word())
                                        .then(Commands.argument("value", StringArgumentType.greedyString())
                                                .executes(ctx -> setUiStateValue(
                                                        ctx.getSource(),
                                                        CommandArgs.str(ctx, "instance_id"),
                                                        CommandArgs.str(ctx, "key"),
                                                        CommandArgs.str(ctx, "value")))
                                        )
                                )
                        )
                )
                // /ef state set_block <pos> <key> <value>
                .then(Commands.literal("set_block")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .then(Commands.argument("key", StringArgumentType.word())
                                        .then(Commands.argument("value", StringArgumentType.greedyString())
                                                .executes(ctx -> {
                                                    BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
                                                    BlockEntity be = ctx.getSource().getLevel().getBlockEntity(pos);
                                                    BlockPos targetPos = (be instanceof EnderScreenBlockEntity screenBe && screenBe.getScreenMasterPos() != null)
                                                            ? screenBe.getScreenMasterPos() : pos;
                                                    return setUiStateValue(
                                                            ctx.getSource(),
                                                            Ui.Template.blockInstanceId(ctx.getSource().getLevel().dimension(), targetPos),
                                                            CommandArgs.str(ctx, "key"),
                                                            CommandArgs.str(ctx, "value"));
                                                })
                                        )
                                )
                        )
                )
                // /ef state open <pos> [<targets> [<template_id>]]
                .then(Commands.literal("open")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> openBlockUiState(
                                        ctx.getSource(),
                                        BlockPosArgument.getLoadedBlockPos(ctx, "pos"),
                                        List.of(ctx.getSource().getPlayerOrException()),
                                        ""))
                                .then(Commands.argument("targets", EntityArgument.players())
                                        .executes(ctx -> openBlockUiState(
                                                ctx.getSource(),
                                                BlockPosArgument.getLoadedBlockPos(ctx, "pos"),
                                                CommandArgs.targets(ctx),
                                                ""))
                                        .then(Commands.argument("template_id", ResourceLocationArgument.id())
                                                .suggests(EnderFrameCommands.SUGGEST_DATAPACK_UIS)
                                                .executes(ctx -> openBlockUiState(
                                                        ctx.getSource(),
                                                        BlockPosArgument.getLoadedBlockPos(ctx, "pos"),
                                                        CommandArgs.targets(ctx),
                                                        ResourceLocationArgument.getId(ctx, "template_id").toString())))
                                )
                        )
                )
                // /ef state info <instance_id>
                .then(Commands.literal("info")
                        .then(Commands.argument("instance_id", StringArgumentType.string())
                                .suggests(EnderFrameCommands.SUGGEST_STATES)
                                .executes(ctx -> infoUiState(ctx.getSource(), CommandArgs.str(ctx, "instance_id")))
                        )
                )
                // /ef state info_block <pos>
                .then(Commands.literal("info_block")
                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                .executes(ctx -> {
                                    BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "pos");
                                    BlockEntity be = ctx.getSource().getLevel().getBlockEntity(pos);
                                    BlockPos targetPos = (be instanceof EnderScreenBlockEntity screenBe && screenBe.getScreenMasterPos() != null)
                                            ? screenBe.getScreenMasterPos() : pos;
                                    return infoUiState(ctx.getSource(), Ui.Template.blockInstanceId(ctx.getSource().getLevel().dimension(), targetPos));
                                })
                        )
                )
                // /ef state clear <instance_id>
                .then(Commands.literal("clear")
                        .then(Commands.argument("instance_id", StringArgumentType.string())
                                .suggests(EnderFrameCommands.SUGGEST_STATES)
                                .executes(ctx -> clearUiState(ctx.getSource(), CommandArgs.str(ctx, "instance_id")))
                        )
                )
                // /ef state list
                .then(Commands.literal("list")
                        .executes(ctx -> listUiStates(ctx.getSource()))
                );
    }

    // ==========================================
    // 実装: UIState 操作
    // ==========================================

    static Object parseStateValue(String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        if ("true".equalsIgnoreCase(trimmed)) return Boolean.TRUE;
        if ("false".equalsIgnoreCase(trimmed)) return Boolean.FALSE;
        try {
            if (trimmed.contains(".")) {
                return Double.parseDouble(trimmed);
            }
            return Integer.parseInt(trimmed);
        } catch (NumberFormatException ignored) {
        }
        if (trimmed.length() >= 2 && ((trimmed.startsWith("\"") && trimmed.endsWith("\""))
                || (trimmed.startsWith("'") && trimmed.endsWith("'")))) {
            return trimmed.substring(1, trimmed.length() - 1);
        }
        return raw;
    }

    static int setUiStateValue(CommandSourceStack source, String instanceId, String key, String rawValue) {
        UIState state = UIStateManager.findState(instanceId);
        if (state == null) {
            return Replies.fail(source, "state.none", instanceId);
        }
        Object parsed = parseStateValue(rawValue);
        state.set(key, parsed);
        Replies.done(source, "state.updated", instanceId, key, parsed);
        return 1;
    }

    static int openBlockUiState(
            CommandSourceStack source,
            BlockPos pos,
            Collection<ServerPlayer> targets,
            String explicitTemplateId
    ) {
        ServerLevel level = source.getLevel();
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) {
            return Replies.fail(source, "state.no_block", pos.toShortString());
        }
        if (be instanceof EnderScreenBlockEntity screenBe && screenBe.getScreenMasterPos() != null) {
            BlockEntity master = level.getBlockEntity(screenBe.getScreenMasterPos());
            if (master != null) be = master;
        }
        String templateId = explicitTemplateId;
        if (templateId == null || templateId.isEmpty()) {
            UIState open = UIStateManager.findState(Ui.Template.blockInstanceId(be));
            if (open != null) templateId = open.templateId(); // 名前を省いたら、今ある状態を開く（別の名前で作り直さない）
        }
        if ((templateId == null || templateId.isEmpty()) && be instanceof WebScreenBlockEntity webBe) {
            templateId = webBe.getTemplateId();
        }
        if (templateId == null || templateId.isEmpty()) {
            templateId = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(be.getType()).toString();
        }
        String shown = be instanceof WebScreenBlockEntity webBe ? webBe.getTemplateId() : null;
        if (shown != null && !shown.equals(templateId)) {
            return Replies.fail(source, "state.other_template", shown);
        }
        UIState state;
        try {
            state = UIStateManager.getOrCreateBlockEntityState(templateId, be);
        } catch (IllegalStateException e) { // このブロックの画面は、サーバーの HTML の頁を映している
            return Replies.fail(source, "ui.conflict", Ui.Template.blockInstanceId(be));
        }
        for (ServerPlayer player : targets) {
            state.addViewer(player);
        }
        Replies.done(source, "state.opened", state.instanceId(), templateId, targets.size());
        return targets.size();
    }

    static int infoUiState(CommandSourceStack source, String instanceId) {
        UIState state = UIStateManager.findState(instanceId);
        if (state == null) {
            return Replies.fail(source, "state.none", instanceId);
        }
        Replies.tell(source, "state.info", state.instanceId(), state.templateId() != null ? state.templateId() : "-", state.viewers().size(), state.snapshot());
        return 1;
    }

    static int clearUiState(CommandSourceStack source, String instanceId) {
        UIState state = UIStateManager.findState(instanceId);
        if (state == null) {
            return Replies.fail(source, "state.none", instanceId);
        }
        state.close(); // 登録を外すだけでは、見ている人の画面が、値の届かないまま残る
        Replies.done(source, "state.cleared", instanceId);
        return 1;
    }

    static int listUiStates(CommandSourceStack source) {
        Set<String> ids = UIStateManager.stateIds();
        if (ids.isEmpty()) {
            Replies.tell(source, "state.empty");
            return 0;
        }
        Replies.tell(source, "state.list", ids.size(), String.join(", ", ids));
        return ids.size();
    }
}
