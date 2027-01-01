package com.nishiyu.enderframelib.client.files;

import com.nishiyu.enderframelib.EnderFrameLib;
import com.nishiyu.enderframelib.api.ChosenFile;
import com.nishiyu.enderframelib.api.FileChoice;
import com.nishiyu.enderframelib.api.client.AbstractEnderScreen;
import com.nishiyu.enderframelib.client.ClientLocalEnvProvider;
import com.nishiyu.enderframelib.resource.McResources;
import io.github.bulixengine.web.Element;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * プレイヤーが手元のファイルを 1 つ選ぶ画面（EF15-1）。頼んだページとは別のセッションで開き、フォルダーの中身も場所も、ページには渡さない。渡すのは、選んだ
 * ファイルの名前と中身だけ。見た目は JAR から直接読む（サーバーのリソースパックに、ほかの物に見せかけさせない）。Minecraft のスレッドで使う。
 */
final class FileChooserScreen extends AbstractEnderScreen {
    private static final String OPEN = "open:", PLACE = "place:";

    private final FileChoice choice;
    private final Path home, game;
    private final Executor background, main;
    /** 前の画面へ戻る。 */
    private final Runnable back;
    private final Consumer<ChosenFile> chosen;
    private List<Path> places = List.of();
    private @Nullable FileList.Folder shown;
    /** 一覧を替えた回数。前の一覧の行を押したのが後から届いても、別のファイルを選ばない。 */
    private int turn;
    private boolean started, done;

    /**
     * @param background ディスクを読む所
     * @param main       Minecraft のスレッド
     * @param back       前の画面へ戻る
     */
    FileChooserScreen(FileChoice choice, Path home, Path game, Executor background, Executor main, Runnable back, Consumer<ChosenFile> chosen) {
        super(choice.title());
        this.choice = choice;
        this.home = home;
        this.game = game;
        this.background = background;
        this.main = main;
        this.back = back;
        this.chosen = chosen;
    }

    @Override
    protected String buildInitialHtml() {
        return """
                <!DOCTYPE html><html><head><title>{{title}}</title><style>%s</style><style>%s</style></head><body>
                <h1>{{title}}</h1>
                <p id="folder" data-bind="folder"></p>
                <p id="problem" class="markdown-alert-warning" role="alert" data-if="problem" hidden>{{problem}}</p>
                <div id="columns">
                  <nav data-for="places"><button class="mc-btn" onclick="place:{{index}}">{{name}}</button></nav>
                  <div id="entries">
                    <button id="up" class="entry" onclick="up" data-if="up" hidden>{{up_label}}</button>
                    <div data-for="entries"><button class="entry" onclick="open:{{id}}" aria-label="{{said}}" title="{{note}}"><span class="name">{{name}}</span><span class="size">{{size}}</span></button></div>
                    <p data-if="note" hidden>{{note}}</p>
                  </div>
                </div>
                <footer><span>{{kinds}}</span><button class="mc-btn" onclick="cancel">{{i18n:gui.cancel}}</button></footer>
                </body></html>""".formatted(McResources.theme("enderframelib:dark.css"), McResources.readClasspath("/assets/enderframelib/css/file-chooser.css"));
    }

    @Override
    protected void registerWebActions() {
        onAction("cancel", this::onClose);
        onAction("up", () -> { if (shown != null && shown.parent() != null) go(shown.parent()); });
        onActionPrefix(PLACE, index -> go(places.get(Integer.parseInt(index))));
        onActionPrefix(OPEN, this::open);
        if (started) return;
        started = true;
        state().set("title", choice.title().getString()).set("kinds", choice.extensions().isEmpty() ? "" : "*." + String.join(", *.", choice.extensions()))
                .set("folder", "").set("problem", "").set("note", "").set("up_label", text("enderframelib.file.up"));
        later(() -> FileList.places(home, game), this::showPlaces, e -> {});
        go(home);
    }

    private void showPlaces(List<Path> found) {
        places = found;
        List<Map<String, String>> rows = new ArrayList<>();
        for (Path each : found) rows.add(Map.of("index", String.valueOf(rows.size()), "name", FileList.name(each)));
        state().setList("places", rows);
    }

    private void go(Path folder) {
        int asked = ++turn;
        later(() -> FileList.of(folder, choice), found -> { if (asked == turn) show(found); }, e -> { if (asked == turn) problem("enderframelib.file.closed", FileList.name(folder), e); });
    }

    private void show(FileList.Folder folder) {
        shown = folder;
        List<Map<String, String>> rows = new ArrayList<>();
        for (FileList.Entry each : folder.entries()) {
            Map<String, String> row = new HashMap<>();
            boolean large = each.bytes() > choice.mostBytes();
            String size = each.folder() ? "" : FileList.size(each.bytes());
            row.put("id", turn + "-" + rows.size()); // 前の一覧の行を使い回さない
            row.put("name", each.folder() ? each.name() + "/" : each.name());
            row.put("size", size);
            row.put("said", each.folder() ? text("enderframelib.file.folder", each.name()) : each.name() + " " + size);
            row.put("note", large ? tooLarge() : "");
            rows.add(row);
        }
        state().set("folder", folder.folder().toString()).set("up", folder.parent() != null).set("problem", "")
                .set("note", folder.more() ? text("enderframelib.file.more", FileList.MOST) : folder.entries().isEmpty() ? text("enderframelib.file.empty") : "")
                .setList("entries", rows);
        onView(window -> { // 行が替わると、フォーカスのあった行は無い
            Element row = window.getDocument().querySelector("[data-for=entries] button"), first = row != null ? row : window.getDocument().getElementById("up");
            first.focus();
        });
    }

    /** 行 {@code at}（{@code 一覧の番号-行}）を選んだ。 */
    private void open(String at) {
        String[] parts = at.split("-");
        if (shown == null || !parts[0].equals(String.valueOf(turn))) return;
        FileList.Entry entry = shown.entries().get(Integer.parseInt(parts[1]));
        if (entry.folder()) go(entry.path());
        else if (entry.bytes() > choice.mostBytes()) state().set("problem", tooLarge());
        else later(() -> FileList.read(entry.path(), choice.mostBytes()), this::choose, e -> problem("enderframelib.file.unreadable", entry.name(), e));
    }

    private void choose(ChosenFile file) {
        onClose();
        chosen.accept(file);
    }

    private String tooLarge() { return text("enderframelib.file.large", FileList.size(choice.mostBytes())); }

    private void problem(String key, String name, Throwable cause) {
        EnderFrameLib.LOGGER.info("[EnderFrameLib] the file chooser could not read: {}", cause.toString());
        state().set("problem", text(key, name));
    }

    private static String text(String key, Object... args) { return ClientLocalEnvProvider.translateKey(key, args); }

    /** ディスクを読む仕事。終わったときに、もうこの画面が閉じていれば、何もしない。 */
    private <T> void later(Callable<T> read, Consumer<T> then, Consumer<Throwable> failed) {
        background.execute(() -> {
            try {
                T value = read.call();
                main.execute(() -> { if (!done) then.accept(value); });
            } catch (Exception e) {
                if (!(e instanceof IOException || e instanceof SecurityException)) EnderFrameLib.LOGGER.error("[EnderFrameLib] the file chooser failed", e);
                main.execute(() -> { if (!done) failed.accept(e); });
            }
        });
    }

    /** 選んだ・やめた・Esc のどれでも、前の画面へ戻る。 */
    @Override
    public void onClose() {
        if (done) return;
        done = true;
        closeWebUI();
        back.run();
    }
}
