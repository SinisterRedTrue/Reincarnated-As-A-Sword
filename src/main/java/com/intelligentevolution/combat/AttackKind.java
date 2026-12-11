package com.intelligentevolution.combat;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** What the player asked for: light (attack key), heavy (use key away from interactable blocks), lunge (attack while boosting). */
public enum AttackKind {
    LIGHT, HEAVY, LUNGE;

    public static final StreamCodec<ByteBuf, AttackKind> STREAM_CODEC =
            ByteBufCodecs.VAR_INT.map(i -> values()[Math.floorMod(i, values().length)], AttackKind::ordinal);
}
