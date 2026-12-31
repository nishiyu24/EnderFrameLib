package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.EnderFrameLib;
import dev.latvian.mods.kubejs.event.EventExit;
import dev.latvian.mods.kubejs.event.EventResult;
import dev.latvian.mods.kubejs.event.KubeEvent;
import dev.latvian.mods.kubejs.typings.Info;
import dev.latvian.mods.rhino.Context;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * ページの動作（{@code EnderFrameEvents.action} と {@code page.on}）。値はクライアントが送った文字なので、長さはここで切り、型は {@link #integer} など
 * で読ませる（合わなければ、受け手をそこで終える。書き換えたクライアントの値で、スクリプトを失敗させない）。
 */
public final class PageAction implements KubeEvent {
    private static final int MAX_LENGTH = 4096, MAX_ELEMENT = 64;

    private final ScriptPage page;
    private final @Nullable Player player;
    private final String name, value, element, type;

    /** @param event DOM のイベントの名前（{@code onclick}） */
    PageAction(ScriptPage page, @Nullable Player player, String name, String value, String element, String event) {
        this.page = page;
        this.player = player;
        this.name = name;
        this.value = value;
        this.element = element;
        this.type = event.startsWith("on") ? event.substring(2) : event;
    }

    /** スクリプトへ渡す形。長すぎて渡せなければ null。 */
    static @Nullable PageAction of(ScriptPage page, ServerPlayer player, String name, CompoundTag payload) {
        String value = payload.getString("Value"), element = payload.getString("ElementId");
        if (value.length() > MAX_LENGTH || element.length() > MAX_ELEMENT) {
            EnderFrameLib.LOGGER.debug("操作の値が長すぎるので、スクリプトへ渡さない（{} 文字）: {}", value.length(), name);
            return null;
        }
        return new PageAction(page, player, name, value, element, payload.getString("EventName"));
    }

    @Info("The page the action came from.")
    public ScriptPage getPage() { return page; }

    @Info("The player who did it.")
    public @Nullable Player getPlayer() { return player; }

    @Info("The name of the action: 'buy' for onclick=\"server:buy:3\".")
    public String getName() { return name; }

    @Info("The value as text: '3' for onclick=\"server:buy:3\", or what the field holds. At most 4096 characters. In a server script it comes from the client, so check it: integer(1, 64), oneOf(['a', 'b']), text(20).")
    public String getValue() { return value; }

    @Info("The id of the element, or ''.")
    public String getElement() { return element; }

    @Info("The kind of the event in the page, such as 'click' or 'change'.")
    public String getType() { return type; }

    @Info("The value as a whole number from min to max. Anything else ends this handler and the action.")
    public int integer(Context cx, int min, int max) throws EventExit {
        try {
            int number = Integer.parseInt(value.trim());
            if (number >= min && number <= max) return number;
        } catch (NumberFormatException e) {
            throw refused(cx);
        }
        throw refused(cx);
    }

    @Info("The value as a number from min to max. Anything else ends this handler and the action.")
    public double number(Context cx, double min, double max) throws EventExit {
        try {
            double number = Double.parseDouble(value.trim());
            if (number >= min && number <= max) return number;
        } catch (NumberFormatException e) {
            throw refused(cx);
        }
        throw refused(cx);
    }

    @Info("The value when it is one of these. Anything else ends this handler and the action.")
    public String oneOf(Context cx, List<String> allowed) throws EventExit {
        if (allowed.contains(value)) return value;
        throw refused(cx);
    }

    @Info("The value when it is not longer than this. A longer one ends this handler and the action.")
    public String text(Context cx, int maxLength) throws EventExit {
        if (value.length() <= maxLength) return value;
        throw refused(cx);
    }

    private static EventExit refused(Context cx) { return EventResult.Type.INTERRUPT_FALSE.exit(cx, null); }
}
