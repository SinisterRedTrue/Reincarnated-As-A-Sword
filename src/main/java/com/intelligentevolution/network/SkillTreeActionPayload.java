package com.intelligentevolution.network;

import com.intelligentevolution.IntelligentEvolution;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.Optional;

/**
 * Client → server intent from the Sword screen: unlock a skill tree node, evolve, or mark active nodes as seen.
 * The server re-checks every rule ({@code EvolutionService}).
 */
public record SkillTreeActionPayload(Action action, Optional<ResourceLocation> node) implements CustomPacketPayload {
    public enum Action { UNLOCK, EVOLVE, MARK_SEEN }

    public static final Type<SkillTreeActionPayload> TYPE = new Type<>(IntelligentEvolution.id("skill_tree_action"));
    public static final StreamCodec<ByteBuf, SkillTreeActionPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.idMapper(i -> Action.values()[Math.floorMod(i, Action.values().length)], Action::ordinal), SkillTreeActionPayload::action,
            ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), SkillTreeActionPayload::node,
            SkillTreeActionPayload::new);

    public static SkillTreeActionPayload unlock(ResourceLocation node) {
        return new SkillTreeActionPayload(Action.UNLOCK, Optional.of(node));
    }

    public static SkillTreeActionPayload of(Action action) {
        return new SkillTreeActionPayload(action, Optional.empty());
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
