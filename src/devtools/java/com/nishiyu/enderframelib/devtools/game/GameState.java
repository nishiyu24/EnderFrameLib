package com.nishiyu.enderframelib.devtools.game;

import com.mojang.blaze3d.platform.Window;
import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.client.ItemSpecs;
import com.nishiyu.enderframelib.devtools.window.SharedWindow;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.Nullable;

/** 今のゲームの様子を、文で言う。Minecraft のスレッドで使う。 */
public final class GameState {
    /** 1 度に並べる部品の数。 */
    private static final int MOST_PARTS = 100;

    /** 前に見た、いちばん新しいチャットの行。 */
    private @Nullable Object seen;

    /** @param unit 窓の絵の 1 画素が、GUI のいくつか（場所は、窓の絵の画素で言う） */
    public List<String> lines(double unit) {
        Minecraft mc = Minecraft.getInstance();
        List<String> lines = new ArrayList<>();
        Screen screen = mc.screen;
        if (screen != null) screen(screen, unit, lines);
        if (mc.player != null && mc.level != null) world(mc, mc.player, screen == null, lines);
        else if (screen == null) lines.add("Loading.");
        if (mc.getOverlay() != null) lines.add("The game is still loading its resources.");
        return lines;
    }

    private static void screen(Screen screen, double unit, List<String> lines) {
        lines.add("Screen " + GameScreen.name(screen));
        String closed = GameScreen.closed(screen);
        if (closed != null) {
            lines.add("  " + closed);
            return;
        }
        String page = GameScreen.page(screen);
        if (page != null) lines.add((screen instanceof EnderScreen ? "  This screen is the page " : "  What is typed goes into the page ") + page + ". Use the page tools with that id for what is in it.");
        List<GameScreen.Part> parts = GameScreen.parts(screen);
        for (GameScreen.Part part : parts.subList(0, Math.min(parts.size(), MOST_PARTS))) lines.add("  " + part(part, unit));
        if (parts.size() > MOST_PARTS) lines.add("  … " + (parts.size() - MOST_PARTS) + " more");
        if (screen instanceof AbstractContainerScreen<?> container) slots(container, lines);
    }

    private static String part(GameScreen.Part part, double unit) {
        AbstractWidget w = part.widget();
        if (part.plain()) return "text \"" + part.text() + "\"";
        String kind = w instanceof EditBox ? "field" : w.getClass().getSimpleName().toLowerCase(Locale.ROOT), label = GameScreen.label(part);
        return (kind.isEmpty() ? "widget" : kind) + " \"" + label + "\"" + (w instanceof EditBox ? " holds \"" + part.text() + "\"" : "") + "  " + Math.round(w.getX() / unit) + "," + Math.round(w.getY() / unit) + " "
                + Math.round(w.getWidth() / unit) + "×" + Math.round(w.getHeight() / unit) + (w.active ? "" : "  disabled") + (w.isFocused() ? "  focused" : "");
    }

    private static void slots(AbstractContainerScreen<?> screen, List<String> lines) {
        List<Slot> all = screen.getMenu().slots;
        StringBuilder empty = new StringBuilder();
        for (int i = 0; i < all.size(); i++) {
            ItemStack stack = all.get(i).getItem();
            if (!stack.isEmpty()) lines.add("  slot " + i + owner(all.get(i)) + ": " + item(stack));
            else if (i == 0 || !all.get(i - 1).getItem().isEmpty()) {
                int end = i;
                while (end + 1 < all.size() && all.get(end + 1).getItem().isEmpty()) end++;
                empty.append(empty.isEmpty() ? "" : ", ").append(i).append(end > i ? "-" + end : "");
            }
        }
        if (!empty.isEmpty()) lines.add("  empty slots: " + empty);
        ItemStack carried = screen.getMenu().getCarried();
        if (!carried.isEmpty()) lines.add("  on the cursor: " + item(carried));
    }

    private static String owner(Slot slot) { return slot.container == Minecraft.getInstance().player.getInventory() ? " (player)" : ""; }

    static String item(ItemStack stack) {
        String text = ItemSpecs.text(stack);
        return text.length() > 200 ? text.substring(0, 200) + "…" : text;
    }

