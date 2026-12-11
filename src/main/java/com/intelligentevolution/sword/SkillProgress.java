package com.intelligentevolution.sword;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** Per-skill progression held by the sword. */
public record SkillProgress(int level, int xp) {
    public static final SkillProgress NEW = new SkillProgress(1, 0);
    public static final int MAX_LEVEL = 5;

    /** Skill XP needed to go from {@code level} to the next. */
    public static int xpToNext(int level) {
        return 100 * level;
    }

    /** Adds XP, levelling up (max {@link #MAX_LEVEL}); at the cap XP stops counting. */
    public SkillProgress addXp(int amount) {
        int lv = level, x = xp + Math.max(0, amount);
        while (lv < MAX_LEVEL && x >= xpToNext(lv)) {
            x -= xpToNext(lv);
            lv++;
        }
        if (lv >= MAX_LEVEL) x = 0;
        return new SkillProgress(lv, x);
    }

    public static final Codec<SkillProgress> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("level", 1).forGetter(SkillProgress::level),
            Codec.INT.optionalFieldOf("xp", 0).forGetter(SkillProgress::xp)
    ).apply(i, SkillProgress::new));
}
