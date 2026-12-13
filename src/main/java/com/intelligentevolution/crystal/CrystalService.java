package com.intelligentevolution.crystal;

import com.intelligentevolution.network.NotifyPayload;
import com.intelligentevolution.network.HitConfirmedPayload;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.registry.IEEntities;
import com.intelligentevolution.skill.AbilityService;
import com.intelligentevolution.evolution.IEEvolution;
import com.intelligentevolution.skill.IESkills;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.vfx.VfxEvents;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.MobEffectEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;

/**
 * Server side of crystal drops, blade contact, progression and the persistent duplicate guard.
 */
public final class CrystalService {
    /** Contact, shell break, and energy travel run on one 1.2 second timeline. */
    public static final int ABSORB_TICKS = 24;
    public static final int COMMON_BREAK_TICK = 5, RARE_BREAK_TICK = 7;
    private static final java.util.Map<ServerLevel, Long> LAST_DROP_SOUND = new java.util.WeakHashMap<>();
    /** Crystals absorbed since launch (capture checks). */
    public static int absorbed;

    public static void register(IEventBus bus) {
        bus.addListener(CrystalService::onFinalizeSpawn);
        bus.addListener(CrystalService::onBabySpawn);
        bus.addListener(CrystalService::onDeath);
        bus.addListener(CrystalService::onJoin);
        bus.addListener(CrystalService::onEffectApplicable);
        bus.addListener((AddReloadListenerEvent e) -> e.addListener(new CrystalSources()));
    }

    // ------------------------------------------------------------------------------------------ farm guard tagging

    private static void onFinalizeSpawn(FinalizeSpawnEvent event) {
        if (FarmGuard.excludedSpawn(event.getSpawnType())) FarmGuard.markNoCrystal(event.getEntity());
    }

    private static void onBabySpawn(BabyEntitySpawnEvent event) {
        if (event.getChild() != null) FarmGuard.markNoCrystal(event.getChild());
    }

    /** Crystals already absorbed never come back (old chunk copies, crashes). */
    private static void onJoin(EntityJoinLevelEvent event) {
        if (event.getLevel() instanceof ServerLevel level && event.getEntity() instanceof MagicCrystalEntity crystal
                && CrystalLedger.get(level.getServer()).isConsumed(crystal.getUUID())) {
            event.setCanceled(true);
        }
    }

    // ------------------------------------------------------------------------------------------ drops

    private static void onDeath(LivingDeathEvent event) {
        LivingEntity mob = event.getEntity();
        if (mob.level().isClientSide || mob instanceof Player) return;
        if (event.getSource().getEntity() instanceof ServerPlayer killer) {
            ServerPlayer sword = SwordFormService.isSword(killer) ? killer
                    : com.intelligentevolution.resonance.ResonanceService.heldSword(killer);
            if (sword != null) drop(sword, mob);
        }
    }

