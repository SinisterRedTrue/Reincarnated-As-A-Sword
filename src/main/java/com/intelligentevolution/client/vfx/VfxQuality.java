package com.intelligentevolution.client.vfx;

import com.intelligentevolution.config.IEClientConfig;

/** What each effects-quality level allows (client config "effects.particleQuality"). */
public record VfxQuality(int maxInstances, int ribbonSegments, float emissionScale, boolean lights, boolean distortion,
                         int meshSegments, double cullDistance) {
    public static final VfxQuality LOW = new VfxQuality(24, 8, 0.35f, false, false, 20, 48);
    public static final VfxQuality MEDIUM = new VfxQuality(48, 16, 0.65f, true, false, 32, 80);
    public static final VfxQuality HIGH = new VfxQuality(96, 32, 1.0f, true, true, 48, 128);

    /** Set by the capture script and tests; null = use the config. */
    public static IEClientConfig.ParticleQuality override;

    public static VfxQuality current() {
        IEClientConfig.ParticleQuality q = override != null ? override : IEClientConfig.PARTICLE_QUALITY.get();
        return switch (q) {
            case LOW -> LOW;
            case MEDIUM -> MEDIUM;
            case HIGH -> HIGH;
        };
    }
}
