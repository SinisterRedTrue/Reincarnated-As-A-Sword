package com.intelligentevolution.crystal;

import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;

import java.util.List;
import java.util.Optional;

/**
 * What a mob's crystal gives (datapack {@code data/<ns>/crystal_sources/*.json}, reloadable with /reload).
 *
 * <pre>{
 *   "entity": "minecraft:blaze"  (or a tag: "#minecraft:skeletons"),
 *   "requires": "charged"        (optional condition on the mob; only "charged" = powered creeper so far),
 *   "rarity": "uncommon", "affinity": "fire", "evolution_xp": 25,
 *   "rolls": [ { "skill": "intelligent_evolution:flame_blade", "chance": 0.35, "skill_xp": 40 },
 *              { "stat": "magic_power", "amount": 0.5 } ]
 * }</pre>
 * A skill roll teaches the skill with {@code chance}; if the sword already knows it, it always gives {@code skill_xp}.
 * A stat roll adds {@code amount} with {@code chance} (default 1). Everything scales with the crystal's potency (the
 * farm guard lowers it for mobs farmed in quick succession).
 */
public record CrystalSource(Either<TagKey<EntityType<?>>, ResourceLocation> entity, Optional<String> requires,
                            CrystalRarity rarity, String affinity, int evolutionXp, List<Roll> rolls) {

    public record Roll(Optional<ResourceLocation> skill, Optional<String> stat, float chance, float amount, int skillXp) {
        public static final Codec<Roll> CODEC = RecordCodecBuilder.create(i -> i.group(
                ResourceLocation.CODEC.optionalFieldOf("skill").forGetter(Roll::skill),
                Codec.STRING.optionalFieldOf("stat").forGetter(Roll::stat),
                Codec.FLOAT.optionalFieldOf("chance", 1f).forGetter(Roll::chance),
                Codec.FLOAT.optionalFieldOf("amount", 0f).forGetter(Roll::amount),
                Codec.INT.optionalFieldOf("skill_xp", 20).forGetter(Roll::skillXp)
        ).apply(i, Roll::new));
    }

    /** "#namespace:path" is a tag, anything else an entity id. */
    private static final Codec<Either<TagKey<EntityType<?>>, ResourceLocation>> ENTITY_CODEC = Codec.STRING.comapFlatMap(
            s -> s.startsWith("#")
                    ? ResourceLocation.read(s.substring(1)).map(id -> Either.left(TagKey.create(Registries.ENTITY_TYPE, id)))
                    : ResourceLocation.read(s).map(Either::right),
            e -> e.map(t -> "#" + t.location(), ResourceLocation::toString));

    public static final Codec<CrystalSource> CODEC = RecordCodecBuilder.create(i -> i.group(
            ENTITY_CODEC.fieldOf("entity").forGetter(CrystalSource::entity),
            Codec.STRING.optionalFieldOf("requires").forGetter(CrystalSource::requires),
            CrystalRarity.CODEC.optionalFieldOf("rarity", CrystalRarity.COMMON).forGetter(CrystalSource::rarity),
            Codec.STRING.optionalFieldOf("affinity", "none").forGetter(CrystalSource::affinity),
            Codec.INT.optionalFieldOf("evolution_xp", 0).forGetter(CrystalSource::evolutionXp),
            Roll.CODEC.listOf().optionalFieldOf("rolls", List.of()).forGetter(CrystalSource::rolls)
    ).apply(i, CrystalSource::new));

    /**
     * How well this source matches a mob of {@code type} (0 = not at all). A met condition beats a plain entity id,
     * which beats a tag, so "charged creeper" wins over "creeper".
     */
    public int specificity(EntityType<?> type, boolean charged) {
        boolean typeMatch = entity.map(type::is, id -> id.equals(BuiltInRegistries.ENTITY_TYPE.getKey(type)));
        if (!typeMatch) return 0;
        if (requires.isPresent()) return "charged".equals(requires.get()) && charged ? 3 : 0;
        return entity.left().isPresent() ? 1 : 2;
    }

    public static boolean charged(LivingEntity mob) {
        return mob instanceof Creeper c && c.isPowered();
    }

    /** Crystal colour for an affinity (original palette). */
    public static int color(String affinity) {
        return switch (affinity) {
            case "fire" -> 0xFF7A1F;
            case "wind" -> 0x8FF2D2;
            case "lightning" -> 0x9CC8FF;
            case "poison" -> 0x9BE05A;
            default -> 0xB59CFF;
        };
    }
}
