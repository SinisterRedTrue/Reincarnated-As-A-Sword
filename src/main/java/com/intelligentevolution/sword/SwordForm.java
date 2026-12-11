package com.intelligentevolution.sword;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Public, cosmetic sword-form state. Synced to every client that can see the player, so it must only hold
 * what other players are allowed to know. Private progression lives in {@link SwordData}.
 *
 * @param active whether the player is currently a sword
 * @param stage  evolution stage (1 = Awakened Blade); drives which model other players see
 */
public record SwordForm(boolean active, int stage) {
    public static final SwordForm HUMAN = new SwordForm(false, 1);

    public static final Codec<SwordForm> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.BOOL.optionalFieldOf("active", false).forGetter(SwordForm::active),
            Codec.INT.optionalFieldOf("stage", 1).forGetter(SwordForm::stage)
    ).apply(i, SwordForm::new));

    public static final StreamCodec<ByteBuf, SwordForm> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, SwordForm::active,
            ByteBufCodecs.VAR_INT, SwordForm::stage,
            SwordForm::new);

    public SwordForm withActive(boolean active) {
        return new SwordForm(active, stage);
    }

    public SwordForm withStage(int stage) {
        return new SwordForm(active, stage);
    }
}
