package com.intelligentevolution.skill;

import com.intelligentevolution.combat.AttackDefinition;
import com.intelligentevolution.combat.BladePose;
import com.intelligentevolution.combat.IEAttacks;
import com.intelligentevolution.combat.IEDamageTypes;
import com.intelligentevolution.combat.OrientedBox;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.vfx.VfxEvents;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

/**
 * Thunder Acceleration (lightning): a 0.5 s charge (the sword lowers, arcs gather), then a dash of up to
 * {@code range} blocks along the aim in 4 ticks that damages everything on the path; {@code discharge_delay} ticks
 * after the dash a discharge runs back along the path for {@code 4 + level} lightning damage. The first enemy hit by
 * the dash is a major hit.
 * <p>
 * Movement stays client-driven like the lunge (the attack's dash track; {@link com.intelligentevolution.sword.flight.FlightGuard}
 * allows the dash speed for its window). The server validates the destination at cast time (room to dash, loaded
 * chunks and no protected blocks along the way) and damages along the positions the player actually passes.
 */
public final class ThunderAcceleration {
    /** One running cast, aged by the server tick. */
    public static final class Cast {
        final SkillDefinition def;
        final int level;
        final Vec3 dir;
        final AttackDefinition.Dash dash;
        final int dischargeAge;
        /** The level the cast started in: a dash never continues into another dimension. */
        final ServerLevel world;
        int age;
        @Nullable Vec3 pathStart, prevPos, pathEnd;
        final Set<Integer> hit = new HashSet<>();
        boolean firstHit = true;
        /** Path the discharge ran along (tests). */
        public @Nullable Vec3 dischargedFrom, dischargedTo;
        public int dashHits, dischargeHits;

        Cast(SkillDefinition def, int level, Vec3 dir, AttackDefinition.Dash dash, ServerLevel in) {
            this.world = in;
            this.def = def;
            this.level = level;
            this.dir = dir;
            this.dash = dash;
            this.dischargeAge = dash.end() + (int) def.param("discharge_delay", 6f);
        }

        public int age() {
            return age;
        }
    }

    /** Direction the dash takes for an aim (pitch clamped like the client's dash). */
    public static Vec3 dashDirection(float yaw, float pitch) {
        return Vec3.directionFromRotation(Mth.clamp(pitch, -BladePose.MAX_FRAME_PITCH, BladePose.MAX_FRAME_PITCH), yaw);
    }

    /**
     * Checks the dash path from the sword's centre: stops at the first block, needs at least {@code min_range} blocks of
     * room, and every point on the way must be in a loaded chunk the player may interact with (spawn protection,
     * world border).
     */
    public static AbilityService.Result validatePath(ServerPlayer player, Vec3 dir, double range, double minRange) {
        ServerLevel level = player.serverLevel();
        Vec3 from = AbilityService.swordCentre(player);
        BlockHitResult hit = level.clip(new ClipContext(from, from.add(dir.scale(range)), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player));
        double dist = hit.getType() == HitResult.Type.BLOCK ? hit.getLocation().distanceTo(from) - 0.5 : range;
        if (dist < minRange) return AbilityService.Result.BLOCKED;
        for (double d = 0; d <= dist + 1.0e-6; d += 1.0) {
            BlockPos pos = BlockPos.containing(from.add(dir.scale(Math.min(d, dist))));
            if (!level.hasChunkAt(pos)) return AbilityService.Result.UNLOADED;
            if (!level.mayInteract(player, pos)) return AbilityService.Result.PROTECTED;
        }
        return AbilityService.Result.OK;
    }

    static AbilityService.Result cast(ServerPlayer player, SkillDefinition def, int level, float yaw, float pitch) {
        if (!SwordCombat.canAct(player)) return AbilityService.Result.BUSY;
        if (def.attacks().isEmpty()) return AbilityService.Result.UNKNOWN;
        ResourceLocation attackId = def.attacks().get(0);
        AttackDefinition attack = IEAttacks.get(player.level().registryAccess(), attackId);
        if (attack == null || attack.dash().isEmpty()) return AbilityService.Result.UNKNOWN;
        Vec3 dir = dashDirection(yaw, pitch);
        AbilityService.Result valid = validatePath(player, dir, attack.dash().get().distance(), def.param("min_range", 2f));
        if (valid != AbilityService.Result.OK) return valid;
        if (!SwordCombat.startAbilityMotion(player, attackId, yaw, pitch)) return AbilityService.Result.UNKNOWN;
        AbilityService.state(player).thunder = new Cast(def, level, dir, attack.dash().get(), player.serverLevel());
        ServerLevel lvl = player.serverLevel();
        Vec3 c = AbilityService.swordCentre(player);
        lvl.playSound(null, c.x, c.y, c.z, SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.8f, 2.0f);
        // Charge arcs around the blade for the windup (a = charge ticks).
        VfxEvents.broadcast(lvl, VfxIds.THUNDER_CHARGE, c, dir, 1f, -1, player, attack.dash().get().start(), 0f, 0f);
        return AbilityService.Result.OK;
    }

