package com.intelligentevolution.combat;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Sword input with stable wire ordinals. Light continues the combo, and named inputs select their own motion. */
public enum AttackKind {
    LIGHT, HEAVY, LUNGE, RISING, SPIN;

    public static final StreamCodec<ByteBuf, AttackKind> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(i -> i >= 0 && i < values().length ? values()[i] : LIGHT, AttackKind::ordinal);
}
