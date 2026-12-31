package com.nishiyu.enderframelib.devtools.page;

import io.github.bulixengine.inspect.BoxEdges;

/** 要素のボックスの、余白・枠・内側の幅（EF13-9）。 */
public record PageBox(BoxEdges margin, BoxEdges border, BoxEdges padding) {}
