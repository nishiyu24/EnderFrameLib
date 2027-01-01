package com.nishiyu.enderframelib.kubejs;

import com.nishiyu.enderframelib.api.ChosenFile;
import dev.latvian.mods.kubejs.typings.Info;

/** プレイヤーが選んだファイル（{@code page.chooseFile}。EF15-1）。 */
public final class PickedFile {
    private final ChosenFile file;

    PickedFile(ChosenFile file) { this.file = file; }

    @Info("The name of the file, without its folder.")
    public String getName() { return file.name(); }

    @Info("What is in the file, as text (UTF-8).")
    public String getText() { return file.text(); }

    @Info("The size of the file in bytes.")
    public int getSize() { return file.bytes().length; }

    @Override
    public String toString() { return file.name(); }
}
