package com.intelligentevolution.resonance;

import com.intelligentevolution.IntelligentEvolution;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

public record ResonanceInput(int action, int token, int forward, int strafe) implements CustomPacketPayload {
    public enum Action {
        STEP, PARRY, RUSH, GRIP, RELEASE, INFUSE, OVERDRIVE, COUNTER, FORCE, DUEL_COUNTER, FEINT, REINFORCE,
        CUT, ASSIST, WARD, LAUNCH, ACCEPT_LAUNCH, SHARED_1, SHARED_2, SHARED_3;

        private static final Action[] VALUES = values();

        public static Action byId(int id) {
            return id >= 0 && id < VALUES.length ? VALUES[id] : null;
        }
    }

    public static final Type<ResonanceInput> TYPE = new Type<>(IntelligentEvolution.id("resonance_input"));
    public static final StreamCodec<FriendlyByteBuf, ResonanceInput> STREAM_CODEC = StreamCodec.ofMember(
            (p, b) -> b.writeByte(p.action).writeVarInt(p.token).writeByte(p.forward).writeByte(p.strafe),
            b -> new ResonanceInput(b.readUnsignedByte(), b.readVarInt(), b.readByte(), b.readByte()));

    @Override
    public Type<ResonanceInput> type() {
        return TYPE;
    }
}
