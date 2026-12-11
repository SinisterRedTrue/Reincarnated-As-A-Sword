package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server → clients: "entity {@code entityId} plays player animation {@code animation}". */
public record DevAnimPlayPayload(int entityId, ResourceLocation animation) implements CustomPacketPayload {
    public static final Type<DevAnimPlayPayload> TYPE = new Type<>(IntelligentEvolution.id("dev_anim_play"));
    public static final StreamCodec<ByteBuf, DevAnimPlayPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, DevAnimPlayPayload::entityId,
            ResourceLocation.STREAM_CODEC, DevAnimPlayPayload::animation,
            DevAnimPlayPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
