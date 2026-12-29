package com.nishiyu.enderframelib.server;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.server.state.UiIds;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.commands.synchronization.SingletonArgumentInfo;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.RegisterEvent;

import java.util.Collection;
import java.util.List;

/**
 * セッション・状態・ホログラムの ID と、チャンネルの名前の引数。次の空白までを、囲まずに読む。Minecraft の字句の引数（{@code word}・{@code string}）は
 * {@code :} と {@code /} の前で切るので、{@code mymod:stats} も、Tab の候補に出る {@code block:minecraft:overworld/1,64,-3} も打てない（EF6-2）。
 * 打っている最中の誤りを赤く出せるように、クライアントも同じ型を持つ。
 */
public final class IdArgument implements ArgumentType<String> {
    private static final DynamicCommandExceptionType INVALID = new DynamicCommandExceptionType(id -> Replies.text("ui.invalid_id", id));

    private IdArgument() {}

    static IdArgument id() {
        return new IdArgument();
    }

    public static void register(IEventBus modEventBus) {
        modEventBus.addListener(RegisterEvent.class, event -> event.register(Registries.COMMAND_ARGUMENT_TYPE, helper -> helper.register(
                ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "id"),
                ArgumentTypeInfos.registerByClass(IdArgument.class, SingletonArgumentInfo.contextFree(IdArgument::id)))));
    }

    @Override
    public String parse(StringReader reader) throws CommandSyntaxException {
        int start = reader.getCursor();
        while (reader.canRead() && reader.peek() != ' ') reader.skip();
        String id = reader.getString().substring(start, reader.getCursor());
        if (UiIds.isValid(id)) return id;
        reader.setCursor(start);
        throw INVALID.createWithContext(reader, id);
    }

    @Override
    public Collection<String> getExamples() {
        return List.of("my_board", "mymod:stats", "block:minecraft:overworld/1,64,-3");
    }
}
