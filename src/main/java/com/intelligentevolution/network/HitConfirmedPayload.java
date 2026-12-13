package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.phys.Vec3;

/**
 * Server → nearby clients: {@code attackerId} landed a hit on {@code targetId}. The only trigger for impact frames,
 * camera impulses and hit-stop, so misses never produce them.
 *
 * @param tier  impact tier after upgrades: 1 light, 2 heavy, 3 major (poise break or kill)
 * @param pos   where the blade met the target
 * @param dir   horizontal hit direction, attacker → target (unit)
 * @param flags {@link #STAGGER}, {@link #KILL}, {@link #CRIT}
 */
public record HitConfirmedPayload(int attackerId, int targetId, int tier, Vec3 pos, Vec3 dir, int flags)
        implements CustomPacketPayload {
    public static final int STAGGER = 1, KILL = 2, CRIT = 4, RESONANT = 8,
            SEVERANCE = 16, TELEKINETIC = 32, PARRY = 64, CRYSTAL = 128,
            VERTICAL = 256, THUNDER = 512, PLASMA = 1024, CLASH = 2048,
            COMBINED = 4096, OVERDRIVE = 8192, FLAME = 16384, EVOLUTION = 32768;
    public static final Type<HitConfirmedPayload> TYPE = new Type<>(IntelligentEvolution.id("hit_confirmed"));
    public static final StreamCodec<FriendlyByteBuf, HitConfirmedPayload> STREAM_CODEC =
            StreamCodec.ofMember(HitConfirmedPayload::write, HitConfirmedPayload::read);

    private void write(FriendlyByteBuf buf) {
        buf.writeVarInt(attackerId);
        buf.writeVarInt(targetId);
        buf.writeByte(tier);
        buf.writeDouble(pos.x).writeDouble(pos.y).writeDouble(pos.z);
        buf.writeFloat((float) dir.x).writeFloat((float) dir.y).writeFloat((float) dir.z);
        buf.writeVarInt(flags);
    }

    private static HitConfirmedPayload read(FriendlyByteBuf buf) {
        int attacker = buf.readVarInt();
        int target = buf.readVarInt();
        int tier = buf.readByte();
        Vec3 pos = new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble());
        Vec3 dir = new Vec3(buf.readFloat(), buf.readFloat(), buf.readFloat());
        return new HitConfirmedPayload(attacker, target, tier, pos, dir, buf.readVarInt());
    }

    public boolean has(int flag) {
        return (flags & flag) != 0;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
