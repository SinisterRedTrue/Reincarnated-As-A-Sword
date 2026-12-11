package com.intelligentevolution.combat;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;

/**
 * {@code /ie debug dummy}: a stationary straw dummy for testing combat. It takes hits (armour, knockback, poise and
 * stagger all apply) but heals fully after each one, so it never dies except to {@code /kill}. Not a monster, so it
 * also works on Peaceful.
 */
public class TrainingDummyEntity extends PathfinderMob {
    private float lastDamage;

    public TrainingDummyEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        setNoAi(true);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 40).add(Attributes.MOVEMENT_SPEED, 0);
    }

    @Override
    protected void actuallyHurt(DamageSource source, float amount) {
        float before = getHealth();
        super.actuallyHurt(source, amount);
        lastDamage = before - getHealth();
        if (!source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) setHealth(getMaxHealth());
    }

    /** Health the last hit took (after armour), for the action-bar readout. */
    public float lastDamage() {
        return lastDamage;
    }
}
