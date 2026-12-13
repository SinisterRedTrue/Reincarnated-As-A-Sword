package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Plays local development previews. No gameplay or remote spectators are affected. */
public record ImpactPreviewPayload(ResourceLocation id, boolean showcase) implements CustomPacketPayload {
    public static final Type<ImpactPreviewPayload> TYPE = new Type<>(IntelligentEvolution.id("impact_preview"));
    public static final StreamCodec<ByteBuf, ImpactPreviewPayload> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, ImpactPreviewPayload::id,
            ByteBufCodecs.BOOL, ImpactPreviewPayload::showcase,
            ImpactPreviewPayload::new);

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}
