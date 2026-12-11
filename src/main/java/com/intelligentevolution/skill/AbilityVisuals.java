package com.intelligentevolution.skill;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.Level;

/**
 * Public, runtime-only ability state every nearby client needs to draw the sword (attachment
 * {@code ability_visuals}, synced to all trackers, so a player who comes into view mid-buff still sees it).
 *
 * @param flameUntil game time at which Flame Blade ends (0 = not active)
 */
public record AbilityVisuals(long flameUntil, int flameLevel) {
    public static final AbilityVisuals NONE = new AbilityVisuals(0L, 0);

    public static final StreamCodec<ByteBuf, AbilityVisuals> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, AbilityVisuals::flameUntil,
            ByteBufCodecs.VAR_INT, AbilityVisuals::flameLevel,
            AbilityVisuals::new);

    public boolean flameActive(Level level) {
        return flameUntil > level.getGameTime();
    }

    /** Ticks of Flame Blade left (0 when off). */
    public long flameLeft(Level level) {
        return Math.max(0L, flameUntil - level.getGameTime());
    }
}
