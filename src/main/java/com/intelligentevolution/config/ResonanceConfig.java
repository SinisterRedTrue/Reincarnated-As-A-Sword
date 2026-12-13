package com.intelligentevolution.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class ResonanceConfig {
    public final ModConfigSpec.IntValue stepCost, parryCost, rushCost, parryTicks, dodgeTicks, stepRecovery,
            parryRecovery, parrySuccessRecovery, rushRecovery, releaseGrace,
            counterTicks, counterCost, overdriveTicks, clashTicks, latencyTicks, clashCooldown, staggerTicks,
            infusionGain, assistGain, followupGain, counterGain, confirmTicks;
    public final ModConfigSpec.DoubleValue staminaRegen, stepSpeed, rushSpeed, rushDamage, counterDamage,
            bondRange, gripRange, recallRange, supportRange, syncRegen, recoveryScale, driveMovement,
            driveDamage, driveRecovery, infusionCost, infusionDamage, clashPush;

    ResonanceConfig(ModConfigSpec.Builder b) {
        b.push("resonance");
        stepCost = b.defineInRange("stepCost", 24, 1, 100);
        parryCost = b.defineInRange("parryCost", 18, 1, 100);
        rushCost = b.defineInRange("rushCost", 28, 1, 100);
        parryTicks = b.defineInRange("parryTicks", 4, 1, 12);
        dodgeTicks = b.defineInRange("dodgeTicks", 3, 1, 8);
        stepRecovery = b.defineInRange("stepRecovery", 12, 8, 60);
        parryRecovery = b.defineInRange("parryRecovery", 14, 8, 60);
        parrySuccessRecovery = b.defineInRange("parrySuccessRecovery", 3, 1, 14);
        rushRecovery = b.defineInRange("rushRecovery", 19, 13, 60);
        releaseGrace = b.defineInRange("releaseGrace", 30, 10, 100);
        counterTicks = b.defineInRange("counterTicks", 14, 4, 40);
        counterCost = b.defineInRange("counterMana", 12, 0, 100);
        overdriveTicks = b.defineInRange("overdriveTicks", 200, 20, 600);
        clashTicks = b.defineInRange("clashTicks", 9, 7, 10);
        latencyTicks = b.defineInRange("clashLatencyGraceTicks", 2, 0, 4);
        clashCooldown = b.defineInRange("clashCooldown", 45, 20, 200);
        staggerTicks = b.defineInRange("clashStaggerTicks", 7, 0, 15);
        confirmTicks = b.defineInRange("confirmTicks", 100, 25, 300);
        infusionGain = b.defineInRange("infusionGain", 12, 1, 100);
        assistGain = b.defineInRange("assistGain", 5, 1, 100);
        followupGain = b.defineInRange("followupGain", 12, 1, 100);
        counterGain = b.defineInRange("counterGain", 22, 1, 100);
        staminaRegen = b.defineInRange("staminaPerTick", 1.15, 0.1, 10.0);
        stepSpeed = b.defineInRange("stepSpeed", 0.86, 0.1, 1.5);
        rushSpeed = b.defineInRange("rushSpeed", 0.68, 0.1, 1.5);
        rushDamage = b.defineInRange("rushDamage", 6.0, 0.5, 45.0);
        counterDamage = b.defineInRange("counterDamage", 10.0, 0.5, 50.0);
        bondRange = b.defineInRange("bondRange", 8.0, 2.0, 32.0);
        gripRange = b.defineInRange("gripRange", 3.5, 1.0, 8.0);
        recallRange = b.defineInRange("recallRange", 18.0, 3.0, 32.0);
        supportRange = b.defineInRange("supportRange", 14.0, 3.0, 32.0);
        syncRegen = b.defineInRange("syncRegen", 1.3, 1.0, 2.0);
        recoveryScale = b.defineInRange("syncRecovery", 0.85, 0.65, 1.0);
        driveMovement = b.defineInRange("overdriveMovement", 1.16, 1.0, 1.4);
        driveDamage = b.defineInRange("overdriveInfusion", 1.35, 1.0, 2.0);
        driveRecovery = b.defineInRange("overdriveRecovery", 0.75, 0.65, 1.0);
        infusionCost = b.defineInRange("infusionMana", 8.0, 0.0, 100.0);
        infusionDamage = b.defineInRange("infusionDamage", 2.5, 0.0, 20.0);
        clashPush = b.defineInRange("clashPush", 0.62, 0.0, 1.25);
        b.pop();
    }
}
