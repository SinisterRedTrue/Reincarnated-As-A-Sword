package com.intelligentevolution.skill;

import com.intelligentevolution.combat.AttackDefinition;
import com.intelligentevolution.combat.BladePose;
import com.intelligentevolution.combat.SwordCombat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Air Slash (wind, key 1 by default): the sword swings (alternating horizontal and diagonal motions) and at the end of
 * the swing's acceleration releases a crescent that flies {@code range} blocks at {@code speed} blocks/tick and
 * pierces up to {@code pierce} targets. From {@code twin_level} two crossed crescents fly together.
 * Damage {@code 6 + 1.5 × level × wind affinity}; light tier unless it hits a staggered target (crit: major tier).
 */
final class AirSlash {
    /** A cast waiting for its swing to reach the release tick. */
    record Pending(ResourceLocation attack, int level, float roll, float yaw, float pitch, SkillDefinition def) {}

    static AbilityService.Result cast(ServerPlayer player, SkillDefinition def, int level, float yaw, float pitch) {
        if (!SwordCombat.canAct(player)) return AbilityService.Result.BUSY;
        if (def.attacks().isEmpty()) return AbilityService.Result.UNKNOWN;
        AbilityService.State s = AbilityService.state(player);
        int variant = Math.floorMod(s.airSlashCount++, def.attacks().size());
        ResourceLocation attack = def.attacks().get(variant);
        if (!SwordCombat.startAbilityMotion(player, attack, yaw, pitch)) return AbilityService.Result.UNKNOWN;
        float roll = variant == 0 ? 0f : def.param("diagonal_roll", 35f);
        s.airSlash = new Pending(attack, level, roll, yaw, pitch, def);
        return AbilityService.Result.OK;
    }

    static void onAttackTick(ServerPlayer player, AbilityService.State s, @Nullable ResourceLocation attackId,
                             AttackDefinition def, int t) {
        Pending p = s.airSlash;
        if (p == null) return;
        if (!p.attack().equals(attackId)) {
            s.airSlash = null; // interrupted by another motion
            return;
        }
        if (t < def.phases().hitStart()) return;
        s.airSlash = null;
        release(player, p);
    }

    /** Spawns the crescent(s) in front of the sword along the cast's aim. */
    static void release(ServerPlayer player, Pending p) {
        SkillDefinition def = p.def();
        float pitch = Mth.clamp(p.pitch(), -BladePose.MAX_FRAME_PITCH, BladePose.MAX_FRAME_PITCH);
        Vec3 dir = Vec3.directionFromRotation(pitch, p.yaw());
        Vec3 origin = AbilityService.swordCentre(player).add(dir.scale(def.param("spawn_ahead", 0.8f)));
        float damage = (def.param("damage_base", 6f) + def.param("damage_per_level", 1.5f) * p.level())
                * AbilityService.power(player, def.element());
        SwordCombat.HitSpec spec = SlashProjectile.spec(damage, def.param("knockback", 0.5f), def.param("poise_damage", 8f),
                AbilityService.WIND_COLOR, false);
        boolean twin = p.level() >= (int) def.param("twin_level", 3f);
        float[] rolls = twin ? new float[]{def.param("twin_roll", 35f), -def.param("twin_roll", 35f)} : new float[]{p.roll()};
        for (float roll : rolls) {
            AbilityService.launch(player.serverLevel(), new SlashProjectile(player, SlashProjectile.Kind.WIND, origin, dir, roll, 1f,
                    def.param("speed", 1.6f), def.param("range", 16f), (int) def.param("pierce", 3f), spec,
                    def.param("crit_multiplier", 1.5f), 0));
        }
        player.serverLevel().playSound(null, origin.x, origin.y, origin.z, SoundEvents.BREEZE_SHOOT, SoundSource.PLAYERS, 1.0f, 1.3f);
        player.serverLevel().playSound(null, origin.x, origin.y, origin.z, SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0f, 0.7f);
    }

    private AirSlash() {}
}
