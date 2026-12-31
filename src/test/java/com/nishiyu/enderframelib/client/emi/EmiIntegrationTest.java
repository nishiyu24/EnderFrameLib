package com.nishiyu.enderframelib.client.emi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import com.nishiyu.enderframelib.MinecraftTestBootstrap;
import com.nishiyu.enderframelib.client.gui.ViewerProbe;
import dev.emi.emi.api.EmiExclusionArea;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.widget.Bounds;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.gui.screens.Screen;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

/** EMI との連携（EF7-5）を、EMI の API の型だけで動かす。アイテムの受け渡しは、EMI の本体と実機のスクリプト {@code viewer} で見る。 */
@ExtendWith(MinecraftTestBootstrap.class)
public class EmiIntegrationTest {
    @AfterEach
    void close() { ViewerProbe.close(); }

    @Test
    @DisplayName("どの画面にも効く口で 3 つを登録し、一覧の避ける所はページの範囲")
    @SuppressWarnings("unchecked")
    void thePagesAreasAreHandedToEmi() throws ReflectiveOperationException {
        Map<String, Object> registered = new HashMap<>();
        new EmiIntegration().register((EmiRegistry) Proxy.newProxyInstance(EmiRegistry.class.getClassLoader(), new Class<?>[] {EmiRegistry.class}, (self, method, args) -> {
            registered.put(method.getName(), args[0]);
            return null;
        }));
        assertEquals(Set.of("addGenericExclusionArea", "addGenericStackProvider", "addGenericDragDropHandler"), registered.keySet());
        ViewerProbe screen = ViewerProbe.open();
        List<List<Integer>> areas = new ArrayList<>();
        ((EmiExclusionArea<Screen>) registered.get("addGenericExclusionArea")).addExclusionArea(screen, (Bounds b) -> areas.add(List.of(b.x(), b.y(), b.width(), b.height())));
        assertFalse(areas.isEmpty());
        assertEquals(ViewerProbe.areas(screen.getWebExclusionZones()), areas);
    }
}
