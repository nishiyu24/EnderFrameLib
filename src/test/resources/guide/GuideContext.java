package com.example.mymod;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nishiyu.enderframelib.api.ClientSession;
import com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen;
import com.nishiyu.enderframelib.api.client.ItemSurfaceSpec;
import com.nishiyu.enderframelib.api.state.UIState;
import com.nishiyu.enderframelib.api.template.EnderScreenBlockEntity;
import io.github.bulixengine.extension.ElementBehavior;
import io.github.bulixengine.web.Document;
import io.github.bulixengine.web.Element;
import java.util.function.Supplier;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** 手引きの短い例が、書いてあるものとして使う物（EF13-6 の GuideCodeTest が、例の周りに置く）。 */
class GuideContext {
    static ServerPlayer player;
    static GameTestHelper helper;
    static MinecraftServer server;
    static BlockEntity blockEntity;
    static MachineEntity machine, crusher;
    static UIState state;
    static ClientSession session;
    static Document doc;
    static ItemStack stack;
    static ItemDisplayContext displayContext;
    static ItemSurfaceSpec spec;
    static PoseStack pose;
    static MultiBufferSource buffer;
    static Vec3 pos;
    static Entity boss;
    static int light;
    static double x, y, z;
    static String hudHtml, questHtml;
    static Goals goals;
    static final int CRUSH_TIME = 100;
    static Supplier<BlockEntityType<PanelBase>> TYPE; // 動かす試験（GuideRunsTest）が入れる

    static int countOf(ServerPlayer player) { return 0; }

    static void collect(ServerPlayer player, String value) {}

    static String renderBoard(MinecraftServer server) { return ""; }

    static boolean inRange(ItemStack stack) { return true; }

    static void save(String value) {}

    static void renderGears(MachineEntity machine, float partialTick, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {}

    interface Goals {
        String current();

        String next();
    }

    static final class MyComponents {
        static DataComponentType<String> PAGE;
    }

    static final class ClientMana {
        static int now() { return 0; }
    }

    static final class RecipePage {
        static String html() { return ""; }
    }

    record ChartBehavior(Element element) implements ElementBehavior {}

    static class MachineEntity extends EnderScreenBlockEntity {
        final SimpleContainer items = new SimpleContainer(3);
        int progress;

        MachineEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }
    }

    /** ブロックの画面のメソッドだけの例を置く所。 */
    static class PanelBase extends EnderScreenBlockEntity {
        PanelBase(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }
    }

    /** 画面のメソッドだけの例を置く所。 */
    static class ScreenBase extends AbstractEnderContainerScreen<AbstractContainerMenu> {
        boolean dialogOpen;

        ScreenBase(AbstractContainerMenu menu, Inventory inventory, Component title) { super(menu, inventory, title); }
    }
}
