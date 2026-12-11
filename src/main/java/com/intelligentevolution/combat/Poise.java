package com.intelligentevolution.combat;

import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.registry.IEEffects;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/**
 * Minimal poise: every non-player living entity has a poise pool (8 + 0.6 × max health, doubled for bosses).
 * Sword hits drain it; at 0 the target is staggered (extra knockback + {@link StaggeredEffect} for
 * {@link #STAGGER_TICKS}) and the pool refills. Untouched for {@link #RESET_AFTER} ticks, the pool refills.
 */
public final class Poise {
    public static final int STAGGER_TICKS = 30;
    public static final int RESET_AFTER = 60;
    public static final double STAGGER_KNOCKBACK = 0.6;

    /** Runtime attachment state (not saved). */
    public static final class State {
        float value = Float.NaN;
        long lastHit;
    }

    public static void register(IEventBus bus) {
        bus.addListener(Poise::onIncomingDamage);
        bus.addListener(Poise::onJoinLevel);
    }

    public static float max(LivingEntity entity) {
        float base = 8f + entity.getMaxHealth() * 0.6f;
        return entity.getType().is(Tags.EntityTypes.BOSSES) ? base * 2f : base;
    }

    public static float current(LivingEntity entity) {
        State s = entity.getData(IEAttachments.POISE);
        return Float.isNaN(s.value) ? max(entity) : s.value;
    }

    /** Applies poise damage. Returns true if this hit broke the target's poise (it is now staggered). */
    public static boolean damage(LivingEntity target, float amount, Vec3 direction) {
        if (target instanceof Player || amount <= 0) return false;
        State s = target.getData(IEAttachments.POISE);
        long now = target.level().getGameTime();
        if (Float.isNaN(s.value) || now - s.lastHit > RESET_AFTER) s.value = max(target);
        s.lastHit = now;
        s.value -= amount;
        if (s.value > 0) return false;
        s.value = max(target);
        target.addEffect(new MobEffectInstance(IEEffects.STAGGERED, STAGGER_TICKS, 0, false, false, false));
        Vec3 flat = new Vec3(direction.x, 0, direction.z);
        if (flat.lengthSqr() > 1.0e-6) {
            flat = flat.normalize();
            target.knockback(STAGGER_KNOCKBACK, -flat.x, -flat.z);
        }
        return true;
    }

    public static boolean isStaggered(Entity entity) {
        return entity instanceof LivingEntity living && living.hasEffect(IEEffects.STAGGERED);
    }

    /** A staggered mob cannot deal damage (melee, explosions it causes, thorns...). */
    private static void onIncomingDamage(LivingIncomingDamageEvent event) {
        if (isStaggered(event.getSource().getEntity()) && event.getSource().getDirectEntity() == event.getSource().getEntity()) {
            event.setCanceled(true);
        }
    }

    /** ...and cannot shoot. */
    private static void onJoinLevel(EntityJoinLevelEvent event) {
        if (!event.getLevel().isClientSide() && event.getEntity() instanceof Projectile p && isStaggered(p.getOwner())
                && p.tickCount == 0 && !event.loadedFromDisk()) {
            event.setCanceled(true);
        }
    }

    private Poise() {}
}
