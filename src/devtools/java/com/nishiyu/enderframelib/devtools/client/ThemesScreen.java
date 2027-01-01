package com.nishiyu.enderframelib.devtools.client;

import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.api.state.PageControl;
import com.nishiyu.enderframelib.devtools.DevTools;
import com.nishiyu.enderframelib.resource.McResources;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;

/** テーマを見比べるページ（EF15-2）: 全ての部品とクラスを並べ、テーマを順に切り替える。切り替えは、{@code <link>} の中の {@code {{theme}}} だけでする。 */
public final class ThemesScreen extends AbstractEnderScreen {
    /** ページの部品（EF15-1）。 */
    static final List<PageControl> CONTROLS = List.of(PageControl.window("#window", ".mc-title"), PageControl.menu("#row", "#menu"), PageControl.tooltip("#tipped", "#tip"), PageControl.colorPicker("#color"));

    public ThemesScreen() {
        super(Component.translatable("enderframelib_devtools.screen.themes"), ResourceLocation.fromNamespaceAndPath(DevTools.MODID, "enderframe_ui/themes.html"));
        state().set("theme", McResources.THEMES.getFirst()).set("color", "#3c44aa").setList("themes", McResources.THEMES.stream().map(name -> Map.of("id", name)).toList());
    }

    @Override
    protected void registerWebActions() {
        CONTROLS.forEach(this::addControl);
        onAction("next", () -> turn(1));
        onAction("previous", () -> turn(-1));
        onAction("close", this::onClose);
    }

    private void turn(int by) {
        List<String> themes = McResources.THEMES;
        state().set("theme", themes.get(Math.floorMod(themes.indexOf(state().get("theme")) + by, themes.size())));
    }
}
