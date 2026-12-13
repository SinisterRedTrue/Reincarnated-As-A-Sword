package com.intelligentevolution.sword;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Private, persistent progression of one intelligent sword. Synced only to its owner.
 * <p>
 * Mutable by design (it changes every tick while mana regenerates). Mutate on the server, then call
 * {@link SwordFormService#sync} so the owner's client receives the new state.
 */
public final class SwordData {
    /** Bump when the saved layout changes in a way that needs migration. */
    public static final int SCHEMA_VERSION = 2;
    public static final int EQUIP_SLOTS = 3;

    private int schemaVersion;
    private int level;
    private int evolutionXp;
    private SwordStats stats;
    private float mana;
    private float telekinesis;
    private final Map<ResourceLocation, SkillProgress> learnedSkills;
    private final List<String> equipped; // EQUIP_SLOTS entries, "" = empty
    private final Map<ResourceLocation, Long> cooldownsUntil; // skill -> game time when usable again
    private final Map<ResourceLocation, Integer> absorbedCounts; // entity type -> crystals absorbed
    private int stage;           // evolution stage, 1 = Awakened Blade (mirrored publicly in SwordForm)
    private int growthPoints;    // unspent skill tree points
    private final java.util.Set<ResourceLocation> unlockedNodes; // purchased passive skill tree nodes
    private final java.util.Set<ResourceLocation> seenNodes;     // nodes the owner has viewed while active (for "new")

    public static final Codec<SwordData> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("schema_version", SCHEMA_VERSION).forGetter(d -> d.schemaVersion),
            Codec.INT.optionalFieldOf("level", 1).forGetter(d -> d.level),
            Codec.INT.optionalFieldOf("evolution_xp", 0).forGetter(d -> d.evolutionXp),
            SwordStats.CODEC.optionalFieldOf("stats", SwordStats.DEFAULT).forGetter(d -> d.stats),
            Codec.FLOAT.optionalFieldOf("mana", SwordStats.DEFAULT.maxMana()).forGetter(d -> d.mana),
            Codec.FLOAT.optionalFieldOf("telekinesis", SwordStats.DEFAULT.maxTelekinesis()).forGetter(d -> d.telekinesis),
            Codec.unboundedMap(ResourceLocation.CODEC, SkillProgress.CODEC).optionalFieldOf("skills", Map.of()).forGetter(d -> d.learnedSkills),
            Codec.STRING.listOf().optionalFieldOf("equipped", List.of()).forGetter(d -> d.equipped),
            Codec.unboundedMap(ResourceLocation.CODEC, Codec.LONG).optionalFieldOf("cooldowns", Map.of()).forGetter(d -> d.cooldownsUntil),
            Codec.unboundedMap(ResourceLocation.CODEC, Codec.INT).optionalFieldOf("absorbed", Map.of()).forGetter(d -> d.absorbedCounts),
            Codec.INT.optionalFieldOf("stage", 1).forGetter(d -> d.stage),
            Codec.INT.optionalFieldOf("growth_points", 0).forGetter(d -> d.growthPoints),
            ResourceLocation.CODEC.listOf().optionalFieldOf("nodes", List.of()).forGetter(d -> List.copyOf(d.unlockedNodes)),
            ResourceLocation.CODEC.listOf().optionalFieldOf("seen", List.of()).forGetter(d -> List.copyOf(d.seenNodes))
    ).apply(i, SwordData::new));

    /** Owner-only network form. NBT-backed for now; switch to a hand-written codec if packet size matters (P11). */
    public static final StreamCodec<RegistryFriendlyByteBuf, SwordData> STREAM_CODEC =
            ByteBufCodecs.fromCodecWithRegistries(CODEC);

    public SwordData() {
        this(SCHEMA_VERSION, 1, 0, SwordStats.DEFAULT, SwordStats.DEFAULT.maxMana(), SwordStats.DEFAULT.maxTelekinesis(),
                Map.of(), List.of(), Map.of(), Map.of(), 1, 0, List.of(), List.of());
    }

    public SwordData copy() {
        return new SwordData(schemaVersion, level, evolutionXp, stats, mana, telekinesis, learnedSkills,
                equipped, cooldownsUntil, absorbedCounts, stage, growthPoints, List.copyOf(unlockedNodes), List.copyOf(seenNodes));
    }

    private SwordData(int schemaVersion, int level, int evolutionXp, SwordStats stats, float mana, float telekinesis,
                      Map<ResourceLocation, SkillProgress> skills, List<String> equipped,
                      Map<ResourceLocation, Long> cooldowns, Map<ResourceLocation, Integer> absorbed,
                      int stage, int growthPoints, List<ResourceLocation> nodes, List<ResourceLocation> seen) {
        this.schemaVersion = schemaVersion;
        this.level = Math.max(1, level);
        this.evolutionXp = Math.max(0, evolutionXp);
        this.stats = stats;
        this.learnedSkills = new LinkedHashMap<>(skills);
        this.equipped = new ArrayList<>(equipped);
        while (this.equipped.size() < EQUIP_SLOTS) this.equipped.add("");
        while (this.equipped.size() > EQUIP_SLOTS) this.equipped.removeLast();
        this.cooldownsUntil = new HashMap<>(cooldowns);
        this.absorbedCounts = new HashMap<>(absorbed);
        this.stage = Math.max(1, stage);
        this.growthPoints = Math.max(0, growthPoints);
        this.unlockedNodes = new java.util.LinkedHashSet<>(nodes);
        this.seenNodes = new java.util.LinkedHashSet<>(seen);
        this.mana = Mth.clamp(mana, 0, stats.maxMana());
        this.telekinesis = Mth.clamp(telekinesis, 0, stats.maxTelekinesis());
        migrate();
    }

    private void migrate() {
        // v1 -> v2: levels gained before the skill tree existed are paid out as growth points.
        if (schemaVersion < 2) growthPoints += level - 1;
        this.schemaVersion = SCHEMA_VERSION;
    }

    // ------------------------------------------------------------------ level / xp

    public int level() { return level; }
    public void setLevel(int level) { this.level = Math.max(1, level); }
    public int evolutionXp() { return evolutionXp; }
    public void addEvolutionXp(int amount) { this.evolutionXp = Math.max(0, this.evolutionXp + amount); }

    /** Highest sword level of Stage I. Each stage's cap comes from its {@code evolution_stage} file. */
    public static final int MAX_LEVEL = 10;

    /** Code fallback for a stage's level cap when no stage file is loaded: 10 per stage. */
    public static int defaultMaxLevel(int stage) { return MAX_LEVEL * Math.max(1, stage); }

    /** Evolution XP needed to go from {@code level} to the next (XP is progress within the current level). */
    public static int xpToNextLevel(int level) { return 100 * level; }

    /** {@link #gainEvolutionXp(int, int)} with the code-default cap of the current stage. */
    public int gainEvolutionXp(int amount) {
        return gainEvolutionXp(amount, defaultMaxLevel(stage));
    }

    /**
     * Adds evolution XP and levels up while it is enough, up to {@code maxLevel}. Each level gained grants one growth
     * point. At the cap XP keeps filling up to one level's worth (so the bar reads full), then stops. Returns the
     * number of levels gained.
     */
    public int gainEvolutionXp(int amount, int maxLevel) {
        int before = level;
        evolutionXp = Math.max(0, evolutionXp + amount);
        while (level < maxLevel && evolutionXp >= xpToNextLevel(level)) {
            evolutionXp -= xpToNextLevel(level);
            level++;
        }
        if (level >= maxLevel) evolutionXp = Math.min(evolutionXp, xpToNextLevel(level));
        growthPoints += level - before;
        return level - before;
    }

    // ------------------------------------------------------------------ evolution / skill tree

    public int stage() { return stage; }
    /** Sets the stage only; {@code EvolutionService.evolve} also applies bonuses and the public form. */
    public void setStage(int stage) { this.stage = Math.max(1, stage); }

    public int growthPoints() { return growthPoints; }
    public void setGrowthPoints(int points) { this.growthPoints = Math.max(0, points); }

    /** Spends points if there are enough. Returns false and changes nothing otherwise. */
    public boolean trySpendPoints(int cost) {
        if (cost > growthPoints) return false;
        growthPoints -= cost;
        return true;
    }

    public boolean hasNode(ResourceLocation node) { return unlockedNodes.contains(node); }
    public void addNode(ResourceLocation node) { unlockedNodes.add(node); }
    public void removeNode(ResourceLocation node) { unlockedNodes.remove(node); seenNodes.remove(node); }
    public java.util.Set<ResourceLocation> unlockedNodes() { return Collections.unmodifiableSet(unlockedNodes); }

    public boolean hasSeen(ResourceLocation node) { return seenNodes.contains(node); }
    public void markSeen(java.util.Collection<ResourceLocation> nodes) { seenNodes.addAll(nodes); }

    /** Number of different monster types the sword has absorbed crystals from. */
    public int distinctAbsorbed() { return absorbedCounts.size(); }

    // ------------------------------------------------------------------ stats / resources

    public SwordStats stats() { return stats; }

    public void setStats(SwordStats stats) {
        this.stats = stats;
        this.mana = Math.min(mana, stats.maxMana());
        this.telekinesis = Math.min(telekinesis, stats.maxTelekinesis());
    }

    public float mana() { return mana; }
    public void setMana(float value) { this.mana = Mth.clamp(value, 0, stats.maxMana()); }

    /** Spends mana if there is enough. Returns false and changes nothing otherwise. */
    public boolean trySpendMana(float amount) {
        if (amount > mana) return false;
        mana -= amount;
        return true;
    }

    public float telekinesis() { return telekinesis; }
    public void setTelekinesis(float value) { this.telekinesis = Mth.clamp(value, 0, stats.maxTelekinesis()); }

    public void refill() {
        mana = stats.maxMana();
        telekinesis = stats.maxTelekinesis();
    }

    // ------------------------------------------------------------------ skills

    public Map<ResourceLocation, SkillProgress> learnedSkills() { return Collections.unmodifiableMap(learnedSkills); }
    public boolean knows(ResourceLocation skill) { return learnedSkills.containsKey(skill); }
    public @Nullable SkillProgress progress(ResourceLocation skill) { return learnedSkills.get(skill); }

    /** Learns a skill at level 1 (no-op if already known) and auto-equips it into the first free slot. */
    public boolean learn(ResourceLocation skill) {
        return learn(skill, true);
    }

    /** Learns {@code skill}; if {@code equip}, also puts it in the first free slot. False if it was already known. */
    public boolean learn(ResourceLocation skill, boolean equip) {
        if (learnedSkills.containsKey(skill)) return false;
        learnedSkills.put(skill, SkillProgress.NEW);
        int free = equipped.indexOf("");
        if (equip && free >= 0) equipped.set(free, skill.toString());
        return true;
    }

    public void setSkillProgress(ResourceLocation skill, SkillProgress progress) { learnedSkills.put(skill, progress); }

    public void forget(ResourceLocation skill) {
        learnedSkills.remove(skill);
        cooldownsUntil.remove(skill);
        for (int i = 0; i < equipped.size(); i++) if (equipped.get(i).equals(skill.toString())) equipped.set(i, "");
    }

    public @Nullable ResourceLocation equipped(int slot) {
        String id = equipped.get(slot);
        return id.isEmpty() ? null : ResourceLocation.tryParse(id);
    }

    public void equip(int slot, @Nullable ResourceLocation skill) {
        equipped.set(slot, skill == null ? "" : skill.toString());
    }

    // ------------------------------------------------------------------ cooldowns

    public boolean isOnCooldown(ResourceLocation skill, long gameTime) { return cooldownsUntil.getOrDefault(skill, 0L) > gameTime; }
    public long cooldownRemaining(ResourceLocation skill, long gameTime) { return Math.max(0, cooldownsUntil.getOrDefault(skill, 0L) - gameTime); }
    public void startCooldown(ResourceLocation skill, long gameTime, int ticks) { cooldownsUntil.put(skill, gameTime + ticks); }
    public void clearCooldowns() { cooldownsUntil.clear(); }

    // ------------------------------------------------------------------ crystals

    public int absorbedCount(ResourceLocation entityType) { return absorbedCounts.getOrDefault(entityType, 0); }
    public void recordAbsorption(ResourceLocation entityType) { absorbedCounts.merge(entityType, 1, Integer::sum); }
    public Map<ResourceLocation, Integer> absorbedCounts() { return Collections.unmodifiableMap(absorbedCounts); }
}
