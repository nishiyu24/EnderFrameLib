package com.nishiyu.enderframelib.devtools.game;

import com.nishiyu.enderframelib.api.client.EnderScreen;
import com.nishiyu.enderframelib.client.gui.InvisibleInputScreen;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractStringWidget;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.jetbrains.annotations.Nullable;

/** 開いている画面にある、押せる物。Minecraft のスレッドで使う。 */
public final class GameScreen {
    /**
     * ツールでは操作しない画面: ワールドの作り直しと削除、ほかのサーバー、LAN への公開（26.2 は MultiplayerOptions、26.3 は WorldOptions の中）、確かめの問い
     * （終了・削除・外のリンク）。型の名前（上の型も見る）。
     */
    private static final Set<String> CLOSED = Set.of("SelectWorldScreen", "CreateWorldScreen", "EditWorldScreen", "OptimizeWorldScreen", "BackupConfirmScreen", "RecoverWorldDataScreen",
            "DatapackLoadFailureScreen", "JoinMultiplayerScreen", "DirectJoinServerScreen", "EditServerScreen", "ManageServerScreen", "ConnectScreen", "ShareToLanScreen", "MultiplayerOptionsScreen",
            "WorldOptionsScreen", "ConfirmScreen", "ConfirmLinkScreen", "RealmsScreen");
    /** 中の画面を全て操作しないパッケージ: Realms、フレンドと人との付き合い、プレイヤーの報告。 */
    private static final List<String> CLOSED_PARTS = List.of("com.mojang.realmsclient.", "net.minecraft.client.gui.screens.friends.", "net.minecraft.client.gui.screens.social.", "net.minecraft.client.gui.screens.reporting.");
    /** ツールでは押さないボタンの文の鍵: 終了、ほかのサーバー、LAN への公開。 */
    private static final Set<String> KEPT = Set.of("menu.quit", "menu.multiplayer", "menu.online", "menu.shareToLan");

    /** 画面にある部品 1 つ。場所は GUI の座標。 */
    public record Part(AbstractWidget widget, String text) {
        public double x() { return widget.getX() + widget.getWidth() / 2.0; }

        public double y() { return widget.getY() + widget.getHeight() / 2.0; }

        boolean usable() { return widget.visible && widget.active; }

        /** 押す物でない、ただの文字か。 */
        boolean plain() { return widget instanceof AbstractStringWidget; }
    }

    private static final int LONG = 10_000;

    private GameScreen() {}

    static @Nullable Screen now() {
        Minecraft mc = Minecraft.getInstance(); // 単体試験では無い
        return mc == null ? null : mc.screen;
    }

    /** この画面でキーを受けるページの ID（ページの画面でなければ null）。 */
    static @Nullable String page(@Nullable Screen screen) {
        if (screen instanceof InvisibleInputScreen typing) return typing.sessionId();
        return screen instanceof EnderScreen page ? page.getWebSessionId() : null;
    }

    /** 開いている画面がページなら、その ID（でなければ null）。 */
    public static @Nullable String openPage() { return now() instanceof EnderScreen page ? page.getWebSessionId() : null; }

    /** ページ {@code id} の点（CSS px）の、画面での場所（GUI の座標）。そのページの画面が開いていなければ null。 */
    public static double @Nullable [] place(String id, double x, double y) {
        if (!(now() instanceof EnderScreen page) || !page.getWebSessionId().equals(id)) return null;
        Rect2i at = page.toScreenRect(0, 0, LONG, LONG); // 整数で返るので、長く測って、1 px の長さを細かく知る
        return new double[] {at.getX() + x * at.getWidth() / LONG, at.getY() + y * at.getHeight() / LONG};
    }

    /** 画面の名前: 題（無ければ型の名前）と、型。 */
    static String name(Screen screen) {
        String title = screen.getTitle().getString().strip(), type = screen.getClass().getSimpleName();
        return title.isEmpty() ? type : "\"" + title + "\" (" + type + ")";
    }

