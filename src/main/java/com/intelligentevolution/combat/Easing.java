package com.intelligentevolution.combat;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/** Easing curves for attack keyframes, applied to the segment that ends at the keyframe. */
public enum Easing implements StringRepresentable {
    LINEAR("linear"),
    IN("in"),
    OUT("out"),
    IN_OUT("in_out"),
    BACK_OUT("back_out");

    public static final Codec<Easing> CODEC = StringRepresentable.fromEnum(Easing::values);
    private final String name;

    Easing(String name) {
        this.name = name;
    }

    public float apply(float t) {
        return switch (this) {
            case LINEAR -> t;
            case IN -> t * t * t;
            case OUT -> 1f - (1f - t) * (1f - t) * (1f - t);
            case IN_OUT -> t < 0.5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;
            case BACK_OUT -> {
                float c1 = 1.70158f, c3 = c1 + 1f, u = t - 1f;
                yield 1f + c3 * u * u * u + c1 * u * u;
            }
        };
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