    private static void world(Minecraft mc, LocalPlayer player, boolean free, List<String> lines) {
        String mode = mc.gameMode == null ? "" : mc.gameMode.getPlayerMode().getName() + ", ";
        lines.add(String.format(Locale.ROOT, "Player at %.2f %.2f %.2f in %s, yaw %.0f pitch %.0f, %shealth %.0f, food %d", player.getX(), player.getY(), player.getZ(), mc.level.dimension().location(),
                (player.getYRot() % 360 + 540) % 360 - 180, player.getXRot(), mode, player.getHealth(), player.getFoodData().getFoodLevel()));
        if (!free) return;
        lines.add("Looking at " + target(mc));
        List<Entity> near = new ArrayList<>();
        for (Entity each : mc.level.entitiesForRendering()) if (each != player && each.distanceTo(player) <= 16) near.add(each);
        near.sort(Comparator.comparingDouble(each -> each.distanceTo(player)));
        if (!near.isEmpty()) lines.add("Near: " + near.stream().limit(10).map(each -> String.format(Locale.ROOT, "%s at %.1f %.1f %.1f", BuiltInRegistries.ENTITY_TYPE.getKey(each.getType()), each.getX(), each.getY() + each.getBbHeight() / 2, each.getZ())).collect(Collectors.joining("; ")) + (near.size() > 10 ? "; and " + (near.size() - 10) + " more" : ""));
        StringBuilder items = new StringBuilder();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.isEmpty()) items.append(items.isEmpty() ? "" : "; ").append(i < 9 ? "hotbar " + (i + 1) : "slot " + i).append(i < 9 && stack == player.getMainHandItem() ? " (in hand)" : "").append(" ").append(item(stack));
        }
        lines.add(items.isEmpty() ? "The inventory is empty." : "Inventory: " + items);
    }

    private static String target(Minecraft mc) {
        return switch (mc.hitResult) {
            case BlockHitResult hit when hit.getType() == BlockHitResult.Type.BLOCK -> {
                BlockPos at = hit.getBlockPos();
                yield "the block " + BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(at).getBlock()) + " at " + at.getX() + " " + at.getY() + " " + at.getZ() + ", its " + hit.getDirection().getName() + " side";
            }
            case EntityHitResult hit -> "the entity " + BuiltInRegistries.ENTITY_TYPE.getKey(hit.getEntity().getType()) + " \"" + hit.getEntity().getName().getString() + "\"";
            case null, default -> "nothing in reach";
        };
    }

    // ------------------------------------------------------------------ チャット

    /** 前に呼んだ後に出たチャットの行（古い順）。 */
    public List<String> chat() {
        List<?> all = messages();
        List<String> fresh = new ArrayList<>();
        for (Object message : all) {
            if (message == seen || fresh.size() == 50) break;
            fresh.add(text(message));
        }
        seen = all.isEmpty() ? null : all.getFirst();
        return fresh.reversed();
    }

    /** いちばん新しい行（待つときの目印）。 */
    static @Nullable Object newest() {
        List<?> all = messages();
        return all.isEmpty() ? null : all.getFirst();
    }

    /** {@code since} より新しい行に、{@code text} があるか。 */
    static boolean said(@Nullable Object since, String text) {
        for (Object message : messages()) {
            if (message == since) return false;
            if (text(message).contains(text)) return true;
        }
        return false;
    }

    /** 新しい順。 */
    private static List<?> messages() { return (List<?>) Inside.get(ChatComponent.class, "allMessages", Minecraft.getInstance().gui.getChat()); }

    private static String text(Object message) { return ((GuiMessage) message).content().getString(); }

    /** 窓の大きさ（ゲームの絵の大きさ）。DevTools のパネルが窓の右を使っていれば、それも言う。Minecraft のスレッドで。 */
    public static String window() {
        Window window = Minecraft.getInstance().getWindow();
        int game = window.getWidth(), all = SharedWindow.of(window).enderframelib$pixels();
        return "window " + all + " x " + window.getHeight() + (game == all ? "" : " (the game has the left " + game + ", the DevTools panel has the rest)");
    }
}
