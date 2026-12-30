package com.nishiyu.enderframelib.resource;

import com.nishiyu.enderframelib.resource.PageFolder.Stamp;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** {@link PageFolder} から読んだファイルの変化を答える。見張る側ごとに 1 つ（同時に 1 つのスレッドから）。 */
public final class FolderWatch {
    private final PageFolder folder;
    private final Map<String, Stamp> seen = new HashMap<>();

    FolderWatch(PageFolder folder) { this.folder = folder; }

    /** 見るものが無い（フォルダーから、まだ何も読んでいない）。 */
    public boolean idle() { return folder.read().isEmpty(); }

    /**
     * 前に見たときから変わったか、新しく出来たファイルの名前。1 つの変化は 1 度だけ答える。今読めないものと空のもの（消えた・書いている途中）は、
     * 変わっていないとみなす。
     */
    public Set<String> changed() {
        Map<String, Stamp> files = folder.read();
        seen.keySet().retainAll(files.keySet());
        Set<String> changed = new HashSet<>();
        files.forEach((path, first) -> {
            Stamp now = folder.stamp(path);
            if (now.bytes() > 0 && !now.equals(seen.getOrDefault(path, first))) {
                seen.put(path, now);
                changed.add(PageFolder.NAMESPACE + ":" + path);
            }
        });
        return changed;
    }
}
