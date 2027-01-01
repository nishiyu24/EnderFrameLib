package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.client.PageSpeech;
import com.nishiyu.enderframelib.client.SessionContext;
import com.nishiyu.enderframelib.dom.SpokenElement;
import com.nishiyu.enderframelib.dom.control.ControlHint;
import io.github.bulixengine.host.ElementHandle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 1 つの画面のページを Minecraft のナレーターへ渡す（EF5-6。Minecraft のスレッド）: フォーカスのある要素の名前・値・使い方と、ページの題。いつ・どこまで読むかは
 * Minecraft の画面の仕組みに任せる（変わったものだけを、キーを押し終えてから読む）。ページのフォーカスは論理の側で動くので、キーを押したときでなく、描く
 * フレームに届いたときに読ませる。
 */
final class PageNarration {
    /** 最後に見たページの文。 */
    private @Nullable PageSpeech speech;
    /** 最後に読んだ要素と、その深さ（同じ文の要素へ移っても読むように、移るたびに替える。{@link #narrate}）。 */
    private @Nullable ElementHandle narrated;
    private boolean deeper;
    /** この画面で、ページを操作したか。 */
    private boolean used;

    /** キーかマウスでページを操作した。 */
    void used() { used = true; }

    /** 描く前に毎フレーム呼ぶ。 */
    void frame(Screen screen, SessionContext session) {
        boolean listening = listening();
        session.narrate(listening);
        if (changed(listening ? session.frame().speech() : null)) speak(screen);
    }

    /** ページの文が変わったか（無くなっただけなら、読むものは無い）。 */
    boolean changed(@Nullable PageSpeech now) {
        if (Objects.equals(now, speech)) return false;
        speech = now;
        return now != null;
    }

    /** 少し後に、変わったものを読ませる。画面を開いてまだ触っていなければ、画面の題を読み終えるのを待つ。 */
    private void speak(Screen screen) {
        if (used) screen.afterKeyboardAction();
        else screen.afterMouseMove();
    }

    private static boolean listening() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.getNarrator().isActive() && mc.options.narrator().get().shouldNarrateSystem();
    }

    /** ページの題（題の無いページなら空。まだ届いていなければ null）。 */
    @Nullable String title() { return speech == null ? null : speech.title(); }

    /** フォーカスのある要素を渡す。無ければ false。 */
    boolean narrate(NarrationElementOutput output) {
        if (speech == null || speech.words() == null) return false;
        if (!Objects.equals(speech.element(), narrated)) deeper = !deeper;
        narrated = speech.element();
        SpokenElement words = speech.words();
        NarrationElementOutput page = output.nest(), here = deeper ? page.nest() : page;
        here.add(NarratedElementType.TITLE, sentence(words));
        if (!words.description().isEmpty()) here.add(NarratedElementType.HINT, words.description());
        List<Component> usage = usage(speech);
        // 1 つの文にして渡す（並びのまま渡すと、Minecraft は中身が同じでも、変わったとみなして読み直す）
        if (!usage.isEmpty()) page.add(NarratedElementType.USAGE, CommonComponents.joinForNarration(usage.toArray(Component[]::new)));
        return true;
    }

    /** 使い方: 要素の種類のものと、部品（EF15-1）のもの。 */
    static List<Component> usage(PageSpeech speech) {
        List<Component> all = new ArrayList<>();
        Component own = speech.hints().contains(ControlHint.COLOR) ? null : usage(speech.words().role()); // 色の欄は、打つ欄ではない
        if (own != null) all.add(own);
        for (ControlHint hint : speech.hints()) {
            all.add(switch (hint) {
                case WINDOW -> own("usage.window");
                case MENU -> own("usage.menu");
                case COLOR -> own("usage.color");
                case SLIDER -> own("usage.slider");
            });
        }
        return all;
    }

    /** 「音量 スライダー: 50」のような 1 文。Minecraft に同じ文があるもの（ボタン・タブ・入力欄）は、それを使う（どの言語にもある）。 */
    static Component sentence(SpokenElement e) {
        Component name = e.name().isEmpty() ? Component.translatable("enderframelib.narrate.unnamed") : Component.literal(e.name());
        String value = e.value() != null ? e.value() : "";
        Component said = switch (e.role()) {
            case OTHER -> name;
            case BUTTON -> e.on() != null ? own("toggle", name, state(e)) : Component.translatable("gui.narrate.button", name);
            case LINK -> own("link", name);
            case CHECKBOX -> own("checkbox", name, state(e));
            case RADIO -> own("radio", name, state(e));
            case SLIDER -> own("slider", name, value);
            case CHOICE -> own("choice", name, value);
            case EDIT -> value.isEmpty() ? own("edit", name) : Component.translatable("gui.narrate.editBox", name, value);
            case TAB -> Component.translatable("gui.narrate.tab", name);
        };
        return e.expanded() == null ? said : own(e.expanded() ? "expanded" : "collapsed", said);
    }

    private static Component state(SpokenElement e) {
        return Boolean.TRUE.equals(e.on()) ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF;
    }

    private static Component own(String key, Object... args) {
        return Component.translatable("enderframelib.narrate." + key, args);
    }

    private static @Nullable Component usage(SpokenElement.Role role) {
        return switch (role) {
            case BUTTON, LINK -> Component.translatable("narration.button.usage.focused");
            case CHECKBOX -> own("usage.space");
            case CHOICE -> own("usage.choice");
            // つまみの矢印キーは、エンジンがフォーカスの移動に使う（値は変わらない）ので、案内しない
            case OTHER, RADIO, SLIDER, EDIT, TAB -> null;
        };
    }
}
