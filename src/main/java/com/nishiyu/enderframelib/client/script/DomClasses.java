package com.nishiyu.enderframelib.client.script;

import dev.latvian.mods.rhino.CachedClassStorage;
import java.lang.reflect.Member;

/** スクリプトに見せるメソッド: エンジンの公開の DOM の型（{@code io.github.bulixengine.web}）が宣言したものだけ。{@code getClass} も見せない。 */
final class DomClasses extends CachedClassStorage {
    static final String WEB = "io.github.bulixengine.web.";

    DomClasses() { super(false); }

    @Override
    public boolean include(Class<?> type, Member member) { return type.getName().startsWith(WEB) && super.include(type, member); }
}
