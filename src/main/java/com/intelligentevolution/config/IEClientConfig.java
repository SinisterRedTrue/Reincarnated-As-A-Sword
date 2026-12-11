package com.intelligentevolution.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Client visual and accessibility settings ({@code config/intelligent_evolution-client.toml}).
 * Reduced flashing is ON by default; stronger effects are an explicit opt-in.
 */
public final class IEClientConfig {
    public static final ModConfigSpec SPEC;

    public enum ParticleQuality { LOW, MEDIUM, HIGH }

    public static final ModConfigSpec.BooleanValue IMPACT_FRAMES;
    public static final ModConfigSpec.DoubleValue IMPACT_FRAME_INTENSITY;
    public static final ModConfigSpec.BooleanValue REDUCED_FLASHING;
    public static final ModConfigSpec.DoubleValue SCREEN_SHAKE;
    public static final ModConfigSpec.DoubleValue FOV_EFFECTS;
    public static final ModConfigSpec.DoubleValue DISTORTION;
    public static final ModConfigSpec.BooleanValue REDUCED_CAMERA_MOTION;
    public static final ModConfigSpec.EnumValue<ParticleQuality> PARTICLE_QUALITY;
    public static final ModConfigSpec.BooleanValue PHOTOSENSITIVITY_WARNING_SHOWN;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();

        b.comment("Impact frames: brief stylised frames on confirmed powerful hits.").push("impactFrames");
        IMPACT_FRAMES = b.comment("Show the black-and-white (or fire) frame on major hits and ability finishers.")
                .define("enabled", true);
        IMPACT_FRAME_INTENSITY = b.comment("How strongly the impact frame replaces the picture.")
                .defineInRange("intensity", 0.75, 0.0, 1.0);
        REDUCED_FLASHING = b.comment("Lower-contrast impact frames without pure white, and dimmer peaks on lightning, light bursts and sparks. Recommended if you are sensitive to flashing light.")
                .define("reducedFlashing", true);
        b.pop();

        b.comment("Camera and screen effects. 0 = off, 1 = default strength.").push("camera");
        SCREEN_SHAKE = b.comment("Camera kick and shake on hits and abilities.").defineInRange("screenShake", 1.0, 0.0, 2.0);
        FOV_EFFECTS = b.comment("Field-of-view pulses on hits and the widening view at flight speed.")
                .defineInRange("fovEffects", 1.0, 0.0, 2.0);
        DISTORTION = b.comment("Heat-haze and shockwave warping of the world behind effects.")
                .defineInRange("distortion", 1.0, 0.0, 2.0);
        REDUCED_CAMERA_MOTION = b.comment("Disables optional cinematic camera movement and halves all camera impulses.")
                .define("reducedCameraMotion", false);
        b.pop();

        b.push("effects");
        PARTICLE_QUALITY = b.comment("Effect detail: particle counts, mesh detail, lights and distortion (low turns the last two off).")
                .defineEnum("particleQuality", ParticleQuality.HIGH);
        b.pop();

        b.push("internal");
        PHOTOSENSITIVITY_WARNING_SHOWN = b.comment("Set automatically after the first-launch warning is shown.")
                .define("photosensitivityWarningShown", false);
        b.pop();

        SPEC = b.build();
    }

    private IEClientConfig() {}
}
