package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Server → client: {@code /ie impact} and {@code /ie camera} test actions, run locally on the executing player's client.
 * IMPACT: a = variant (0 monochrome, 1 fire), b = tier. CAMERA: a = strength, b = direction (degrees, 0 = right).
 */
public record FxDebugPayload(String action, float a, float b) implements CustomPacketPayload {
    public static final String IMPACT = "impact", CAMERA = "camera";
    public static final Type<FxDebugPayload> TYPE = new Type<>(IntelligentEvolution.id("fx_debug"));
    public static final StreamCodec<ByteBuf, FxDebugPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, FxDebugPayload::action,
            ByteBufCodecs.FLOAT, FxDebugPayload::a,
            ByteBufCodecs.FLOAT, FxDebugPayload::b,
            FxDebugPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
