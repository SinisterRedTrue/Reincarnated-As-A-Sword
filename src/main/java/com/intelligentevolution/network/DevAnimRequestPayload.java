package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Client → server: "play this player animation on me". P0 smoke test for PAL + networking. */
public record DevAnimRequestPayload(ResourceLocation animation) implements CustomPacketPayload {
    public static final Type<DevAnimRequestPayload> TYPE = new Type<>(IntelligentEvolution.id("dev_anim_request"));
    public static final StreamCodec<ByteBuf, DevAnimRequestPayload> STREAM_CODEC =
            ResourceLocation.STREAM_CODEC.map(DevAnimRequestPayload::new, DevAnimRequestPayload::animation);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
