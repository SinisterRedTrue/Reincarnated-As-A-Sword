package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Server → client: show a system notification (top-right, never in chat). */
public record NotifyPayload(Component message) implements CustomPacketPayload {
    public static final Type<NotifyPayload> TYPE = new Type<>(IntelligentEvolution.id("notify"));
    public static final StreamCodec<RegistryFriendlyByteBuf, NotifyPayload> STREAM_CODEC =
            ComponentSerialization.TRUSTED_STREAM_CODEC.map(NotifyPayload::new, NotifyPayload::message);

    public static void send(ServerPlayer player, Component message) {
        IENet.send(player, new NotifyPayload(message));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
