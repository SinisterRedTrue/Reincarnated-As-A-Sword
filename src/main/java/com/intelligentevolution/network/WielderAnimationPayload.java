package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server-confirmed PAL clip for a Wielder and the clients watching them. */
public record WielderAnimationPayload(int entityId, ResourceLocation clip, long startTick, float yaw,
                                      float pitch, float eyeHeight) implements CustomPacketPayload {
    public static final Type<WielderAnimationPayload> TYPE = new Type<>(IntelligentEvolution.id("wielder_animation"));
    public static final StreamCodec<ByteBuf, WielderAnimationPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, WielderAnimationPayload::entityId,
            ResourceLocation.STREAM_CODEC, WielderAnimationPayload::clip,
            ByteBufCodecs.VAR_LONG, WielderAnimationPayload::startTick,
            ByteBufCodecs.FLOAT, WielderAnimationPayload::yaw,
            ByteBufCodecs.FLOAT, WielderAnimationPayload::pitch,
            ByteBufCodecs.FLOAT, WielderAnimationPayload::eyeHeight,
            WielderAnimationPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
