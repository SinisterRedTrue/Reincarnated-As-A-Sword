package com.intelligentevolution.sword;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/**
 * The sword's base attributes. Immutable; replace the whole record to change a stat.
 * Defaults are the Stage I "Awakened Blade" values. Missing fields in saved data fall back to these defaults,
 * so new stats can be added later without breaking old saves.
 */
public record SwordStats(
        float attackPower,
        float magicPower,
        float maxMana,
        float manaRegenPerSecond,
        float maxTelekinesis,
        float telekinesisRegenPerSecond,
        float telekineticStrength,
        float durability,
        int skillCapacity,
        float windAffinity,
        float fireAffinity,
        float lightningAffinity
) {
    public static final SwordStats DEFAULT = new SwordStats(4.0f, 1.0f, 100.0f, 2.0f, 100.0f, 8.0f, 1.0f, 1.0f, 3, 1.0f, 1.0f, 1.0f);

    public static final Codec<SwordStats> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.FLOAT.optionalFieldOf("attack_power", DEFAULT.attackPower).forGetter(SwordStats::attackPower),
            Codec.FLOAT.optionalFieldOf("magic_power", DEFAULT.magicPower).forGetter(SwordStats::magicPower),
            Codec.FLOAT.optionalFieldOf("max_mana", DEFAULT.maxMana).forGetter(SwordStats::maxMana),
            Codec.FLOAT.optionalFieldOf("mana_regen", DEFAULT.manaRegenPerSecond).forGetter(SwordStats::manaRegenPerSecond),
            Codec.FLOAT.optionalFieldOf("max_telekinesis", DEFAULT.maxTelekinesis).forGetter(SwordStats::maxTelekinesis),
            Codec.FLOAT.optionalFieldOf("telekinesis_regen", DEFAULT.telekinesisRegenPerSecond).forGetter(SwordStats::telekinesisRegenPerSecond),
            Codec.FLOAT.optionalFieldOf("telekinetic_strength", DEFAULT.telekineticStrength).forGetter(SwordStats::telekineticStrength),
            Codec.FLOAT.optionalFieldOf("durability", DEFAULT.durability).forGetter(SwordStats::durability),
            Codec.INT.optionalFieldOf("skill_capacity", DEFAULT.skillCapacity).forGetter(SwordStats::skillCapacity),
            Codec.FLOAT.optionalFieldOf("wind_affinity", DEFAULT.windAffinity).forGetter(SwordStats::windAffinity),
            Codec.FLOAT.optionalFieldOf("fire_affinity", DEFAULT.fireAffinity).forGetter(SwordStats::fireAffinity),
            Codec.FLOAT.optionalFieldOf("lightning_affinity", DEFAULT.lightningAffinity).forGetter(SwordStats::lightningAffinity)
    ).apply(i, SwordStats::new));

    /** Stat names usable by crystal rewards and commands (codec field names). */
    public static final java.util.List<String> STAT_NAMES = java.util.List.of("attack_power", "magic_power", "max_mana", "mana_regen",
            "max_telekinesis", "telekinesis_regen", "telekinetic_strength", "durability", "wind_affinity", "fire_affinity", "lightning_affinity");

    /** A copy with {@code amount} added to the named stat (codec field name); unknown names change nothing. */
    public SwordStats plus(String stat, float amount) {
        return switch (stat) {
            case "attack_power" -> new SwordStats(attackPower + amount, magicPower, maxMana, manaRegenPerSecond, maxTelekinesis, telekinesisRegenPerSecond, telekineticStrength, durability, skillCapacity, windAffinity, fireAffinity, lightningAffinity);
            case "magic_power" -> new SwordStats(attackPower, magicPower + amount, maxMana, manaRegenPerSecond, maxTelekinesis, telekinesisRegenPerSecond, telekineticStrength, durability, skillCapacity, windAffinity, fireAffinity, lightningAffinity);
            case "max_mana" -> new SwordStats(attackPower, magicPower, maxMana + amount, manaRegenPerSecond, maxTelekinesis, telekinesisRegenPerSecond, telekineticStrength, durability, skillCapacity, windAffinity, fireAffinity, lightningAffinity);
            case "mana_regen" -> new SwordStats(attackPower, magicPower, maxMana, manaRegenPerSecond + amount, maxTelekinesis, telekinesisRegenPerSecond, telekineticStrength, durability, skillCapacity, windAffinity, fireAffinity, lightningAffinity);
            case "max_telekinesis" -> new SwordStats(attackPower, magicPower, maxMana, manaRegenPerSecond, maxTelekinesis + amount, telekinesisRegenPerSecond, telekineticStrength, durability, skillCapacity, windAffinity, fireAffinity, lightningAffinity);
            case "telekinesis_regen" -> new SwordStats(attackPower, magicPower, maxMana, manaRegenPerSecond, maxTelekinesis, telekinesisRegenPerSecond + amount, telekineticStrength, durability, skillCapacity, windAffinity, fireAffinity, lightningAffinity);
            case "telekinetic_strength" -> new SwordStats(attackPower, magicPower, maxMana, manaRegenPerSecond, maxTelekinesis, telekinesisRegenPerSecond, telekineticStrength + amount, durability, skillCapacity, windAffinity, fireAffinity, lightningAffinity);
            case "durability" -> new SwordStats(attackPower, magicPower, maxMana, manaRegenPerSecond, maxTelekinesis, telekinesisRegenPerSecond, telekineticStrength, durability + amount, skillCapacity, windAffinity, fireAffinity, lightningAffinity);
            case "wind_affinity" -> new SwordStats(attackPower, magicPower, maxMana, manaRegenPerSecond, maxTelekinesis, telekinesisRegenPerSecond, telekineticStrength, durability, skillCapacity, windAffinity + amount, fireAffinity, lightningAffinity);
            case "fire_affinity" -> new SwordStats(attackPower, magicPower, maxMana, manaRegenPerSecond, maxTelekinesis, telekinesisRegenPerSecond, telekineticStrength, durability, skillCapacity, windAffinity, fireAffinity + amount, lightningAffinity);
            case "lightning_affinity" -> new SwordStats(attackPower, magicPower, maxMana, manaRegenPerSecond, maxTelekinesis, telekinesisRegenPerSecond, telekineticStrength, durability, skillCapacity, windAffinity, fireAffinity, lightningAffinity + amount);
            default -> this;
        };
    }

    /** Damage multiplier for an element ("wind", "fire", "lightning"); 1 for anything else. */
    public float affinity(String element) {
        return switch (element) {
            case "wind" -> windAffinity;
            case "fire" -> fireAffinity;
            case "lightning" -> lightningAffinity;
            default -> 1f;
        };
    }
}
