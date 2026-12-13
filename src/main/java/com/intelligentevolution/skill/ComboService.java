package com.intelligentevolution.skill;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.combat.IEDamageTypes;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.network.ComboStatePayload;
import com.intelligentevolution.network.HitConfirmedPayload;
import com.intelligentevolution.network.IENet;
import com.intelligentevolution.resonance.ResonanceService;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.resources.SwordResources;
import com.intelligentevolution.vfx.VfxEvents;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** Owner-scoped, server-validated combo intent. A prime spends nothing and never starts a regular skill. */
public final class ComboService {
    public static final ResourceKey<Registry<ComboDefinition>> REGISTRY =
            ResourceKey.createRegistryKey(IntelligentEvolution.id("skill_combination"));
    public static final ResourceLocation SHARED_COOLDOWN = IntelligentEvolution.id("skill_combination");
    public static final ResourceLocation TEMPEST_MOTION = IntelligentEvolution.id("infernal_tempest");
    public static final ResourceLocation SEVERANCE_MOTION = IntelligentEvolution.id("thunder_severance");
    public static final ResourceLocation PLASMA_MOTION = IntelligentEvolution.id("plasma_edge");

    public enum Result { PRIMED, COMBINED, INVALID, OTHER_PARTNER, COOLDOWN, ENERGY, BUSY, INCOMPATIBLE }

    record Prime(ResourceLocation skill, ServerPlayer actor, long time, @Nullable ServerPlayer carrier) {}
    record Active(ResourceLocation id, ComboDefinition recipe, ServerPlayer actor, long expires) {}

    public static void register(IEventBus mod) {
        mod.addListener((DataPackRegistryEvent.NewRegistry event) ->
                event.dataPackRegistry(REGISTRY, ComboDefinition.CODEC, ComboDefinition.CODEC));
    }

    public static List<Map.Entry<ResourceKey<ComboDefinition>, ComboDefinition>> recipes(RegistryAccess access) {
        return access.registry(REGISTRY).stream().flatMap(r -> r.entrySet().stream())
                .sorted(Comparator.comparing(e -> e.getKey().location())).toList();
    }

    public static long plasmaUntil(ServerPlayer sword) {
        var active = AbilityService.state(sword).plasma;
        return active == null ? 0 : active.expires();
    }

    public static Result press(ServerPlayer actor, ServerPlayer sword, ResourceLocation skill, float yaw, float pitch) {
        if (skill == null || !Float.isFinite(yaw) || !Float.isFinite(pitch) || !SwordFormService.isSword(sword)
                || !sword.isAlive() || !actor.isAlive() || actor.isSpectator() || actor.level() != sword.level()
                || ResonanceService.locked(sword) || ResonanceService.locked(actor)) return Result.INVALID;
        ServerPlayer carrier = sword.getVehicle() instanceof ServerPlayer p && ResonanceService.heldSword(p) == sword ? p : null;
        if (actor != sword && actor != carrier || sword.isPassenger() && carrier == null) return Result.INVALID;
        SwordData data = SwordFormService.data(sword);
        SkillDefinition input = IESkills.get(sword.registryAccess(), skill);
        if (input == null || input.passive() || !data.knows(skill) || !equipped(data, skill)) return Result.INVALID;
        long now = sword.level().getGameTime();
        if (data.isOnCooldown(SHARED_COOLDOWN, now) || data.isOnCooldown(skill, now)) return Result.COOLDOWN;
        var options = recipes(sword.registryAccess()).stream().filter(entry -> entry.getValue().skills().contains(skill)
                && entry.getValue().skills().stream().allMatch(id -> data.knows(id) && equipped(data, id)
                && !data.isOnCooldown(id, now) && IESkills.get(sword.registryAccess(), id) != null
                && !IESkills.get(sword.registryAccess(), id).passive())).toList();
        if (options.isEmpty()) return Result.INCOMPATIBLE;

        var state = AbilityService.state(sword);
        Prime prime = state.prime;
        if (prime != null && prime.carrier == carrier && prime.actor.isAlive() && !prime.actor.isRemoved()
                && !prime.skill.equals(skill)) {
            for (var option : options) {
                ComboDefinition recipe = option.getValue();
                if (!recipe.skills().contains(prime.skill) || now - prime.time > recipe.window()) continue;
                if (carrier != null && prime.actor == actor) return Result.OTHER_PARTNER;
                return activate(sword, carrier, option.getKey().location(), recipe, yaw, pitch, now);
            }
        }
        state.prime = new Prime(skill, actor, now, carrier);
        publish(sword, carrier, skill, options.stream().mapToInt(e -> e.getValue().window()).max().orElse(0), false);
        return Result.PRIMED;
    }

    private static boolean equipped(SwordData data, ResourceLocation id) {
        for (int i = 0; i < SwordData.EQUIP_SLOTS; i++) if (id.equals(data.equipped(i))) return true;
        return false;
    }

