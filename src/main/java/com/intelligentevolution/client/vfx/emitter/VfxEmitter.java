package com.intelligentevolution.client.vfx.emitter;

import com.intelligentevolution.client.vfx.VfxEffect;
import com.intelligentevolution.client.vfx.VfxRenderContext;

/** One visual layer of an effect. Ticked every client tick, rendered every frame the effect is visible. */
public interface VfxEmitter {
    default void tick(VfxEffect fx) {}

    void render(VfxEffect fx, VfxRenderContext ctx);

    /** True once this emitter has nothing more to show (the effect is removed when all emitters are finished). */
    default boolean finished(VfxEffect fx) {
        return !fx.emitting();
    }

    /** Releases resources (lights). Called once when the effect is removed. */
    default void dispose() {}
}
