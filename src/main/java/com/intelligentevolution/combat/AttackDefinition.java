package com.intelligentevolution.combat;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Optional;

/**
 * Data-driven attack (datapack registry {@code intelligent_evolution:attack}, synced to clients).
 * Timeline, in ticks: anticipation → windup → acceleration → active → impact → follow-through → recovery.
 * Hits are tested during {@code active} and {@code impact}, against the blade swept along the same keyframes the
 * renderer draws, so the visible arc and the hitbox are the same data.
 *
 * @param cancelAfter   tick from which a buffered input may start the next attack (combo responsiveness)
 * @param comboWindow   ticks after the attack ends in which a light input continues the chain via {@code next}
 * @param next          next attack in the light combo chain; none ends the chain
 * @param dash          optional forward movement along the attack direction (Telekinetic Lunge)
 * @param impactTier    0 none, 1 light, 2 heavy, 3 major (hit-stop / impact frames in P8)
 */
public record AttackDefinition(Phases phases, float damage, float poiseDamage, float knockback, float lift,
                               int cancelAfter, int comboWindow, Optional<ResourceLocation> next,
                               float telekinesisCost, Optional<Dash> dash, int impactTier, List<Keyframe> keyframes,
                               Optional<Float> cutPlane) {

    public record Phases(int anticipation, int windup, int acceleration, int active, int impact, int followThrough, int recovery) {
        public static final Codec<Phases> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("anticipation").forGetter(Phases::anticipation),
                Codec.INT.fieldOf("windup").forGetter(Phases::windup),
                Codec.INT.fieldOf("acceleration").forGetter(Phases::acceleration),
                Codec.INT.fieldOf("active").forGetter(Phases::active),
                Codec.INT.fieldOf("impact").forGetter(Phases::impact),
                Codec.INT.fieldOf("follow_through").forGetter(Phases::followThrough),
                Codec.INT.fieldOf("recovery").forGetter(Phases::recovery)
        ).apply(i, Phases::new));

        public int total() {
            return anticipation + windup + acceleration + active + impact + followThrough + recovery;
        }

        /** First tick at which the blade can hit (end of the acceleration phase). */
        public int hitStart() {
            return anticipation + windup + acceleration;
        }

        /** Tick at which the hit window closes. */
        public int hitEnd() {
            return hitStart() + active + impact;
        }
    }

    /** Moves the sword {@code distance} blocks along the attack direction between {@code start} and {@code end}. */
    public record Dash(int start, int end, float distance) {
        public static final Codec<Dash> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("start").forGetter(Dash::start),
                Codec.INT.fieldOf("end").forGetter(Dash::end),
                Codec.FLOAT.fieldOf("distance").forGetter(Dash::distance)
        ).apply(i, Dash::new));

        public float speedPerTick() {
            return distance / Math.max(1, end - start);
        }

        public boolean activeAt(int tick) {
            return tick >= start && tick < end;
        }
    }

    private static final Codec<AttackDefinition> RAW = RecordCodecBuilder.create(i -> i.group(
            Phases.CODEC.fieldOf("phases").forGetter(AttackDefinition::phases),
            Codec.FLOAT.fieldOf("damage").forGetter(AttackDefinition::damage),
            Codec.FLOAT.optionalFieldOf("poise_damage", 0f).forGetter(AttackDefinition::poiseDamage),
            Codec.FLOAT.optionalFieldOf("knockback", 0.4f).forGetter(AttackDefinition::knockback),
            Codec.FLOAT.optionalFieldOf("lift", 0.1f).forGetter(AttackDefinition::lift),
            Codec.INT.fieldOf("cancel_after").forGetter(AttackDefinition::cancelAfter),
            Codec.INT.optionalFieldOf("combo_window", 0).forGetter(AttackDefinition::comboWindow),
            ResourceLocation.CODEC.optionalFieldOf("next").forGetter(AttackDefinition::next),
            Codec.FLOAT.optionalFieldOf("telekinesis_cost", 0f).forGetter(AttackDefinition::telekinesisCost),
            Dash.CODEC.optionalFieldOf("dash").forGetter(AttackDefinition::dash),
            Codec.INT.optionalFieldOf("impact_tier", 1).forGetter(AttackDefinition::impactTier),
            Keyframe.CODEC.listOf().fieldOf("keyframes").forGetter(AttackDefinition::keyframes),
            Codec.floatRange(-90f, 90f).optionalFieldOf("cut_plane").forGetter(AttackDefinition::cutPlane)
    ).apply(i, AttackDefinition::new));

    public static final Codec<AttackDefinition> CODEC = RAW.validate(AttackDefinition::validate);

    private static DataResult<AttackDefinition> validate(AttackDefinition d) {
        List<Keyframe> k = d.keyframes;
        if (k.size() < 2) return DataResult.error(() -> "an attack needs at least 2 keyframes");
        if (k.get(0).tick() != 0f) return DataResult.error(() -> "the first keyframe must be at tick 0");
        if (k.get(k.size() - 1).tick() != d.phases.total()) {
            return DataResult.error(() -> "the last keyframe must be at tick " + d.phases.total() + " (the sum of the phases)");
        }
        for (int i = 1; i < k.size(); i++) {
            if (k.get(i).tick() <= k.get(i - 1).tick()) return DataResult.error(() -> "keyframe ticks must increase");
        }
        if (d.cancelAfter < 0 || d.cancelAfter > d.phases.total()) return DataResult.error(() -> "cancel_after outside the attack");
        return DataResult.success(d);
    }

    public int totalTicks() {
        return phases.total();
    }

    public boolean inHitWindow(int tick) {
        return tick > phases.hitStart() && tick <= phases.hitEnd();
    }

    /** Interpolated keyframe at {@code t} ticks (clamped to the attack). */
    public Keyframe sample(float t) {
        t = Math.max(0f, Math.min(t, totalTicks()));
        for (int i = 1; i < keyframes.size(); i++) {
            Keyframe b = keyframes.get(i);
            if (t <= b.tick()) {
                Keyframe a = keyframes.get(i - 1);
                float u = b.ease().apply((t - a.tick()) / (b.tick() - a.tick()));
                return new Keyframe(t, Keyframe.lerp(a.angle(), b.angle(), u), Keyframe.lerp(a.radius(), b.radius(), u),
                        Keyframe.lerp(a.height(), b.height(), u), Keyframe.lerp(a.yaw(), b.yaw(), u),
                        Keyframe.lerp(a.pitch(), b.pitch(), u), Keyframe.lerp(a.roll(), b.roll(), u), Easing.LINEAR);
            }
        }
        return keyframes.get(keyframes.size() - 1);
    }
}