    private static Result activate(ServerPlayer sword, @Nullable ServerPlayer carrier, ResourceLocation id, ComboDefinition recipe,
                                   float yaw, float pitch, long now) {
        SwordData data = SwordFormService.data(sword);
        if (data.mana() < recipe.mana() || data.telekinesis() < recipe.telekinesis()) return Result.ENERGY;
        ResourceLocation motion = switch (recipe.behavior()) {
            case TEMPEST -> TEMPEST_MOTION;
            case SEVERANCE -> SEVERANCE_MOTION;
            case PLASMA -> PLASMA_MOTION;
        };
        boolean accepted = carrier == null
                ? SwordCombat.canAct(sword) && SwordCombat.startAbilityMotion(sword, motion,
                        Mth.wrapDegrees(yaw), Mth.clamp(pitch, -66f, 66f))
                : recipe.behavior() == ComboDefinition.Behavior.PLASMA || ResonanceService.startComboCut(carrier, sword, recipe.behavior());
        if (!accepted) return Result.BUSY;
        var state = AbilityService.state(sword);
        state.prime = null;
        data.trySpendMana(recipe.mana());
        data.setTelekinesis(data.telekinesis() - recipe.telekinesis());
        for (ResourceLocation component : recipe.skills()) data.startCooldown(component, now, recipe.cooldown());
        data.startCooldown(SHARED_COOLDOWN, now, recipe.cooldown());
        SwordResources.pauseManaRegen(sword);
        SwordResources.sendNow(sword);
        SwordFormService.syncData(sword);

        ServerPlayer actor = carrier == null ? sword : carrier;
        if (recipe.behavior() == ComboDefinition.Behavior.PLASMA) {
            state.plasma = new Active(id, recipe, actor, now + recipe.duration());
            VfxEvents.broadcast(sword.serverLevel(), VfxIds.PLASMA_EDGE, AbilityService.swordCentre(sword),
                    actor.getLookAngle(), 1f, recipe.color(), sword, recipe.duration(), 0, 0);
            actor.serverLevel().playSound(null, actor, net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME,
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.7f, 0.92f);
        } else {
            state.comboCast = new Active(id, recipe, actor, now + 24);
            VfxEvents.broadcast(sword.serverLevel(), VfxIds.COMBO_WINDUP, AbilityService.swordCentre(sword),
                    actor.getLookAngle(), 1f, recipe.color(), sword, recipe.behavior().ordinal(), 0, 0);
        }
        publish(sword, carrier, id, recipe.behavior() == ComboDefinition.Behavior.PLASMA ? recipe.duration() : 35, true);
        return Result.COMBINED;
    }

    static void onSwordAttack(ServerPlayer sword, ResourceLocation attack, int tick, int contact, float yaw, float pitch) {
        if (tick != contact || !TEMPEST_MOTION.equals(attack) && !SEVERANCE_MOTION.equals(attack)) return;
        release(sword, sword, AbilityService.swordCentre(sword), Vec3.directionFromRotation(pitch, yaw));
    }

    public static void release(ServerPlayer sword, ServerPlayer actor, Vec3 origin, Vec3 direction) {
        var state = AbilityService.state(sword);
        Active cast = state.comboCast;
        if (cast == null || cast.actor != actor || cast.expires <= sword.level().getGameTime()) return;
        state.comboCast = null;
        boolean storm = cast.recipe.behavior() == ComboDefinition.Behavior.SEVERANCE;
        var def = cast.recipe;
        int flags = storm ? HitConfirmedPayload.THUNDER : HitConfirmedPayload.COMBINED;
        float power = AbilityService.power(sword, "wind");
        var hit = new SwordCombat.HitSpec(def.damage() * power, IEDamageTypes.SWORD_MAGIC, storm ? 0.6f : 0.34f,
                0.04f, storm ? 5f : 2f, SwordCombat.TIER_HEAVY, flags, false, def.color());
        AbilityService.launch(sword.serverLevel(), new SlashProjectile(sword,
                storm ? SlashProjectile.Kind.SEVERANCE : SlashProjectile.Kind.TEMPEST, origin.add(direction.scale(0.45)),
                direction, storm ? 10f : -24f, storm ? 1f : 1.17f, def.speed(), def.range(), def.pierce(), hit, 1f, storm ? 0 : 4));
        actor.serverLevel().playSound(null, actor,
                storm ? net.minecraft.sounds.SoundEvents.TRIDENT_THUNDER.value() : net.minecraft.sounds.SoundEvents.BREEZE_INHALE,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.54f, storm ? 1.7f : 0.84f);
    }

    public static void onBladeHit(ServerPlayer sword, ServerPlayer actor, LivingEntity target, Vec3 direction) {
        if (!sword.hasData(com.intelligentevolution.registry.IEAttachments.ABILITY_STATE)) return;
        var state = AbilityService.state(sword);
        Active charge = state.plasma;
        if (charge == null || charge.expires <= sword.level().getGameTime()
                || actor != sword && ResonanceService.heldSword(actor) != sword) return;
        state.plasma = null;
        var def = charge.recipe;
        var at = target.getBoundingBox().getCenter();
        VfxEvents.broadcast(actor.serverLevel(), VfxIds.PLASMA_DISCHARGE, at, direction, 0.85f, def.color(), sword);
        publish(sword, actor == sword ? null : actor, charge.id, 0, false);
    }

    public static float plasmaDamage(ServerPlayer sword) {
        return plasmaUntil(sword) > sword.level().getGameTime()
                ? AbilityService.state(sword).plasma.recipe.damage() * AbilityService.power(sword, "lightning") : 0f;
    }

    private static void publish(ServerPlayer sword, @Nullable ServerPlayer carrier, ResourceLocation id, int ticks, boolean armed) {
        var state = new ComboStatePayload(id, ticks, armed);
        IENet.send(sword, state);
        if (carrier != null) IENet.send(carrier, state);
    }

    private ComboService() {}
}
