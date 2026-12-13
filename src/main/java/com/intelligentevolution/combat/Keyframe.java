package com.intelligentevolution.combat;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * One blade pose in an attack, in the attack frame (the direction the sword faced when the attack started).
 * <ul>
 *   <li>{@code angle}, {@code radius}, {@code height}: where the sword's centre is, in polar form around the
 *       sword's resting centre (angle in degrees, positive to the right of the attack direction).</li>
 *   <li>{@code yaw}, {@code pitch}, {@code roll}: blade adjustments. An edge-led cut adds the radial angle to yaw.
 *       Positive yaw turns right, positive pitch lifts the tip, and roll turns around the blade axis.</li>
 * </ul>
 * The hover pose is (0, 0, 0, yaw 0, pitch -70, roll 0).
 */
public record Keyframe(float tick, float angle, float radius, float height, float yaw, float pitch, float roll, Easing ease) {
    public static final Codec<Keyframe> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.FLOAT.fieldOf("tick").forGetter(Keyframe::tick),
            Codec.FLOAT.optionalFieldOf("angle", 0f).forGetter(Keyframe::angle),
            Codec.FLOAT.optionalFieldOf("radius", 0f).forGetter(Keyframe::radius),
            Codec.FLOAT.optionalFieldOf("height", 0f).forGetter(Keyframe::height),
            Codec.FLOAT.optionalFieldOf("yaw", 0f).forGetter(Keyframe::yaw),
            Codec.FLOAT.optionalFieldOf("pitch", 0f).forGetter(Keyframe::pitch),
            Codec.FLOAT.optionalFieldOf("roll", 0f).forGetter(Keyframe::roll),
            Easing.CODEC.optionalFieldOf("ease", Easing.LINEAR).forGetter(Keyframe::ease)
    ).apply(i, Keyframe::new));

    static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
