package com.intelligentevolution.skill;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;

import java.util.List;

/** One server-synced two-skill recipe. Both slots spend the shared cooldown when a recipe commits. */
public record ComboDefinition(List<ResourceLocation> skills, Behavior behavior, int window, int cooldown,
                              float mana, float telekinesis, float damage, int duration,
                              float speed, float range, int pierce, int color) {
    public enum Behavior implements StringRepresentable {
        TEMPEST("tempest"), SEVERANCE("severance"), PLASMA("plasma");

        static final Codec<Behavior> CODEC = StringRepresentable.fromEnum(Behavior::values);
        private final String key;

        Behavior(String key) { this.key = key; }

        @Override public String getSerializedName() { return key; }
    }

    public static final Codec<ComboDefinition> CODEC = RecordCodecBuilder.<ComboDefinition>create(i -> i.group(
            ResourceLocation.CODEC.listOf().fieldOf("skills").forGetter(ComboDefinition::skills),
            Behavior.CODEC.fieldOf("behavior").forGetter(ComboDefinition::behavior),
            Codec.intRange(4, 30).fieldOf("window").forGetter(ComboDefinition::window),
            Codec.intRange(10, 3000).fieldOf("cooldown").forGetter(ComboDefinition::cooldown),
            Codec.floatRange(0, 1000).fieldOf("mana").forGetter(ComboDefinition::mana),
            Codec.floatRange(0, 1000).fieldOf("telekinesis").forGetter(ComboDefinition::telekinesis),
            Codec.floatRange(0, 1000).fieldOf("damage").forGetter(ComboDefinition::damage),
            Codec.intRange(1, 200).fieldOf("duration").forGetter(ComboDefinition::duration),
            Codec.floatRange(0.1f, 4f).fieldOf("speed").forGetter(ComboDefinition::speed),
            Codec.floatRange(1, 48).fieldOf("range").forGetter(ComboDefinition::range),
            Codec.intRange(1, 12).fieldOf("pierce").forGetter(ComboDefinition::pierce),
            Codec.intRange(0, 0xFFFFFF).fieldOf("color").forGetter(ComboDefinition::color)
    ).apply(i, ComboDefinition::new)).validate(d -> d.skills.size() == 2 && !d.skills.get(0).equals(d.skills.get(1))
            ? DataResult.success(d) : DataResult.error(() -> "a combo requires two different skill IDs"));
}
