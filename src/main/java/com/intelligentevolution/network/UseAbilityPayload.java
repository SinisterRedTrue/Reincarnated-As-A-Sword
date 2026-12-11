package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client → server: use the ability in equip slot {@code slot} (0-based), aimed along yaw/pitch. */
public record UseAbilityPayload(int slot, float yaw, float pitch) implements CustomPacketPayload {
    public static final Type<UseAbilityPayload> TYPE = new Type<>(IntelligentEvolution.id("use_ability"));
    public static final StreamCodec<ByteBuf, UseAbilityPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, UseAbilityPayload::slot,
            ByteBufCodecs.FLOAT, UseAbilityPayload::yaw,
            ByteBufCodecs.FLOAT, UseAbilityPayload::pitch,
            UseAbilityPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