    /** 見えている部品（出てきた順）。 */
    static List<Part> parts(Screen screen) {
        List<Part> found = new ArrayList<>();
        gather(screen.children(), found, 0);
        return found;
    }

    private static void gather(List<? extends GuiEventListener> children, List<Part> found, int deep) {
        for (GuiEventListener child : children) {
            if (child instanceof AbstractWidget widget && widget.visible) found.add(new Part(widget, widget instanceof EditBox box ? box.getValue() : widget.getMessage().getString().strip()));
            if (child instanceof ContainerEventHandler more && deep < 5) gather(more.children(), found, deep + 1);
        }
    }

    /** 押す物のうち、文が {@code text} の部品（同じ文が無ければ、含むもの）。 */
    static List<Part> named(Screen screen, String text) {
        String wanted = plain(text);
        List<Part> all = parts(screen).stream().filter(p -> !p.plain()).toList(), same = all.stream().filter(p -> plain(label(p)).equals(wanted)).toList();
        return !same.isEmpty() ? same : all.stream().filter(p -> plain(label(p)).contains(wanted)).toList();
    }

    /** 大文字と小文字、{@code …} と {@code ...} を分けない形。 */
    static String plain(String text) { return text.strip().toLowerCase(Locale.ROOT).replace("…", "..."); }

    /** 部品の種類（{@code button}）。名前の無い型は上の型の、部品の中の型（26 の {@code Button.Plain}）は外の型の名前。 */
    static String kind(Class<?> type) {
        while (type.isAnonymousClass()) type = type.getSuperclass();
        while (type.getEnclosingClass() != null && AbstractWidget.class.isAssignableFrom(type.getEnclosingClass())) type = type.getEnclosingClass();
        return type.getSimpleName().toLowerCase(Locale.ROOT);
    }

    /** 部品に付いた名前（欄なら、入っている文字でなく、欄の名前）。 */
    static String label(Part part) { return part.widget.getMessage().getString().strip(); }

    /** 画面 {@code screen} をツールで操作しないなら、その理由。 */
    static @Nullable String closed(@Nullable Screen screen) {
        if (screen == null) return null;
        for (Class<?> type = screen.getClass(); type != null && type != Screen.class; type = type.getSuperclass()) {
            if (closed(type.getName())) return "The screen " + name(screen) + " is only for the user, because from there one can delete worlds, join servers, open the world to others, use the account, or leave the game.";
        }
        return null;
    }

    /** 型の名前から: 決めた画面と、名前にアカウントかログインとある、ほかの MOD の画面。 */
    static boolean closed(String type) {
        String simple = type.substring(type.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return CLOSED.stream().anyMatch(name -> name.equalsIgnoreCase(simple)) || CLOSED_PARTS.stream().anyMatch(type::startsWith) || simple.contains("account") || simple.contains("login");
    }

    /** 点 {@code x}・{@code y} か、キーで選んでいる部品を、ツールでは押さないなら、その理由。 */
    static @Nullable String kept(@Nullable AbstractWidget widget) {
        return widget != null && widget.getMessage().getContents() instanceof TranslatableContents text && KEPT.contains(text.getKey())
                ? "\"" + widget.getMessage().getString() + "\" is only for the user." : null;
    }

    static @Nullable AbstractWidget at(Screen screen, double x, double y) {
        for (Part part : parts(screen)) if (part.widget.isMouseOver(x, y)) return part.widget;
        return null;
    }

    static @Nullable AbstractWidget focused(Screen screen) {
        GuiEventListener at = screen.getFocused();
        for (int deep = 0; deep < 5 && at instanceof ContainerEventHandler more && !(at instanceof AbstractWidget); deep++) at = more.getFocused();
        return at instanceof AbstractWidget widget ? widget : null;
    }

    /** チャットの欄に打ってある文（チャットの画面でなければ空）。 */
    static String chatLine(@Nullable Screen screen) { return screen instanceof ChatScreen && focused(screen) instanceof EditBox box ? box.getValue() : ""; }
}
