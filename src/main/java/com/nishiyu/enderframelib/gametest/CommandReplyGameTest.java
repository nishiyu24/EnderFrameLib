package com.nishiyu.enderframelib.gametest;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.server.EnderFrameServerState;
import com.nishiyu.enderframelib.server.state.UIStateManager;
import net.minecraft.commands.CommandSource;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/** コマンドの返事は言語ファイルの鍵で送り、サーバーのコンソールでは英語の文になる（EF5-6）。 */
@GameTestHolder(EnderFrameLib.MODID)
@PrefixGameTestTemplate(false)
public class CommandReplyGameTest {

    @GameTest(template = "empty_floor", batch = "command_replies", timeoutTicks = 100)
    public static void repliesAreTranslatable(GameTestHelper helper) {
        reply(helper, "ef hologram remove nobody_has_this", "Hologram not found: nobody_has_this");
        reply(helper, "ef session info nobody_has_this", "Session not found: nobody_has_this");
        reply(helper, "ef hologram spawn reply_check 0 -60 0 mymod:menu/shop", "Datapack UI not found: mymod:menu/shop (place it at data/mymod/enderframe_ui/menu/shop.html)");
        UIStateManager.getOrCreatePage("mymod:board");
        reply(helper, "ef session clear mymod:board", "Cleared session: mymod:board");
        helper.assertTrue(EnderFrameServerState.isEmpty(), "left over: " + EnderFrameServerState.describeState());
        helper.succeed();
    }

    private static void reply(GameTestHelper helper, String command, String wanted) {
        List<Component> said = new ArrayList<>();
        MinecraftServer server = helper.getLevel().getServer();
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSource(new CommandSource() {
            @Override public void sendSystemMessage(Component message) { said.add(message); }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
        }), command);
        String text = String.join("\n", said.stream().map(Component::getString).toList());
        helper.assertTrue(text.equals(wanted), command + " の返事: " + text);
        helper.assertTrue(translatable(said.getFirst()), command + " の返事が、鍵でなく文で送られている");
    }

    /** 失敗の返事は、Minecraft が赤い空の文に包む。 */
    private static boolean translatable(Component message) {
        return message.getContents() instanceof TranslatableContents t && t.getKey().startsWith("commands.enderframelib.")
                || message.getSiblings().stream().anyMatch(CommandReplyGameTest::translatable);
    }
}
