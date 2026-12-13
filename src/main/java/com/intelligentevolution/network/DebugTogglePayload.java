package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** Server → client: toggle a client-side debug view (from {@code /ie debug ...}). */
public record DebugTogglePayload(String key, boolean enabled) implements CustomPacketPayload {
    public static final String HITBOXES = "hitboxes";
    public static final String SKILL_TREE = "skill_tree";
    public static final Type<DebugTogglePayload> TYPE = new Type<>(IntelligentEvolution.id("debug_toggle"));
    public static final StreamCodec<ByteBuf, DebugTogglePayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.STRING_UTF8, DebugTogglePayload::key,
            ByteBufCodecs.BOOL, DebugTogglePayload::enabled,
            DebugTogglePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
