package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/**
 * Server → client: play named effect {@code id} at {@code pos} facing {@code dir}. color -1 = the effect's own.
 * {@code a, b, c}: effect-specific numbers (e.g. a projectile's roll, distance and speed), 0 when unused.
 */
public record VfxEventPayload(ResourceLocation id, Vec3 pos, Vec3 dir, float scale, int color, int ownerId, int seed,
                              float a, float b, float c)
        implements CustomPacketPayload {
    public VfxEventPayload(ResourceLocation id, Vec3 pos, Vec3 dir, float scale, int color, int ownerId, int seed) {
        this(id, pos, dir, scale, color, ownerId, seed, 0f, 0f, 0f);
    }

    public static final Type<VfxEventPayload> TYPE = new Type<>(IntelligentEvolution.id("vfx_event"));
    public static final StreamCodec<FriendlyByteBuf, VfxEventPayload> STREAM_CODEC =
            StreamCodec.ofMember(VfxEventPayload::write, VfxEventPayload::read);

    private void write(FriendlyByteBuf buf) {
        buf.writeResourceLocation(id);
        buf.writeDouble(pos.x).writeDouble(pos.y).writeDouble(pos.z);
        buf.writeFloat((float) dir.x).writeFloat((float) dir.y).writeFloat((float) dir.z);
        buf.writeFloat(scale);
        buf.writeInt(color);
        buf.writeVarInt(ownerId + 1);
        buf.writeInt(seed);
        buf.writeFloat(a).writeFloat(b).writeFloat(c);
    }

    private static VfxEventPayload read(FriendlyByteBuf buf) {
        ResourceLocation id = buf.readResourceLocation();
        Vec3 pos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        Vec3 dir = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
        float scale = buf.readFloat();
        int color = buf.readInt();
        int owner = buf.readVarInt() - 1;
        int seed = buf.readInt();
        return new VfxEventPayload(id, pos, dir, scale, color, owner, seed, buf.readFloat(), buf.readFloat(), buf.readFloat());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
