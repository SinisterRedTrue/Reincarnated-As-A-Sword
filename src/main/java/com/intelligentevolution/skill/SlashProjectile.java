package com.intelligentevolution.skill;

import com.intelligentevolution.combat.IEDamageTypes;
import com.intelligentevolution.combat.OrientedBox;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.vfx.VfxEvents;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A flying crescent (Air Slash, Flame Blade's heavy-attack crescent). Simulated on the server only; clients get one
 * launch event with the same start, direction, distance and speed and draw it travelling in step, so no entity is
 * needed. The distance to terrain is fixed at launch (a ray along the centre line), so both sides stop at the same
 * place. Hits test {@link AbilityGeometry#crescentBoxes} against living entities each tick.
 */
public final class SlashProjectile {
    public enum Kind { WIND, FIRE, RESONANT, TEMPEST, SEVERANCE }

    final ServerPlayer owner;
    final Kind kind;
    final Vec3 origin, dir;
    final float roll, scale, speed;
    final double maxDistance;
    final @Nullable Vec3 terrainHit;
    final SwordCombat.HitSpec spec;
    final float critMultiplier;
    final int burnSeconds;
    int pierceLeft;
    double travelled;
    final Set<Integer> hit = new HashSet<>();
    /** Ids of entities hit, in order (tests). */
    public final java.util.List<Integer> hitOrder = new java.util.ArrayList<>();

    SlashProjectile(ServerPlayer owner, Kind kind, Vec3 origin, Vec3 dir, float roll, float scale, float speed, double range,
                    int pierce, SwordCombat.HitSpec spec, float critMultiplier, int burnSeconds) {
        this.owner = owner;
        this.kind = kind;
        this.origin = origin;
        this.dir = dir.normalize();
        this.roll = roll;
        this.scale = scale;
        this.speed = speed;
        this.spec = spec;
        this.critMultiplier = critMultiplier;
        this.burnSeconds = burnSeconds;
        this.pierceLeft = pierce;
        BlockHitResult block = owner.level().clip(new ClipContext(origin, origin.add(this.dir.scale(range)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, owner));
        if (block.getType() == HitResult.Type.BLOCK) {
            this.maxDistance = block.getLocation().distanceTo(origin);
            this.terrainHit = block.getLocation();
        } else {
            this.maxDistance = range;
            this.terrainHit = null;
        }
    }

    /** Tells nearby clients to draw it. */
    void announce(ServerLevel level) {
        var visual = switch (kind) {
            case WIND -> VfxIds.AIR_SLASH;
            case FIRE -> VfxIds.FLAME_CRESCENT;
            case RESONANT -> VfxIds.RESONANCE_COUNTER;
            case TEMPEST -> VfxIds.INFERNAL_TEMPEST;
            case SEVERANCE -> VfxIds.THUNDER_SEVERANCE;
        };
        VfxEvents.broadcast(level, visual, origin, dir, scale, -1, owner,
                roll, (float) maxDistance, speed);
    }

    public ServerPlayer owner() {
        return owner;
    }

    public Kind kind() {
        return kind;
    }

    public double maxDistance() {
        return maxDistance;
    }

    public Vec3 apex() {
        return origin.add(dir.scale(travelled));
    }

    /** One server tick. Returns false when finished (terrain, range or pierce used up). */
    boolean tick(ServerLevel level) {
        if (owner.isRemoved() || owner.level() != level) return false;
        double step = Math.min(speed, maxDistance - travelled);
        travelled += step;
        Vec3 apex = apex();
        float spin = kind == Kind.TEMPEST ? roll + (float) (travelled / speed) * 11f : roll;
        float size = kind == Kind.TEMPEST ? scale * (1f + 0.36f * (float) (travelled / Math.max(0.01, maxDistance))) : scale;
        List<OrientedBox> boxes = AbilityGeometry.crescentBoxes(apex, dir, spin, size, step);
        AABB broad = boxes.get(0).bounds();
        for (OrientedBox b : boxes) broad = broad.minmax(b.bounds());
        for (Entity e : level.getEntities(owner, broad.inflate(0.25), SlashProjectile::targetable)) {
            if (pierceLeft <= 0) break;
            if (hit.contains(e.getId()) || owner.isAlliedTo(e) || com.intelligentevolution.resonance.ResonanceService.bonded(owner, e)) continue;
            for (OrientedBox box : boxes) {
                if (box.intersects(e.getBoundingBox())) {
                    strike(level, (LivingEntity) e);
                    break;
                }
            }
        }
        if (pierceLeft <= 0) return false;
        if (travelled >= maxDistance - 1.0e-6) {
            if (terrainHit != null) {
                VfxEvents.broadcast(level, kind == Kind.FIRE ? VfxIds.FLAME_BURST : VfxIds.AIR_SLASH_HIT, terrainHit, dir,
                        kind == Kind.FIRE ? 0.6f : 1f, -1, owner, 1f, 0f, 0f);
            }
            return false;
        }
        return true;
    }

    private void strike(ServerLevel level, LivingEntity target) {
        hit.add(target.getId());
        boolean crit = com.intelligentevolution.combat.Poise.isStaggered(target) && kind == Kind.WIND;
        SwordCombat.HitSpec s = crit
                ? new SwordCombat.HitSpec(spec.damage() * critMultiplier, spec.type(), spec.knockback(), spec.lift(),
                        spec.poiseDamage(), SwordCombat.TIER_MAJOR, spec.flags(), spec.critOnMajor(), spec.sparkColor())
                : spec;
        int tier = SwordCombat.applyHit(owner, target, s, dir);
        if (tier < 0) return;
        hitOrder.add(target.getId());
        pierceLeft--;
        if (burnSeconds > 0) target.igniteForSeconds(burnSeconds);
        Vec3 at = target.getBoundingBox().getCenter();
        if (kind == Kind.TEMPEST || kind == Kind.SEVERANCE) {
            VfxEvents.broadcast(level, kind == Kind.TEMPEST ? VfxIds.TEMPEST_CONTACT : VfxIds.SEVERANCE_CONTACT,
                    at, dir, 0.85f, spec.sparkColor(), owner);
            return;
        }
        if (kind == Kind.RESONANT)
            VfxEvents.broadcast(level, VfxIds.RESONANCE_CLASH, at, dir, 1f, 0x60D7FF, owner);
        VfxEvents.broadcast(level, kind == Kind.FIRE ? VfxIds.FLAME_BURST : VfxIds.AIR_SLASH_HIT, at, dir,
                kind == Kind.FIRE ? 0.45f : 0.6f, -1, owner, 0f, 0f, 0f);
    }

    private static boolean targetable(Entity e) {
        return e instanceof LivingEntity living && living.isAlive() && !living.isSpectator() && !living.isInvulnerable()
                && !(e instanceof ArmorStand stand && stand.isMarker());
    }

    static SwordCombat.HitSpec spec(float damage, float knockback, float poise, int sparkColor, boolean fire) {
        return new SwordCombat.HitSpec(damage, IEDamageTypes.SWORD_MAGIC, knockback, 0.05f, poise, SwordCombat.TIER_LIGHT,
                0, fire, sparkColor);
    }
}
