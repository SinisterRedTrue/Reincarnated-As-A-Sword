package com.intelligentevolution.skill;

import com.intelligentevolution.combat.AttackDefinition;
import com.intelligentevolution.combat.BladePose;
import com.intelligentevolution.combat.IEAttacks;
import com.intelligentevolution.combat.IEDamageTypes;
import com.intelligentevolution.combat.OrientedBox;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.vfx.VfxEvents;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

/**
 * Flame Blade (fire, a buff): for {@code duration} ticks every strike deals {@code 3 + level} extra damage and sets
 * the target burning; each swing leaves a short burning trail that hurts what stands in it; heavy attacks also release
 * a short flame crescent. A strike that turns out major (poise break, kill) is a crit: fire impact frame.
 */
final class FlameBlade {
    /** One blade position from a swing, burning until {@code until}. */
    record Segment(Vec3 a, Vec3 b, long until) {}

    static AbilityService.Result cast(ServerPlayer player, SkillDefinition def, int level) {
        AbilityService.State s = AbilityService.state(player);
        s.flameUntil = player.level().getGameTime() + (int) def.param("duration", 240f);
        s.flameLevel = level;
        player.setData(IEAttachments.ABILITY_VISUALS, new AbilityVisuals(s.flameUntil, level));
        Vec3 c = AbilityService.swordCentre(player);
        ServerLevel lvl = player.serverLevel();
        lvl.playSound(null, c.x, c.y, c.z, SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 1.0f, 0.8f);
        lvl.playSound(null, c.x, c.y, c.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.7f, 0.6f);
        VfxEvents.broadcast(lvl, VfxIds.FLAME_BURST, player.position(), new Vec3(0, 1, 0), 0.7f, -1, player);
        return AbilityService.Result.OK;
    }

    static float bonus(ServerPlayer player, AbilityService.State s) {
        SkillDefinition def = def(player);
        float base = def == null ? 3f : def.param("bonus_base", 3f);
        float per = def == null ? 1f : def.param("bonus_per_level", 1f);
        return (base + per * s.flameLevel) * AbilityService.power(player, "fire");
    }

    static void onStrike(ServerPlayer player, LivingEntity target) {
        SkillDefinition def = def(player);
        target.igniteForSeconds(def == null ? 3f : def.param("burn_seconds", 3f));
    }

    static void onAttackTick(ServerPlayer player, AbilityService.State s, @Nullable ResourceLocation attackId,
                             AttackDefinition def, int t, float yaw, float pitch) {
        long now = player.level().getGameTime();
        if (s.flameUntil <= now) return;
        SkillDefinition skill = def(player);
        if (skill == null) return;
        // Burning trail: where the blade passed during its hit window.
        if (def.inHitWindow(t)) {
            BladePose pose = BladePose.of(def, t, yaw, pitch);
            s.fireTrail.add(new Segment(pose.point(player.position(), BladePose.GUARD_Z), pose.point(player.position(), BladePose.TIP_Z),
                    now + (int) skill.param("trail_ticks", 20f)));
        }
        // Heavy attacks release a short flame crescent as the blade starts its hit.
        if (IEAttacks.THRUST.equals(attackId) && t == def.phases().hitStart()) {
            float p = Mth.clamp(pitch, -BladePose.MAX_FRAME_PITCH, BladePose.MAX_FRAME_PITCH);
            Vec3 dir = Vec3.directionFromRotation(p, yaw);
            Vec3 origin = AbilityService.swordCentre(player).add(dir.scale(1.0));
            float damage = (skill.param("crescent_damage_base", 4f) + skill.param("crescent_damage_per_level", 1f) * s.flameLevel)
                    * AbilityService.power(player, "fire");
            SwordCombat.HitSpec spec = SlashProjectile.spec(damage, 0.6f, skill.param("crescent_poise", 10f), AbilityService.FIRE_COLOR, true);
            AbilityService.launch(player.serverLevel(), new SlashProjectile(player, SlashProjectile.Kind.FIRE, origin, dir, 90f,
                    skill.param("crescent_scale", 0.7f), skill.param("crescent_speed", 1.2f), skill.param("crescent_range", 6f),
                    (int) skill.param("crescent_pierce", 3f), spec, 1f, (int) skill.param("burn_seconds", 3f)));
            Vec3 c = origin;
            player.serverLevel().playSound(null, c.x, c.y, c.z, SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 0.8f, 1.2f);
        }
    }

    static void tick(ServerPlayer player, AbilityService.State s) {
        long now = player.level().getGameTime();
        if (s.flameUntil != 0 && s.flameUntil <= now) end(player, s);
        s.fireTrail.removeIf(seg -> seg.until() <= now);
        if (s.fireTrail.isEmpty()) return;
        SkillDefinition skill = def(player);
        int interval = skill == null ? 10 : Math.max(1, (int) skill.param("trail_interval", 10f));
        if (now % interval != 0) return;
        float damage = skill == null ? 1f : skill.param("trail_damage", 1f);
        ServerLevel level = player.serverLevel();
        Set<Integer> burned = new HashSet<>();
        for (Segment seg : s.fireTrail) {
            OrientedBox box = AbilityGeometry.segmentBox(seg.a(), seg.b(), 0.35);
            for (Entity e : level.getEntities(player, box.bounds().inflate(0.2), e -> e instanceof LivingEntity l && l.isAlive())) {
                if (burned.contains(e.getId()) || player.isAlliedTo(e)) continue;
                if (e instanceof Player victim && !player.canHarmPlayer(victim)) continue;
                if (!box.intersects(e.getBoundingBox())) continue;
                burned.add(e.getId());
                LivingEntity living = (LivingEntity) e;
                living.invulnerableTime = 0;
                living.hurt(IEDamageTypes.source(IEDamageTypes.SWORD_MAGIC, player), damage);
                if (living.getRemainingFireTicks() < 20) living.igniteForSeconds(1f);
            }
        }
    }

    static void end(ServerPlayer player, AbilityService.State s) {
        s.flameUntil = 0;
        s.flameLevel = 0;
        player.setData(IEAttachments.ABILITY_VISUALS, AbilityVisuals.NONE);
        Vec3 c = AbilityService.swordCentre(player);
        player.serverLevel().playSound(null, c.x, c.y, c.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.5f, 1.4f);
    }

    static @Nullable SkillDefinition def(ServerPlayer player) {
        return IESkills.get(player.level().registryAccess(), IESkills.FLAME_BLADE);
    }

    /** Live trail segments (tests). */
    static int trailSize(ServerPlayer player) {
        return AbilityService.state(player).fireTrail.size();
    }

    private FlameBlade() {}
}
