package com.intelligentevolution.combat;

import com.intelligentevolution.skill.AbilityService;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;
import com.intelligentevolution.vfx.VfxEvents;
import com.intelligentevolution.vfx.VfxIds;

import com.intelligentevolution.network.AttackStatePayload;
import com.intelligentevolution.network.HitConfirmedPayload;
import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.SwordStats;
import com.intelligentevolution.sword.flight.FlightGuard;
import com.intelligentevolution.sword.resources.SwordResources;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Server-side attack controller. Clients send intent ({@link #onInput}); each player tick the attack state machine
 * advances, and during an attack's hit window the blade is swept from last tick's pose to this tick's pose
 * ({@link #sweep}) and every living entity it touches is hit once per swing.
 */
public final class SwordCombat {
    /** Impact tiers (attack JSON {@code impact_tier}); a hit that breaks poise or kills is upgraded to MAJOR. */
    public static final int TIER_NONE = 0, TIER_LIGHT = 1, TIER_HEAVY = 2, TIER_MAJOR = 3;
    /** Players within this distance of a hit receive {@link HitConfirmedPayload} (impact frames need 24 + line of sight). */
    public static final double HIT_EVENT_RANGE = 64.0;

    /**
     * A move longer than this in one tick is a teleport, not a swing: the sweep starts from the new position instead
     * of cutting through everything in between. Lunges and dashes stay far below it (about 3 blocks per tick).
     */
    public static final double MAX_SWEEP_STEP = 8.0;

    /** Max blade travel between sweep samples (blocks); below the blade's half width so samples overlap. */
    private static final double SAMPLE_SPACING = 0.18;

    /** Runtime per-player state (attachment {@link IEAttachments#COMBAT}). */
    public static final class State {
        final AttackStateMachine machine = new AttackStateMachine();
        final Set<Integer> hitThisSwing = new HashSet<>();
        @Nullable Vec3 lastPos;
        int hitsLanded;
        int hitsByAny;
        /** {@code /ie anim play}: the running motion is a preview (no hits, no ability hooks); loops if {@link #loopId} is set. */
        boolean preview;
        @Nullable ResourceLocation loopId;

        /** Hits from any source (melee, projectiles, abilities), for tests and the capture script. */
        public int hitsByAny() {
            return hitsByAny;
        }

        public AttackStateMachine machine() {
            return machine;
        }

        /** Total successful hits (for tests and the capture script). */
        public int hitsLanded() {
            return hitsLanded;
        }
    }

    public static State state(ServerPlayer player) {
        return player.getData(IEAttachments.COMBAT);
    }

    /** Attack input from the client. */
    public static void onInput(ServerPlayer player, AttackKind kind, float yaw, float pitch) {
        if (!SwordFormService.isSword(player) || !player.isAlive() || player.isSpectator()) return;
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) return;
        state(player).machine.queue(kind, Mth.wrapDegrees(yaw), Mth.clamp(pitch, -90f, 90f));
    }

    /** One server tick (driven by SwordServerTick, after the flight guard). */
    public static void tick(ServerPlayer player) {
        if (!player.hasData(IEAttachments.COMBAT)) {
            if (!SwordFormService.isSword(player)) return;
        }
        State s = state(player);
        AttackStateMachine m = s.machine;
        if (!SwordFormService.isSword(player) || !player.isAlive() || player.isSpectator()) {
            if (m.active()) broadcast(player, null, 0, 0);
            m.cancel();
            s.lastPos = null;
            return;
        }

        if (s.loopId != null && !m.active()) startPreview(player, s.loopId, true);
        Vec3 prevPos = s.lastPos != null && s.lastPos.distanceToSqr(player.position()) < MAX_SWEEP_STEP * MAX_SWEEP_STEP
                ? s.lastPos : player.position();
        s.lastPos = player.position();
        AttackStateMachine.Started started = m.tick(rules(player));
        if (started != null) {
            s.preview = false; // a real attack replaces any preview
            s.loopId = null;
            s.hitThisSwing.clear();
            onStarted(player, started);
            return; // tick 0: the blade has not moved yet
        }
        AttackDefinition def = m.current();
        if (def == null) return;
        int t = m.tickInAttack();
        if (t == def.phases().anticipation() + def.phases().windup()) {
            player.serverLevel().playSound(player, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP,
                    SoundSource.PLAYERS, 0.8f, 1.1f + player.getRandom().nextFloat() * 0.2f);
        }
        if (s.preview) return;
        if (def.inHitWindow(t)) {
            for (LivingEntity target : sweep(player, def, t - 1, t, prevPos, player.position(), m.yaw(), m.pitch(), s.hitThisSwing)) {
                s.hitThisSwing.add(target.getId());
                if (hit(player, target, def, m.yaw(), m.pitch())) s.hitsLanded++;
            }
        }
        AbilityService.onAttackTick(player, m.currentId(), def, t, m.yaw(), m.pitch());
    }

    /**
     * Starts a sword motion for an ability now (server authoritative; the owner's client adopts it from the broadcast).
     * Returns false if the attack id does not exist.
     */
    public static boolean startAbilityMotion(ServerPlayer player, ResourceLocation attackId, float yaw, float pitch) {
        AttackDefinition def = IEAttacks.get(player.level().registryAccess(), attackId);
        if (def == null) return false;
        State s = state(player);
        s.machine.startNow(attackId, def, yaw, pitch);
        s.hitThisSwing.clear();
        s.lastPos = player.position();
        onStarted(player, new AttackStateMachine.Started(attackId, def, yaw, pitch));
        return true;
    }

    /**
     * {@code /ie anim play}: plays any sword motion as a preview (no damage, no ability effects), optionally looping
     * until {@link #stopPreview}. Returns false for an unknown attack id.
     */
    public static boolean startPreview(ServerPlayer player, ResourceLocation attackId, boolean loop) {
        if (!SwordFormService.isSword(player)) return false;
        if (!startAbilityMotion(player, attackId, player.getYRot(), player.getXRot())) return false;
        State s = state(player);
        s.preview = true;
        s.loopId = loop ? attackId : null;
        return true;
    }

    public static void stopPreview(ServerPlayer player) {
        State s = state(player);
        s.loopId = null;
        if (s.preview) interrupt(player);
    }

    /** Stops the running attack now (teleport, dimension change, logout, preview stop) and tells the clients. */
    public static void interrupt(ServerPlayer player) {
        if (!player.hasData(IEAttachments.COMBAT)) return;
        State s = state(player);
        if (s.machine.active()) broadcast(player, null, 0, 0);
        s.machine.cancel();
        s.lastPos = null;
        s.preview = false;
        s.loopId = null;
    }

    /** True if no attack runs or the running one has reached its cancel point (abilities may interrupt it). */
    public static boolean canAct(ServerPlayer player) {
        AttackStateMachine m = state(player).machine;
        return !m.active() || m.tickInAttack() >= m.current().cancelAfter();
    }

    /** True while a dash attack is moving the player (resources skip the boost drain, the guard allows the speed). */
    public static boolean isDashing(ServerPlayer player) {
        return player.hasData(IEAttachments.COMBAT) && state(player).machine.dashSpeed() > 0f
                || player.getData(IEAttachments.FLIGHT_GUARD).dashing();
    }

    static AttackStateMachine.Rules rules(ServerPlayer player) {
        return new AttackStateMachine.Rules() {
            @Override
            public @Nullable AttackDefinition get(ResourceLocation id) {
                return IEAttacks.get(player.level().registryAccess(), id);
            }

            @Override
            public boolean canStart(ResourceLocation id, AttackDefinition def) {
                return SwordFormService.data(player).telekinesis() >= def.telekinesisCost();
            }
        };
    }

    private static void onStarted(ServerPlayer player, AttackStateMachine.Started started) {
        AttackDefinition def = started.def();
        if (def.telekinesisCost() > 0) {
            SwordData data = SwordFormService.data(player);
            data.setTelekinesis(data.telekinesis() - def.telekinesisCost());
            SwordResources.sendNow(player);
        }
        if (def.dash().isPresent()) {
            FlightGuard.State guard = player.getData(IEAttachments.FLIGHT_GUARD);
            guard.startBoostGrace();
            guard.allowDash(def.dash().get().speedPerTick(), def.dash().get().end() + FlightGuard.DASH_SLACK_TICKS);
        }
        broadcast(player, started.id(), started.yaw(), started.pitch());
    }

    /** Sends the attack state to the attacker and to players close enough to see it. Empty id = stopped. */
    private static void broadcast(ServerPlayer player, @Nullable ResourceLocation id, float yaw, float pitch) {
        AttackStatePayload payload = new AttackStatePayload(player.getId(), Optional.ofNullable(id), yaw, pitch);
        ServerLevel level = player.serverLevel();
        com.intelligentevolution.network.IENet.sendNear(level, player.position(), com.intelligentevolution.network.IENet.viewRange(level),
                payload, player);
    }

    /**
     * Living entities touched by the blade moving from attack tick {@code t0} to {@code t1} while the player moved from
     * {@code pos0} to {@code pos1}. Samples the swept volume densely enough that the sampled boxes overlap.
     */
    public static List<LivingEntity> sweep(Player attacker, AttackDefinition def, float t0, float t1, Vec3 pos0, Vec3 pos1,
                                           float yaw, float pitch, Set<Integer> exclude) {
        OrientedBox a = BladePose.of(def, t0, yaw, pitch).hitbox(pos0);
        OrientedBox b = BladePose.of(def, t1, yaw, pitch).hitbox(pos1);
        double travel = Math.max(a.centre().distanceTo(b.centre()),
                tip(a).distanceTo(tip(b)));
        int samples = Mth.clamp((int) Math.ceil(travel / SAMPLE_SPACING), 1, 24);
        List<OrientedBox> boxes = new ArrayList<>(samples + 1);
        AABB broad = a.bounds().minmax(b.bounds());
        for (int i = 0; i <= samples; i++) {
            float u = i / (float) samples;
            OrientedBox box = BladePose.of(def, Mth.lerp(u, t0, t1), yaw, pitch).hitbox(pos0.lerp(pos1, u));
            boxes.add(box);
            broad = broad.minmax(box.bounds());
        }
        List<LivingEntity> out = new ArrayList<>();
        for (Entity e : attacker.level().getEntities(attacker, broad.inflate(0.5), SwordCombat::targetable)) {
            if (exclude.contains(e.getId()) || attacker.isAlliedTo(e)) continue;
            AABB bb = e.getBoundingBox();
            for (OrientedBox box : boxes) {
                if (box.intersects(bb)) {
                    out.add((LivingEntity) e);
                    break;
                }
            }
        }
        return out;
    }

    private static Vec3 tip(OrientedBox box) {
        return box.centre().subtract(box.axisZ().scale(box.halfZ()));
    }

    private static boolean targetable(Entity e) {
        return e instanceof LivingEntity living && living.isAlive() && !living.isSpectator() && !living.isInvulnerable()
                && !(e instanceof ArmorStand stand && stand.isMarker());
    }

    /**
     * One hit's numbers. {@code critOnMajor}: a hit that turns out major (poise break or kill) is also a crit (Flame
     * Blade: fire impact frame). {@code sparkColor} -1 = the spark's own colour.
     */
    public record HitSpec(float damage, ResourceKey<DamageType> type, float knockback, float lift, float poiseDamage,
                          int baseTier, int flags, boolean critOnMajor, int sparkColor) {}

    /** Applies one sword strike (melee). Returns true if damage was dealt. */
    static boolean hit(ServerPlayer attacker, LivingEntity target, AttackDefinition def, float yaw, float pitch) {
        SwordStats stats = SwordFormService.data(attacker).stats();
        float damage = def.damage() * stats.attackPower() / SwordStats.DEFAULT.attackPower();
        boolean flame = AbilityService.flameActive(attacker);
        if (flame) damage += AbilityService.flameBonus(attacker);
        HitSpec spec = new HitSpec(damage, IEDamageTypes.SWORD_SLASH, def.knockback(), def.lift(), def.poiseDamage(),
                def.impactTier(), 0, flame, flame ? AbilityService.FIRE_COLOR : -1);
        int tier = applyHit(attacker, target, spec, Vec3.directionFromRotation(pitch, yaw));
        if (tier < 0) return false;
        if (flame) AbilityService.onFlameStrike(attacker, target);
        return true;
    }

    /**
     * Damages {@code target} for {@code attacker} and sends the hit feedback (sound, {@link HitConfirmedPayload},
     * spark). {@code fallbackDir} is used when the target sits on the attacker. Returns the feedback tier, or -1 if
     * no damage was dealt.
     */
    public static int applyHit(ServerPlayer attacker, LivingEntity target, HitSpec spec, Vec3 fallbackDir) {
        if (target instanceof Player victim && !attacker.canHarmPlayer(victim)) return -1;
        // Sword hits bypass vanilla's 10-tick invulnerability: each swing hits each target once anyway, and two
        // players hitting the same mob in the same tick must both land.
        target.invulnerableTime = 0;
        if (!target.hurt(IEDamageTypes.source(spec.type(), attacker), spec.damage())) return -1;

        Vec3 dir = target.position().subtract(attacker.position());
        if (dir.horizontalDistanceSqr() < 1.0e-4) dir = fallbackDir;
        Vec3 flat = new Vec3(dir.x, 0, dir.z);
        flat = flat.lengthSqr() < 1.0e-8 ? new Vec3(0, 0, 1) : flat.normalize();
        target.knockback(spec.knockback(), -flat.x, -flat.z);
        if (spec.lift() > 0) target.setDeltaMovement(target.getDeltaMovement().add(0, spec.lift(), 0));
        boolean staggered = Poise.damage(target, spec.poiseDamage(), flat);

        ServerLevel level = attacker.serverLevel();
        boolean killed = target.isDeadOrDying();
        int tier = effectiveTier(spec.baseTier(), staggered, killed);
        playImpactSound(level, target, tier, attacker.getRandom().nextFloat());
        // Hit spark where the blade meets the target: the side of its box facing the attacker, at chest height.
        Vec3 sparkAt = target.getBoundingBox().getCenter().subtract(flat.scale(target.getBbWidth() * 0.5));
        int flags = spec.flags() | (staggered ? HitConfirmedPayload.STAGGER : 0) | (killed ? HitConfirmedPayload.KILL : 0);
        if (spec.critOnMajor() && tier >= TIER_MAJOR) flags |= HitConfirmedPayload.CRIT;
        broadcastHit(level, new HitConfirmedPayload(attacker.getId(), target.getId(), tier, sparkAt, flat, flags), attacker, target);
        VfxEvents.broadcast(level, VfxIds.IMPACT_SPARK, sparkAt, flat, 0.8f + 0.2f * tier, spec.sparkColor(), attacker);
        attacker.getData(IEAttachments.COMBAT).hitsByAny++;

        if (target instanceof TrainingDummyEntity dummy) {
            attacker.displayClientMessage(Component.literal(String.format(java.util.Locale.ROOT,
                    "Training Dummy  -%.1f  poise %.0f/%.0f%s", dummy.lastDamage(), Poise.current(target), Poise.max(target),
                    staggered ? "  STAGGERED" : "")), true);
        }
        return tier;
    }

    /** Tier used for feedback: the attack's own, upgraded to MAJOR when the hit breaks poise or kills. */
    public static int effectiveTier(int base, boolean staggered, boolean killed) {
        return staggered || killed ? Math.max(base, TIER_MAJOR) : Mth.clamp(base, TIER_NONE, TIER_MAJOR);
    }

    /** Vanilla sounds layered by tier: every hit cracks, heavy adds weight, major adds a low boom. */
    private static void playImpactSound(ServerLevel level, LivingEntity target, int tier, float rnd) {
        double x = target.getX(), y = target.getY(), z = target.getZ();
        level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0f, 0.9f + rnd * 0.2f);
        if (tier >= TIER_HEAVY) {
            level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.9f, 0.75f + rnd * 0.1f);
        }
        if (tier >= TIER_MAJOR) {
            level.playSound(null, x, y, z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.35f, 1.7f);
            level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0f, 0.6f);
        }
    }

    /** Sends the hit to players near it (and always to the two involved), so feedback appears only on real hits. */
    private static void broadcastHit(ServerLevel level, HitConfirmedPayload payload, ServerPlayer attacker, LivingEntity target) {
        com.intelligentevolution.network.IENet.sendNear(level, payload.pos(),
                Math.min(HIT_EVENT_RANGE, com.intelligentevolution.network.IENet.viewRange(level)), payload,
                attacker, target instanceof ServerPlayer victim ? victim : null);
    }

    private SwordCombat() {}
}
