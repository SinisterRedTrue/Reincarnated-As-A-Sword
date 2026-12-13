package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** A confirmed input window or an armed Plasma Edge. This is presentation only. */
public record ComboStatePayload(ResourceLocation id, int ticks, boolean armed) implements CustomPacketPayload {
    public static final Type<ComboStatePayload> TYPE = new Type<>(IntelligentEvolution.id("combo_state"));
    public static final StreamCodec<ByteBuf, ComboStatePayload> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, ComboStatePayload::id,
            ByteBufCodecs.VAR_INT, ComboStatePayload::ticks,
            ByteBufCodecs.BOOL, ComboStatePayload::armed,
            ComboStatePayload::new);

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
