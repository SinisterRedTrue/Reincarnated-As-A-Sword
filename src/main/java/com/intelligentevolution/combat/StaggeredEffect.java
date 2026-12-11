package com.intelligentevolution.combat;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;

/**
 * A broken-poise mob: cannot walk (movement speed modifier), stops pathing, cannot deal damage or shoot
 * (see {@link Poise}), and creepers stop swelling. An effect rather than NoAI, so it can never get stuck on:
 * effects expire on their own and survive saving correctly.
 */
public class StaggeredEffect extends MobEffect {
    public StaggeredEffect() {
        super(MobEffectCategory.HARMFUL, 0xC9A04A);
    }

    @Override
    public boolean applyEffectTick(LivingEntity entity, int amplifier) {
        if (entity instanceof Mob mob) {
            mob.getNavigation().stop();
            if (mob instanceof Creeper creeper) creeper.setSwellDir(-1);
        }
        return true;
    }

    @Override
    public boolean shouldApplyEffectTickThisTick(int duration, int amplifier) {
        return true;
    }
}
