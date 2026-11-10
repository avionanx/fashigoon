package lod.fashigoon;

import legend.core.renderer.Obj;

public record Renderable(Obj obj, Integer textureIndex, boolean translucent, Float alpha) {
}
