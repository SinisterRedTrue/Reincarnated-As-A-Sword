package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server → client: {@code /ie vfx} client-side actions (stress test, clear, quality override, stats overlay). */
public record VfxDebugPayload(String action, int value) implements CustomPacketPayload {
    public static final String STRESS = "stress", CLEAR = "clear", QUALITY = "quality", STATS = "stats";
    public static final Type<VfxDebugPayload> TYPE = new Type<>(IntelligentEvolution.id("vfx_debug"));
    public static final StreamCodec<ByteBuf, VfxDebugPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, VfxDebugPayload::action,
            ByteBufCodecs.VAR_INT, VfxDebugPayload::value,
            VfxDebugPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
