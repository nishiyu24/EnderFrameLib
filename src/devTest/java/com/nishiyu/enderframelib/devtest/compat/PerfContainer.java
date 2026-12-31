package com.nishiyu.enderframelib.devtest.compat;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.client.AbstractEnderContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/** 計測の場面 D（EF0-1）: 54 枠のチェストを、ページの画面と、比べる相手の Minecraft のチェストの画面で開く。中身は回ごとに違う 54 種類のアイテム。 */
final class PerfContainer {
    static final String SESSION = "perf_container";
    private static final int BOX = 54;
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(EnderFrameLib.MODID, "devtest_perf_container");
    private static final MenuType<Menu> MENU = new MenuType<>((id, inventory) -> new Menu(id, inventory, new SimpleContainer(BOX)), FeatureFlags.VANILLA_SET);

    private PerfContainer() {}

    /** {@code round} 番目の中身。アイテムの絵を初めて作る費用も入るように、前の回と重ならない。 */
    private static Container filled(int round) {
        SimpleContainer box = new SimpleContainer(BOX);
        var items = BuiltInRegistries.ITEM.stream().filter(i -> i != Items.AIR).skip((long) round * BOX).limit(BOX).toList();
        for (int i = 0; i < BOX; i++) box.setItem(i, new ItemStack(items.get(i)));
        return box;
    }

    /** {@link #filled} と同じ 54 個を、{@code item:} の絵で並べたページ（アイテムを Minecraft が直に描く枠と違い、絵を作って貼る）。 */
    static String pictures(int round) {
        StringBuilder b = new StringBuilder("<style>body{margin:7px;background:#c6c6c6}main{display:grid;grid-template-columns:repeat(9,18px)}</style><main>");
        Container box = filled(round);
        for (int i = 0; i < BOX; i++) b.append("<img src='item:").append(BuiltInRegistries.ITEM.getKey(box.getItem(i).getItem())).append("'>");
        return b.append("</main>").toString();
    }

    static void open(ServerPlayer player, int round) {
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new Menu(id, inventory, filled(round)), Component.literal("perf")));
    }

    static void openVanilla(ServerPlayer player, int round) {
        player.openMenu(new SimpleMenuProvider((id, inventory, p) -> ChestMenu.sixRows(id, inventory, filled(round)), Component.literal("perf")));
    }

    @EventBusSubscriber(modid = EnderFrameLib.MODID)
    static final class Registration {
        private Registration() {}

        @SubscribeEvent
        static void onRegister(RegisterEvent event) { event.register(Registries.MENU, helper -> helper.register(ID, MENU)); }
    }

    @EventBusSubscriber(modid = EnderFrameLib.MODID, value = Dist.CLIENT)
    static final class Client {
        private Client() {}

        @SubscribeEvent
        static void onRegisterScreens(RegisterMenuScreensEvent event) { event.<Menu, Screen>register(MENU, Screen::new); }
    }

    static final class Menu extends AbstractContainerMenu {
        Menu(int id, Inventory inventory, Container box) {
            super(MENU, id);
            for (int i = 0; i < BOX; i++) addSlot(new Slot(box, i, 0, 0));
            for (int i = 0; i < 36; i++) addSlot(new Slot(inventory, (i + 9) % 36, 0, 0));
        }

        @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

        @Override public boolean stillValid(Player player) { return true; }
    }

    static final class Screen extends AbstractEnderContainerScreen<Menu> {
        Screen(Menu menu, Inventory inventory, Component title) {
            super(menu, inventory, title, SESSION, 178, 222);
        }

        @Override
        protected String buildInitialHtml() {
            StringBuilder b = new StringBuilder("""
                    <!DOCTYPE html><html><head><style>
                    body { margin: 0; padding: 7px; background: #c6c6c6; font: 9px sans-serif; color: #3f3f3f }
                    main { display: grid; grid-template-columns: repeat(9, 18px) } h1 { font-size: 9px; margin: 0 0 4px }
                    main div { width: 18px; height: 18px; box-sizing: border-box; background: #8b8b8b; border: 1px solid #373737 }
                    main div:hover { background: #a0a0c0 }
                    </style></head><body><h1>Perf</h1><main>""");
            for (int i = 0; i < BOX + 36; i++) b.append("<div data-slot=\"").append(i).append("\"></div>");
            return b.append("</main></body></html>").toString();
        }
    }
}
