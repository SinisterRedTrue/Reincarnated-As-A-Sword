package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client → server: use the ability in equip slot {@code slot} (0-based), aimed along yaw/pitch. */
public record UseAbilityPayload(int slot, float yaw, float pitch, boolean combo) implements CustomPacketPayload {
    public static final Type<UseAbilityPayload> TYPE = new Type<>(IntelligentEvolution.id("use_ability"));
    public static final StreamCodec<ByteBuf, UseAbilityPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, UseAbilityPayload::slot,
            ByteBufCodecs.FLOAT, UseAbilityPayload::yaw,
            ByteBufCodecs.FLOAT, UseAbilityPayload::pitch,
            ByteBufCodecs.BOOL, UseAbilityPayload::combo,
            UseAbilityPayload::new);

    public UseAbilityPayload(int slot, float yaw, float pitch) {
        this(slot, yaw, pitch, false);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
