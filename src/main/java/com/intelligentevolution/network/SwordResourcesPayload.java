package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server → owning client: current mana and telekinesis (maximums come with the full SwordData sync). */
public record SwordResourcesPayload(float mana, float telekinesis, boolean exhausted, boolean unlimitedFlight) implements CustomPacketPayload {
    public static final Type<SwordResourcesPayload> TYPE = new Type<>(IntelligentEvolution.id("sword_resources"));
    public static final StreamCodec<ByteBuf, SwordResourcesPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.FLOAT, SwordResourcesPayload::mana,
            ByteBufCodecs.FLOAT, SwordResourcesPayload::telekinesis,
            ByteBufCodecs.BOOL, SwordResourcesPayload::exhausted,
            ByteBufCodecs.BOOL, SwordResourcesPayload::unlimitedFlight,
            SwordResourcesPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
