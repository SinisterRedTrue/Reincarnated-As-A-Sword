package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Client → server: start ({@code start} true) or stop absorbing the crystal entity {@code entityId}. */
public record CrystalAbsorbPayload(int entityId, boolean start) implements CustomPacketPayload {
    public static final Type<CrystalAbsorbPayload> TYPE = new Type<>(IntelligentEvolution.id("crystal_absorb"));
    public static final StreamCodec<ByteBuf, CrystalAbsorbPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, CrystalAbsorbPayload::entityId,
            ByteBufCodecs.BOOL, CrystalAbsorbPayload::start,
            CrystalAbsorbPayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
