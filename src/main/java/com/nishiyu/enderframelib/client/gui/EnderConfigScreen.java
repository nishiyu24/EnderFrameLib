package com.nishiyu.enderframelib.client.gui;

import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.api.state.PageControl;
import com.nishiyu.enderframelib.api.config.ConfigTexts;
import com.nishiyu.enderframelib.api.config.EnderConfigManager;
import io.github.bulixengine.web.Element;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

import java.util.Objects;
import org.jetbrains.annotations.Nullable;

/**
 * {@link EnderConfigManager} に登録された設定モデルを、Web標準HTML5フォームとして描画・編集するConfig画面。
 * カスタムHTMLテンプレートやリアルタイム検索にも対応する。ほかの MOD は公開の {@code ConfigScreens} から出す。
 */
public class EnderConfigScreen extends AbstractEnderScreen {

    private final Screen parentScreen;
    private final String modId;
    private final EnderConfigManager.RegisteredConfig config;
    private final ConfigTexts texts;
    private String currentSearchFilter = "";
    /** 下書き（{@link #state}）に設定の今の値を入れたか。入れるのは画面を開いたときの 1 度だけ。 */
    private boolean draftFilled;
    /** 上に並べる、止めたサイト（この MOD の設定だけ。ほかは null）。 */
    private final @Nullable BlockedSites blocked;

    public EnderConfigScreen(Screen parentScreen, String modId) { this(parentScreen, modId, null); }

    public EnderConfigScreen(Screen parentScreen, String modId, @Nullable BlockedSites blocked) {
        super(
                Component.literal(resolveTitle(modId)),
                "ender_config_" + modId,
                0, 0
        );
        this.parentScreen = parentScreen;
        this.modId = modId;
        this.blocked = blocked;
        this.config = EnderConfigManager.getConfig(modId);
        this.texts = texts(modId);
    }

    /** 今のゲームの言語の文。 */
    private static ConfigTexts texts(String modId) {
        return new ConfigTexts(modId, (key, fallback) -> Language.getInstance().getOrDefault(key, fallback));
    }

    private static String resolveTitle(String modId) {
        EnderConfigManager.RegisteredConfig reg = EnderConfigManager.getConfig(modId);
        return reg != null ? texts(modId).title(reg) : modId;
    }

    @Override
    protected String buildInitialHtml() {
        if (this.config == null) {
            return "<html><body style=\"padding:24px;color:#ee9a94;\">" + ConfigTexts.html(this.texts.common("missing") + ": " + modId) + "</body></html>";
        }
        // ページを読み直しても（F5 ほか）下書きを今の設定で上書きしない（EF1-6）。欄へはこの後の状態の同期（data-model）がコピーする
        if (!this.draftFilled) {
            this.draftFilled = true;
            for (EnderConfigManager.FieldSpec spec : this.config.fields) {
                state().set(spec.key(), spec.getCurrentValueAsString());
            }
        }
        if (this.config.configMeta != null && !this.config.configMeta.customTemplate().isEmpty()) {
            String customHtml = com.nishiyu.enderframelib.resource.McResourceText.read(this.config.configMeta.customTemplate()).text();
            if (!customHtml.isEmpty()) {
                return customHtml;
            }
        }
        return EnderConfigManager.generateStandardHtml5Config(this.config, this.texts, this.currentSearchFilter, this.blocked == null ? "" : this.blocked.html());
    }

    @Override
    protected void registerWebActions() {
        onAction("save_config", this::saveAndClose);
        onAction("cancel_config", this::cancelAndClose);
        onAction("reset_all", this::resetAllFields);
        onActionPrefix("reset_field:", this::resetSingleField);
        addControl(PageControl.colorPicker("input[type=color]"));
        if (this.blocked != null) onActionPrefix(BlockedSites.ACTION, site -> {
            this.blocked.allow(site, state());
            onView(window -> BlockedSites.markAllowed(site, window));
        });
    }

    @Override
    protected void onWebInputChanged(String elementId, String newText) {
        if ("cfg_search".equals(elementId)) {
            String clean = newText != null ? newText : "";
            if (!Objects.equals(this.currentSearchFilter, clean)) {
                this.currentSearchFilter = clean;
                applySearchFilter();
            }
        }
    }

    /** 検索に合わない行と、合う行の無い区分を隠す。ページは読み直さない（入力中の値・フォーカス・日本語の変換を失わない）。 */
    private void applySearchFilter() {
        if (this.config == null) return;
        String filter = this.currentSearchFilter;
        onView(window -> this.config.getFieldsByCategory().forEach((category, specs) -> {
            boolean any = false;
            for (EnderConfigManager.FieldSpec spec : specs) {
                boolean matches = this.texts.matches(spec, filter);
                any |= matches;
                show(window.getDocument().getElementById(EnderConfigManager.rowElementId(spec)), matches);
            }
            show(window.getDocument().getElementById(EnderConfigManager.categoryElementId(category)), any);
        }));
    }

    private static void show(Element element, boolean visible) {
        if (element == null) return; // 独自のテンプレートには無い
        if (visible) element.removeAttribute("hidden");
        else element.setAttribute("hidden", "");
    }

    private static String formatDefaultValue(EnderConfigManager.FieldSpec spec) {
        Object defVal = spec.defaultValue();
        if (spec.annotation().colorPicker() && defVal instanceof Integer intCol) {
            return String.format("#%06X", (intCol & 0xFFFFFF));
        }
        return defVal != null ? String.valueOf(defVal) : "";
    }

    private void resetSingleField(String fieldKey) {
        if (this.config == null || fieldKey == null) return;
        for (EnderConfigManager.FieldSpec spec : this.config.fields) {
            if (spec.key().equals(fieldKey)) {
                state().set(spec.key(), formatDefaultValue(spec));
                break;
            }
        }
    }

    private void resetAllFields() {
        if (this.config == null) return;
        for (EnderConfigManager.FieldSpec spec : this.config.fields) {
            state().set(spec.key(), formatDefaultValue(spec));
        }
    }

    private void saveAndClose() {
        if (this.config != null) {
            for (EnderConfigManager.FieldSpec spec : this.config.fields) {
                String val = state().get(spec.key());
                // 空にできるのは文字の項目だけ（数の欄の空は「まだ打っていない」なので今の値のまま）
                if (!val.isEmpty() || spec.field().getType() == String.class) {
                    spec.setFromString(val);
                }
            }
            EnderConfigManager.save(this.modId);
        }
        onClose();
    }

    private void cancelAndClose() {
        if (this.config != null) {
            EnderConfigManager.load(this.modId);
        }
        onClose();
    }

    /** 保存・取り消し・Esc のどれでも、ページを閉じて親の画面へ戻る。 */
    @Override
    public void onClose() {
        if (this.parentScreen == null) {
            super.onClose();
            return;
        }
        closeWebUI();
        Minecraft.getInstance().setScreen(this.parentScreen);
    }
}