    static void tick(ServerPlayer player, AbilityService.State s) {
        Cast cast = s.thunder;
        if (cast == null) return;
        cast.age++;
        ServerLevel level = player.serverLevel();
        Vec3 centre = AbilityService.swordCentre(player);
        if (level != cast.world || (cast.prevPos != null && centre.distanceToSqr(cast.prevPos)
                > SwordCombat.MAX_SWEEP_STEP * SwordCombat.MAX_SWEEP_STEP)) {
            s.thunder = null; // moved by something else (teleport, portal): the path is no longer real
            return;
        }
        int dashStart = cast.dash.start();
        // The client starts its dash about one round trip after ours: follow its real positions for a few extra ticks.
        int sweepUntil = cast.dash.end() + (int) cast.def.param("lag_slack", 6f);

        if (cast.age == dashStart) {
            cast.pathStart = centre;
            cast.prevPos = centre;
            VfxEvents.broadcast(level, VfxIds.PRESSURE_RING, player.position(), cast.dir, 0.6f, AbilityService.THUNDER_COLOR, player);
            VfxEvents.broadcast(level, VfxIds.THUNDER_DASH, centre, cast.dir, 1f, -1, player,
                    cast.dash.end() - cast.dash.start(), cast.dash.distance(), 0f);
            level.playSound(null, centre.x, centre.y, centre.z, SoundEvents.TRIDENT_THUNDER.value(), SoundSource.PLAYERS, 0.6f, 1.6f);
            level.playSound(null, centre.x, centre.y, centre.z, SoundEvents.TRIDENT_RIPTIDE_1.value(), SoundSource.PLAYERS, 1.0f, 1.3f);
        }
        if (cast.age > dashStart && cast.age <= sweepUntil && cast.prevPos != null) {
            if (centre.distanceToSqr(cast.prevPos) > 1.0e-4) {
                sweep(player, cast, cast.prevPos, centre);
                cast.pathEnd = centre;
            }
            cast.prevPos = centre;
        }
        if (cast.age == cast.dischargeAge) {
            discharge(player, cast);
            s.thunder = null;
        }
    }

    private static void sweep(ServerPlayer player, Cast cast, Vec3 from, Vec3 to) {
        double radius = cast.def.param("hit_radius", 1.2f);
        OrientedBox box = AbilityGeometry.segmentBox(from, to, radius);
        float damage = cast.def.scaled("dash_damage", 6f, 1f, cast.level) * AbilityService.power(player, cast.def.element());
        for (Entity e : player.level().getEntities(player, box.bounds(), ThunderAcceleration::targetable)) {
            if (cast.hit.contains(e.getId()) || player.isAlliedTo(e) || !box.intersects(e.getBoundingBox())) continue;
            cast.hit.add(e.getId());
            int tier = cast.firstHit ? SwordCombat.TIER_MAJOR : SwordCombat.TIER_HEAVY;
            SwordCombat.HitSpec spec = new SwordCombat.HitSpec(damage, IEDamageTypes.SWORD_MAGIC, 0.8f, 0.2f,
                    cast.def.param("poise_damage", 20f), tier, com.intelligentevolution.network.HitConfirmedPayload.THUNDER,
                    false, AbilityService.THUNDER_COLOR);
            if (SwordCombat.applyHit(player, (LivingEntity) e, spec, cast.dir) >= 0) {
                cast.firstHit = false;
                cast.dashHits++;
            }
        }
    }

    private static void discharge(ServerPlayer player, Cast cast) {
        if (cast.pathStart == null) return;
        Vec3 end = cast.pathEnd != null ? cast.pathEnd : AbilityService.swordCentre(player);
        Vec3 start = cast.pathStart;
        cast.dischargedFrom = end;
        cast.dischargedTo = start;
        ServerLevel level = player.serverLevel();
        Vec3 back = start.subtract(end);
        double len = back.length();
        VfxEvents.broadcast(level, VfxIds.THUNDER_DISCHARGE, end, len < 1.0e-4 ? cast.dir.reverse() : back.scale(1 / len), 1f, -1, player,
                0f, (float) len, 0f);
        level.playSound(null, end.x, end.y, end.z, SoundEvents.LIGHTNING_BOLT_IMPACT, SoundSource.PLAYERS, 1.2f, 1.4f);
        if (len < 0.5) return;
        OrientedBox box = AbilityGeometry.segmentBox(start, end, cast.def.param("discharge_radius", 1.5f));
        float damage = cast.def.scaled("discharge", 4f, 1f, cast.level) * AbilityService.power(player, cast.def.element());
        for (Entity e : level.getEntities(player, box.bounds(), ThunderAcceleration::targetable)) {
            if (player.isAlliedTo(e) || !box.intersects(e.getBoundingBox())) continue;
            SwordCombat.HitSpec spec = new SwordCombat.HitSpec(damage, IEDamageTypes.SWORD_MAGIC, 0.3f, 0.1f,
                    cast.def.param("discharge_poise", 6f), SwordCombat.TIER_LIGHT,
                    com.intelligentevolution.network.HitConfirmedPayload.THUNDER, false, AbilityService.THUNDER_COLOR);
            if (SwordCombat.applyHit(player, (LivingEntity) e, spec, back) >= 0) cast.dischargeHits++;
        }
    }

    private static boolean targetable(Entity e) {
        return e instanceof LivingEntity living && living.isAlive() && !living.isSpectator() && !living.isInvulnerable();
    }

    private ThunderAcceleration() {}
}