    /** Drops the crystal {@code mob} gives {@code killer}, if any (farm guard applied). */
    public static @Nullable MagicCrystalEntity drop(ServerPlayer killer, LivingEntity mob) {
        if (FarmGuard.noCrystal(mob)) return null;
        ResourceLocation sourceId = CrystalSources.match(mob.getType(), CrystalSource.charged(mob));
        CrystalSource source = CrystalSources.get(sourceId);
        if (source == null) return null;
        ResourceLocation type = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType());
        float potency = FarmGuard.potency(killer, type);
        FarmGuard.recordKill(killer, type);
        if (potency < FarmGuard.MIN_POTENCY) return null;
        return spawn((ServerLevel) mob.level(), mob.position().add(0, mob.getBbHeight() * 0.5, 0), sourceId, type, source, potency,
                killer.getUUID());
    }

    public static MagicCrystalEntity spawn(ServerLevel level, Vec3 pos, ResourceLocation sourceId, ResourceLocation mobType,
                                           CrystalSource source, float potency, @Nullable UUID claimant) {
        MagicCrystalEntity crystal = new MagicCrystalEntity(IEEntities.MAGIC_CRYSTAL.get(), level);
        crystal.setPos(pos.x, pos.y, pos.z);
        crystal.setup(sourceId, mobType, source, potency, claimant);
        crystal.setDeltaMovement(level.random.nextGaussian() * 0.03, 0.18, level.random.nextGaussian() * 0.03);
        level.addFreshEntity(crystal);
        long now = level.getGameTime();
        if (now - LAST_DROP_SOUND.getOrDefault(level, now - 6) >= 6) {
            LAST_DROP_SOUND.put(level, now);
            level.playSound(null, pos.x, pos.y, pos.z, SoundEvents.AMETHYST_CLUSTER_PLACE, SoundSource.NEUTRAL, 0.8f, 1.3f);
        }
        return crystal;
    }

    // ------------------------------------------------------------------------------------------ absorption

    /** Only an active server-owned blade sweep can shatter a stone. The owner receives the progression. */
    public static boolean strike(ServerPlayer actor, ServerPlayer owner, SwordCombat.BladeSweep sweep) {
        if (!actor.isAlive() || !owner.isAlive() || !SwordFormService.isSword(owner) || actor.level() != owner.level()) return false;
        boolean hit = false;
        for (MagicCrystalEntity crystal : actor.serverLevel().getEntitiesOfClass(MagicCrystalEntity.class, sweep.bounds(),
                c -> !c.shattered() && c.mayAbsorb(owner.getUUID()))) {
            if (!sweep.touchesEdge(crystal.getBoundingBox(), SwordFormService.form(owner).stage())
                    || !actor.hasLineOfSight(crystal)) continue;
            crystal.startFracture(owner);
            hit = true;
            Vec3 centre = crystal.centre();
            actor.serverLevel().playSound(null, centre.x, centre.y, centre.z, SoundEvents.AMETHYST_BLOCK_BREAK,
                    SoundSource.PLAYERS, 0.85f, crystal.rarity() == CrystalRarity.RARE ? 0.75f : 1.24f);
            VfxEvents.broadcast(actor.serverLevel(), VfxIds.CRYSTAL_CONTACT, centre, actor.getLookAngle(), crystal.rarity().size,
                    crystal.color(), owner, crystal.rarity().ordinal(), crystal.getId(), 0f);
        }
        return hit;
    }

    /** The physical stone is already broken. Keep pending credit through logout and chunk reload. */
    static void tickFracture(MagicCrystalEntity crystal) {
        ServerLevel level = (ServerLevel) crystal.level();
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(crystal.breaker());
        if (owner == null && level.getEntity(crystal.absorber()) instanceof ServerPlayer player
                && player.getUUID().equals(crystal.breaker())) owner = player;
        if (owner == null || !owner.isAlive() || !SwordFormService.isSword(owner)) {
            crystal.trackRecipient(null);
            return;
        }
        crystal.trackRecipient(owner.level() == level ? owner : null);
        long age = level.getGameTime() - crystal.absorbStart();
        if (crystal.rarity() == CrystalRarity.RARE && age == RARE_BREAK_TICK && owner.level() == level) {
            Vec3 centre = crystal.centre();
            SwordCombat.confirmCue(owner, crystal, centre, owner.getLookAngle(), HitConfirmedPayload.CRYSTAL);
            level.playSound(null, centre.x, centre.y, centre.z, SoundEvents.AMETHYST_CLUSTER_BREAK,
                    SoundSource.PLAYERS, 0.8f, 0.82f);
        }
        if (age >= ABSORB_TICKS) complete(crystal, owner);
    }

    private static void complete(MagicCrystalEntity crystal, ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (!CrystalLedger.get(level.getServer()).consume(crystal.getUUID(), level.getGameTime())) {
            crystal.discard(); // already absorbed somewhere: never twice
            return;
        }
        crystal.discard();
        absorbed++;
        CrystalSource source = CrystalSources.get(crystal.sourceId());
        SwordData data = SwordFormService.data(player);
        boolean wasReady = IEEvolution.canEvolve(level.registryAccess(), data);
        if (crystal.mobType() != null) data.recordAbsorption(crystal.mobType());
        List<CrystalRewards.Outcome> outcomes = new java.util.ArrayList<>(source == null ? List.of()
                : CrystalRewards.apply(source, crystal.potency(), data, level.registryAccess(), level.random));
        // Absorbing can complete any evolution condition (level, a new monster type, a new skill).
        if (!wasReady && IEEvolution.canEvolve(level.registryAccess(), data)) {
            outcomes.add(new CrystalRewards.Outcome(CrystalRewards.Kind.EVOLUTION_READY, null, null, 0, data.stage() + 1));
        }
        SwordFormService.syncData(player);
        notify(player, crystal, outcomes);
        Vec3 core = AbilityService.swordCentre(player);
        VfxEvents.broadcast(level, VfxIds.CRYSTAL_ABSORBED, core, new Vec3(0, 1, 0), crystal.rarity().size, crystal.color(),
                player, 0f, 0f, 0f);
        level.playSound(null, core.x, core.y, core.z, SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 1f, 0.8f);
        level.playSound(null, core.x, core.y, core.z, SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.6f, 1.6f);
        if (outcomes.stream().anyMatch(o -> o.kind() == CrystalRewards.Kind.LEARNED || o.kind() == CrystalRewards.Kind.SWORD_LEVEL
                || o.kind() == CrystalRewards.Kind.EVOLUTION_READY)) {
            level.playSound(null, core.x, core.y, core.z, SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.2f);
        }
    }

    private static void notify(ServerPlayer player, MagicCrystalEntity crystal, List<CrystalRewards.Outcome> outcomes) {
        Component mob = crystal.mobType() == null ? Component.literal("?")
                : BuiltInRegistries.ENTITY_TYPE.get(crystal.mobType()).getDescription();
        for (CrystalRewards.Outcome o : outcomes) {
            Component msg = switch (o.kind()) {
                case EVOLUTION_XP -> Component.translatable("notify.intelligent_evolution.crystal_absorbed", mob, Math.round(o.amount()));
                case SWORD_LEVEL -> Component.translatable("notify.intelligent_evolution.sword_level", o.level(), Math.round(o.amount()));
                case EVOLUTION_READY -> Component.translatable("notify.intelligent_evolution.evolution_ready",
                        Component.translatable("stage.intelligent_evolution." + o.level()),
                        Component.keybind("key.intelligent_evolution.sword_screen"));
                case LEARNED -> Component.translatable("notify.intelligent_evolution.skill_acquired", skillName(o.skill()));
                case SKILL_XP -> Component.translatable("notify.intelligent_evolution.skill_xp", skillName(o.skill()), Math.round(o.amount()));
                case SKILL_LEVEL -> Component.translatable("notify.intelligent_evolution.skill_level", skillName(o.skill()), o.level());
                case STAT -> Component.translatable("notify.intelligent_evolution.stat_up",
                        Component.translatable("stat.intelligent_evolution." + o.stat()), String.format(java.util.Locale.ROOT, "%.2f", o.amount()));
            };
            NotifyPayload.send(player, msg);
        }
        if (outcomes.isEmpty()) NotifyPayload.send(player, Component.translatable("notify.intelligent_evolution.crystal_empty", mob));
    }

    private static Component skillName(@Nullable ResourceLocation id) {
        return id == null ? Component.literal("?") : Component.translatable("skill." + id.getNamespace() + "." + id.getPath());
    }

    // ------------------------------------------------------------------------------------------ passives

    /** Poison Resistance: poison does not take hold of a sword that learned it. */
    private static void onEffectApplicable(MobEffectEvent.Applicable event) {
        if (event.getEntity() instanceof ServerPlayer p && SwordFormService.isSword(p)
                && event.getEffectInstance().getEffect().value() == MobEffects.POISON.value()
                && SwordFormService.data(p).knows(IESkills.POISON_RESISTANCE)) {
            event.setResult(MobEffectEvent.Applicable.Result.DO_NOT_APPLY);
        }
    }

    private CrystalService() {}
}
