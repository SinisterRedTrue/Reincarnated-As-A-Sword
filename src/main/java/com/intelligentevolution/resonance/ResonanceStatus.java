package com.intelligentevolution.resonance;

import com.intelligentevolution.IntelligentEvolution;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

public record ResonanceStatus(int flags, int stamina, int meter, String partner, int prompt, int token,
                              int ticks, int duration, List<Shared> shared) implements CustomPacketPayload {
    public record Shared(int slot, ResourceLocation skill, int seconds) {}

    public static final int WIELDER = 1, HELD = 2, DRIVE = 4, VOTED = 8, INFUSED = 16, READY = 32, LOCKED = 64, WARDED = 128;
    public static final int NONE = 0, COUNTER = 1, CLASH = 2, REINFORCE = 3, ASSIST = 4, LAUNCH = 5;
    public static final ResonanceStatus EMPTY = new ResonanceStatus(0, 0, 0, "", NONE, 0, 0, 0, List.of());
    public static final Type<ResonanceStatus> TYPE = new Type<>(IntelligentEvolution.id("resonance_status"));
    public static final StreamCodec<FriendlyByteBuf, ResonanceStatus> STREAM_CODEC = StreamCodec.ofMember(
            (p, b) -> {
                b.writeByte(p.flags).writeByte(p.stamina).writeByte(p.meter);
                b.writeUtf(p.partner, 32);
                b.writeByte(p.prompt).writeVarInt(p.token).writeVarInt(p.ticks).writeVarInt(p.duration);
                b.writeCollection(p.shared, (buf, entry) -> {
                    buf.writeByte(entry.slot);
                    buf.writeResourceLocation(entry.skill);
                    buf.writeVarInt(entry.seconds);
                });
            },
            b -> new ResonanceStatus(b.readUnsignedByte(), b.readUnsignedByte(), b.readUnsignedByte(),
                    b.readUtf(32), b.readUnsignedByte(), b.readVarInt(), b.readVarInt(), b.readVarInt(),
                    b.readCollection(FriendlyByteBuf.limitValue(ArrayList::new, 3),
                            buf -> new Shared(buf.readUnsignedByte(), buf.readResourceLocation(), buf.readVarInt()))));

    public boolean has(int flag) {
        return (flags & flag) != 0;
    }

    @Override
    public Type<ResonanceStatus> type() {
        return TYPE;
    }
}
