package com.intelligentevolution.resonance;

import com.intelligentevolution.combat.AttackDefinition;
import com.intelligentevolution.combat.BladePose;
import com.intelligentevolution.combat.IEAttacks;
import com.intelligentevolution.combat.OrientedBox;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import static com.intelligentevolution.config.IEConfig.RESONANCE;

public final class BladeClash {
    private final ServerPlayer first, second;
    final int id = ResonanceService.token();
    final int duration = RESONANCE.clashTicks.get();
    private final long deadline;
    private final int firstGrace, secondGrace;
    private @Nullable ResonanceInput.Action firstChoice, secondChoice;
    private boolean firstSupport, secondSupport;

    private BladeClash(ServerPlayer first, ServerPlayer second) {
        this.first = first;
        this.second = second;
        deadline = ResonanceService.time(first) + duration;
        firstGrace = grace(first);
        secondGrace = grace(second);
    }

    private static int grace(ServerPlayer p) {
        return p.connection == null ? 0 : Mth.clamp((p.connection.latency() + 99) / 100, 0, RESONANCE.latencyTicks.get());
    }

    public static boolean tryContact(ServerPlayer p) {
        if (!eligible(p)) return false;
        OrientedBox own = blade(p, 0);
        if (own == null) return false;
        for (ServerPlayer other : p.serverLevel().players()) {
            if (other == p || other.distanceToSqr(p) > 36 || !eligible(other)
                    || ResonanceService.bonded(p, other) || !p.canHarmPlayer(other) || !other.canHarmPlayer(p)
                    || !p.hasLineOfSight(other)) continue;
            OrientedBox theirs = blade(other, 0);
            if (theirs == null) continue;
            if (own.intersects(theirs) || touchesAt(p, other, -0.5f) || touchesAt(p, other, -1)) {
                if (start(p, other, own.centre().lerp(theirs.centre(), 0.5))) return true;
            }
        }
        return false;
    }

    private static boolean touchesAt(ServerPlayer a, ServerPlayer b, float offset) {
        OrientedBox one = blade(a, offset), two = blade(b, offset);
        return one != null && two != null && one.intersects(two);
    }

    private static boolean eligible(ServerPlayer p) {
        if (!ResonanceService.valid(p) || p.isPassenger() || ResonanceService.locked(p)) return false;
        if (!p.hasData(IEAttachments.RESONANCE) && !SwordFormService.isSword(p)) return false;
        return ResonanceService.state(p).clashReady <= ResonanceService.time(p);
    }

    static @Nullable OrientedBox blade(ServerPlayer p, float offset) {
        if (SwordFormService.isSword(p)) {
            if (!p.hasData(IEAttachments.COMBAT)) return null;
            var m = SwordCombat.state(p).machine();
            AttackDefinition def = m.current();
            if (def == null || !def.inHitWindow(m.tickInAttack())) return null;
            if (!IEAttacks.THRUST.equals(m.currentId()) && !IEAttacks.LUNGE.equals(m.currentId())
                    && !IEAttacks.SLASH_OVERHEAD.equals(m.currentId())) return null;
            var pose = BladePose.of(def, Math.max(0, m.tickInAttack() + offset), m.yaw(), m.pitch());
            return pose.hitbox(p.position());
        }
        if (!p.hasData(IEAttachments.RESONANCE)) return null;
        var s = ResonanceService.state(p);
        long age = ResonanceService.time(p) - s.rushStart;
        if (s.rushStart < 0 || age < ResonanceService.RUSH_CONTACT || age > ResonanceService.RUSH_END
                || !ResonanceService.hasBlade(p)) return null;
        if (s.rushHeld) return ResonanceService.heldBlade(p, s, age + offset);
        float swing = Mth.clamp((age + offset - ResonanceService.RUSH_CONTACT + 1) / 4f, 0, 1);
        Vec3 forward = Vec3.directionFromRotation(0, s.rushYaw);
        Vec3 side = new Vec3(forward.z, 0, -forward.x);
        Vec3 dir = Vec3.directionFromRotation(0, s.rushYaw + Mth.lerp(swing, -55f, 55f));
        Vec3 hand = p.position().add(0, p.getEyeHeight() * 0.66, 0).add(forward.scale(0.47)).add(side.scale(0.3));
        return new OrientedBox(hand.add(dir.scale(0.93)), new Vec3(dir.z, 0, -dir.x),
                new Vec3(0, 1, 0), dir, 0.24, 0.28, 1.02);
    }

