package com.intelligentevolution.crystal;

import com.intelligentevolution.skill.IESkills;
import com.intelligentevolution.skill.SkillDefinition;
import com.intelligentevolution.sword.SkillProgress;
import com.intelligentevolution.sword.SwordData;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Applies a crystal's rewards to the sword's data. Pure apart from the random source, so rolls are testable. */
public final class CrystalRewards {

    public enum Kind { EVOLUTION_XP, SWORD_LEVEL, LEARNED, SKILL_XP, SKILL_LEVEL, STAT, EVOLUTION_READY }

    /** One thing the crystal gave (for notifications): skill or stat name, amount, new level where relevant. */
    public record Outcome(Kind kind, @Nullable ResourceLocation skill, @Nullable String stat, float amount, int level) {}

    /**
     * Rolls and applies {@code source} at {@code potency} (0..1) to {@code data}. Passive skills are learned without
     * taking a slot; others go to the first free slot. Returns what happened, in order.
     */
    public static List<Outcome> apply(CrystalSource source, float potency, SwordData data, @Nullable RegistryAccess access,
                                      RandomSource random) {
        List<Outcome> out = new ArrayList<>();
        for (CrystalSource.Roll roll : source.rolls()) {
            if (roll.skill().isPresent()) {
                ResourceLocation skill = roll.skill().get();
                SkillProgress progress = data.progress(skill);
                if (progress != null) {
                    int xp = Math.round(roll.skillXp() * potency);
                    if (xp <= 0) continue;
                    SkillProgress next = progress.addXp(xp);
                    data.setSkillProgress(skill, next);
                    out.add(new Outcome(Kind.SKILL_XP, skill, null, xp, next.level()));
                    if (next.level() > progress.level()) out.add(new Outcome(Kind.SKILL_LEVEL, skill, null, 0, next.level()));
                } else if (random.nextFloat() < roll.chance() * potency) {
                    SkillDefinition def = access == null ? null : IESkills.get(access, skill);
                    data.learn(skill, def == null || !def.passive());
                    out.add(new Outcome(Kind.LEARNED, skill, null, 0, 1));
                }
            } else if (roll.stat().isPresent()) {
                if (random.nextFloat() >= roll.chance()) continue;
                float amount = roll.amount() * potency;
                if (amount == 0f) continue;
                data.setStats(data.stats().plus(roll.stat().get(), amount));
                out.add(new Outcome(Kind.STAT, null, roll.stat().get(), amount, 0));
            }
        }
        int xp = Math.round(source.evolutionXp() * potency);
        if (xp > 0) {
            int before = data.level();
            int gained = data.gainEvolutionXp(xp, com.intelligentevolution.evolution.IEEvolution.maxLevel(access, data.stage()));
            out.add(new Outcome(Kind.EVOLUTION_XP, null, null, xp, data.level()));
            if (gained > 0) out.add(new Outcome(Kind.SWORD_LEVEL, null, null, gained, before + gained));
        }
        return out;
    }

    private CrystalRewards() {}
}
