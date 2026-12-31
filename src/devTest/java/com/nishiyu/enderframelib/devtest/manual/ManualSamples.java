package com.nishiyu.enderframelib.devtest.manual;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.context.CommandContext;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.template.EnderScreenBlock;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.List;

/**
 * 人の手で回す 7H-7 のサンプルのうち、サーバーの側（M6f-7H-7。開発の起動だけにあり、配布 JAR に入らない）。
 *
 * <ul>
 *   <li>ブロック {@code enderframelib:devtest_speaker_screen}: スピーカーへ結べる画面（{@link SpeakerScreenBlockEntity}）。
 *       並べて {@code /ef screen load} でページを読み込む。</li>
 *   <li>命令 {@code /efdev speaker <画面> <スピーカー>}・{@code /efdev speaker <画面> clear}: 画面の左下（master）のブロックに
 *       スピーカーの位置を結ぶ・外す。音は結んだ位置から出る。</li>
 * </ul>
 *
 * <p>画面の側のサンプル（{@code /efdevc canvas}・{@code /efdevc drop}）は {@link ManualSamplesClient}。手順は
 * {@code docs/TEST_SPEC_MANUAL_7H7.html}。</p>
 */
@EventBusSubscriber(modid = EnderFrameLib.MODID)
public final class ManualSamples {
    public static final ResourceLocation SPEAKER_SCREEN_ID = ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "devtest_speaker_screen");
    /** 登録の出来事の中で作る（Block の作り手はレジストリに触る）。 */
    public static Block SPEAKER_SCREEN;
    public static BlockEntityType<SpeakerScreenBlockEntity> SPEAKER_SCREEN_ENTITY;

    private ManualSamples() {}

    @SubscribeEvent
    static void onRegisterCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("efdev").then(Commands.literal("speaker")
                .requires(s -> s.hasPermission(2))
                .then(Commands.argument("screen", BlockPosArgument.blockPos())
                        .then(Commands.literal("clear").executes(ctx -> link(ctx, List.of())))
                        .then(Commands.argument("speaker", BlockPosArgument.blockPos())
                                .executes(ctx -> link(ctx, List.of(BlockPosArgument.getLoadedBlockPos(ctx, "speaker"))))))));
    }

    private static int link(CommandContext<CommandSourceStack> ctx, List<BlockPos> speakers) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        BlockPos pos = BlockPosArgument.getLoadedBlockPos(ctx, "screen");
        if (!(ctx.getSource().getLevel().getBlockEntity(pos) instanceof SpeakerScreenBlockEntity be)) {
            ctx.getSource().sendFailure(Component.literal(pos.toShortString() + " はスピーカーを結べる画面（devtest_speaker_screen）でない"));
            return 0;
        }
        BlockPos master = be.getScreenMasterPos();
        SpeakerScreenBlockEntity target = master != null && ctx.getSource().getLevel().getBlockEntity(master) instanceof SpeakerScreenBlockEntity m ? m : be;
        target.setLinkedSpeakers(speakers);
        EnderFrameLib.LOGGER.info("[efl_sample] speaker {} = {}", target.getBlockPos().toShortString(), speakers);
        ctx.getSource().sendSuccess(() -> Component.literal("画面 " + target.getBlockPos().toShortString() + " のスピーカー: "
                + (speakers.isEmpty() ? "なし" : speakers.get(0).toShortString())), false);
        return Command.SINGLE_SUCCESS;
    }

    /** ブロックとブロックエンティティの種類を登録する（MOD のバス。NeoForge が出来事の種類からバスを選ぶ）。 */
    @EventBusSubscriber(modid = EnderFrameLib.MODID)
    static final class Registration {
        private Registration() {}

        @SubscribeEvent
        static void onRegister(RegisterEvent event) {
            event.register(Registries.BLOCK, helper -> {
                SPEAKER_SCREEN = new EnderScreenBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK)
                        .strength(1.5f, 6.0f).sound(SoundType.GLASS), () -> SPEAKER_SCREEN_ENTITY);
                helper.register(SPEAKER_SCREEN_ID, SPEAKER_SCREEN);
            });
            event.register(Registries.BLOCK_ENTITY_TYPE, helper -> {
                SPEAKER_SCREEN_ENTITY = BlockEntityType.Builder.of(SpeakerScreenBlockEntity::new, SPEAKER_SCREEN).build(null);
                helper.register(SPEAKER_SCREEN_ID, SPEAKER_SCREEN_ENTITY);
            });
        }
    }
}