    private static boolean start(ServerPlayer p, ServerPlayer other, Vec3 point) {
        if (!eligible(p) || !eligible(other)) return false;
        BladeClash clash = new BladeClash(p, other);
        ResonanceService.state(p).clash = clash;
        ResonanceService.state(other).clash = clash;
        for (ServerPlayer member : new ServerPlayer[]{p, other}) {
            if (SwordFormService.isSword(member)) SwordCombat.cancelAttack(member);
            ResonanceService.stopRush(member);
            ResonanceService.send(member);
        }
        ResonanceService.effect(p, VfxIds.RESONANCE_CLASH, point, ResonanceService.facing(p), ResonanceService.GOLD);
        SwordCombat.confirmCue(p, other, point, ResonanceService.facing(p), com.intelligentevolution.network.HitConfirmedPayload.CLASH);
        return true;
    }

    int remaining(long now) { return (int) Math.max(0, deadline - now); }

    void choose(ServerPlayer p, ResonanceInput.Action choice, int token) {
        if (id != token || !ResonanceService.valid(p)) return;
        long now = ResonanceService.time(p);
        if (p == first && firstChoice == null && now < deadline + firstGrace) firstChoice = choice;
        if (p == second && secondChoice == null && now < deadline + secondGrace) secondChoice = choice;
    }

    boolean canReinforce(ServerPlayer p) {
        return ResonanceService.time(p) < deadline && (p == first ? !firstSupport : p == second && !secondSupport);
    }

    void reinforce(ServerPlayer p, int token) {
        if (id != token || !canReinforce(p)) return;
        if (p == first) firstSupport = true;
        if (p == second) secondSupport = true;
    }

    void tick(ServerPlayer p) {
        if (p != first) return;
        long now = ResonanceService.time(p);
        if (!ResonanceService.valid(first) || !ResonanceService.valid(second) || first.level() != second.level()
                || first.distanceToSqr(second) > 36 || !first.canHarmPlayer(second) || !second.canHarmPlayer(first)) {
            cancel();
            return;
        }
        if (firstChoice != null && secondChoice != null && now >= deadline
                || now >= deadline + Math.max(firstGrace, secondGrace)) {
            int result = outcome(firstChoice, secondChoice);
            cancel();
            if (result > 0) deflect(first, second, firstSupport, secondSupport);
            if (result < 0) deflect(second, first, secondSupport, firstSupport);
            if (result == 0) {
                ResonanceService.message(first, "Blades deflected");
                ResonanceService.message(second, "Blades deflected");
            }
        }
    }

    public static int outcome(@Nullable ResonanceInput.Action a, @Nullable ResonanceInput.Action b) {
        if (a == b) return 0;
        if (a == null) return -1;
        if (b == null) return 1;
        return switch (a) {
            case FORCE -> b == ResonanceInput.Action.FEINT ? 1 : -1;
            case DUEL_COUNTER -> b == ResonanceInput.Action.FORCE ? 1 : -1;
            case FEINT -> b == ResonanceInput.Action.DUEL_COUNTER ? 1 : -1;
            default -> 0;
        };
    }

    private static void deflect(ServerPlayer winner, ServerPlayer loser, boolean support, boolean brace) {
        var s = ResonanceService.state(loser);
        s.staggerUntil = ResonanceService.time(loser) + RESONANCE.staggerTicks.get();
        Vec3 away = loser.position().subtract(winner.position()).multiply(1, 0, 1).normalize();
        double strength = RESONANCE.clashPush.get() * (1 + (support ? 0.15 : 0) - (brace ? 0.2 : 0));
        loser.knockback(strength, -away.x, -away.z);
        loser.hurtMarked = true;
        ResonanceService.message(winner, "Clash won · counterattack opening");
        ResonanceService.message(loser, "Blade deflected");
    }

    void cancel() {
        for (ServerPlayer p : new ServerPlayer[]{first, second}) {
            var s = ResonanceService.state(p);
            if (s.clash != this) continue;
            s.clash = null;
            s.clashReady = ResonanceService.time(p) + RESONANCE.clashCooldown.get();
            if (ResonanceService.valid(p)) ResonanceService.send(p);
        }
    }
}
