package com.intelligentevolution.skill;

import com.intelligentevolution.combat.AttackDefinition;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.sword.SkillProgress;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.SwordStats;
import com.intelligentevolution.sword.resources.SwordResources;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Server side of the three prototype abilities. The client only sends "use slot N" ({@code UseAbilityPayload}); this
 * class validates (sword form, learned, cooldown, mana, not mid-swing), runs the ability, then charges mana, starts
 * the cooldown and syncs. Everything that hurts is decided here; clients only draw.
 * <p>
 * Ability timing hangs off the sword motion each one plays (attack registry): {@link #onAttackTick} is called by
 * {@link SwordCombat} every tick of a running attack.
 */
public final class AbilityService {
    public static final int FIRE_COLOR = 0xFF7A1F, WIND_COLOR = 0xD8F4FF, THUNDER_COLOR = 0x9CC8FF;

    public enum Result {
        OK, NOT_SWORD, EMPTY_SLOT, UNKNOWN, NOT_LEARNED, COOLDOWN, MANA, BUSY, BLOCKED, PROTECTED, UNLOADED, PASSIVE;

        public String key() {
            return "ability.intelligent_evolution.fail." + name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Runtime per-player ability state (attachment {@code ability_state}; not saved). */
    public static final class State {
        int airSlashCount;
        @Nullable AirSlash.Pending airSlash;
        @Nullable ThunderAcceleration.Cast thunder;
        final List<FlameBlade.Segment> fireTrail = new ArrayList<>();
        long flameUntil;
        int flameLevel;
        int casts;
        @Nullable ComboService.Prime prime;
        @Nullable ComboService.Active comboCast;
        @Nullable ComboService.Active plasma;

        /** Total successful casts (tests). */
        public int casts() {
            return casts;
        }

        public @Nullable ThunderAcceleration.Cast thunder() {
            return thunder;
        }

        /** Game time at which Flame Blade ends (0 = off). */
        public long flameUntil() {
            return flameUntil;
        }

        public int fireTrailSize() {
            return fireTrail.size();
        }
    }

    private static final Map<ServerLevel, List<SlashProjectile>> PROJECTILES = new WeakHashMap<>();

    public static void register(IEventBus bus) {
        bus.addListener(AbilityService::onLevelTick);
    }

    public static State state(ServerPlayer player) {
        return player.getData(IEAttachments.ABILITY_STATE);
    }

    // ------------------------------------------------------------------ casting

    /** "Use slot {@code slot}" (0-based) from the client. Failure reasons go to the action bar. */
    public static Result use(ServerPlayer player, int slot, float yaw, float pitch) {
        if (slot < 0 || slot >= SwordData.EQUIP_SLOTS || !Float.isFinite(yaw) || !Float.isFinite(pitch)) return Result.UNKNOWN;
        ResourceLocation skill = SwordFormService.data(player).equipped(slot);
        Result r = skill == null ? Result.EMPTY_SLOT : cast(player, skill, yaw, pitch, false);
        if (r != Result.OK && r != Result.NOT_SWORD) {
            player.displayClientMessage(Component.translatable(r.key()), true);
        }
        return r;
    }

    public static void useCombo(ServerPlayer player, int slot, float yaw, float pitch) {
        if (slot < 0 || slot >= SwordData.EQUIP_SLOTS) return;
        showComboResult(player, ComboService.press(player, player, SwordFormService.data(player).equipped(slot), yaw, pitch));
    }

    public static void showComboResult(ServerPlayer actor, ComboService.Result result) {
        if (result != ComboService.Result.PRIMED && result != ComboService.Result.COMBINED) {
            actor.displayClientMessage(Component.translatable("ability.intelligent_evolution.combo."
                    + result.name().toLowerCase(java.util.Locale.ROOT)), true);
        }
    }

    /** Casts {@code skill}. {@code free}: ignore learned/cooldown/mana (dev command). */
    public static Result cast(ServerPlayer player, ResourceLocation skill, float yaw, float pitch, boolean free) {
        if (!SwordFormService.isSword(player) || !player.isAlive() || player.isSpectator()) return Result.NOT_SWORD;
        if (com.intelligentevolution.resonance.ResonanceService.locked(player)) return Result.BUSY;
        SkillDefinition def = IESkills.get(player.level().registryAccess(), skill);
        if (def == null) return Result.UNKNOWN;
        if (def.passive()) return Result.PASSIVE;
        SwordData data = SwordFormService.data(player);
        SkillProgress progress = data.progress(skill);
        if (progress == null && !free) return Result.NOT_LEARNED;
        int level = progress == null ? 1 : progress.level();
        long now = player.level().getGameTime();
        if (!free && data.isOnCooldown(skill, now)) return Result.COOLDOWN;
        if (!free && data.mana() < def.manaCost()) return Result.MANA;
        yaw = net.minecraft.util.Mth.wrapDegrees(yaw);
        pitch = net.minecraft.util.Mth.clamp(pitch, -90f, 90f);

        Result r;
        if (skill.equals(IESkills.AIR_SLASH)) r = AirSlash.cast(player, def, level, yaw, pitch);
        else if (skill.equals(IESkills.FLAME_BLADE)) r = FlameBlade.cast(player, def, level);
        else if (skill.equals(IESkills.THUNDER_ACCELERATION)) {
            r = ThunderAcceleration.cast(player, def, level, yaw, pitch);
            if (r == Result.OK) com.intelligentevolution.resonance.ResonanceService.releaseSword(player);
        }
        else r = Result.UNKNOWN;
        if (r != Result.OK) return r;

        if (!free) {
            data.trySpendMana(def.manaCost());
            data.startCooldown(skill, now, def.cooldownTicks());
        }
        SwordResources.pauseManaRegen(player);
        SwordResources.sendNow(player);
        SwordFormService.syncData(player);
        state(player).casts++;
        return Result.OK;
    }

    /** Elemental affinity × magic power relative to the default sword, for damage scaling. */
    static float power(ServerPlayer player, String element) {
        SwordStats stats = SwordFormService.data(player).stats();
        return stats.affinity(element) * stats.magicPower() / SwordStats.DEFAULT.magicPower()
                * com.intelligentevolution.resonance.ResonanceService.magic(player);
    }

    // ------------------------------------------------------------------ ticking

    /** Called by SwordCombat on every tick of a running attack (after its own hit tests). */
    public static void onAttackTick(ServerPlayer player, @Nullable ResourceLocation attackId, AttackDefinition def, int t,
                                    float yaw, float pitch) {
        if (!player.hasData(IEAttachments.ABILITY_STATE)) return;
        State s = state(player);
        AirSlash.onAttackTick(player, s, attackId, def, t);
        FlameBlade.onAttackTick(player, s, attackId, def, t, yaw, pitch);
        ComboService.onSwordAttack(player, attackId, t, def.phases().hitStart() + 1, yaw, pitch);
    }

    /** Per-player tick, after combat (driven by SwordServerTick). */
    public static void tick(ServerPlayer player) {
        if (!player.hasData(IEAttachments.ABILITY_STATE)) return;
        State s = state(player);
        if (!SwordFormService.isSword(player) || !player.isAlive()) {
            s.airSlash = null;
            s.thunder = null;
            s.fireTrail.clear();
            s.prime = null;
            s.comboCast = null;
            s.plasma = null;
            if (s.flameUntil != 0) FlameBlade.end(player, s);
            return;
        }
        ThunderAcceleration.tick(player, s);
        FlameBlade.tick(player, s);
        long now = player.level().getGameTime();
        if (s.prime != null && now - s.prime.time() > 30) s.prime = null;
        if (s.comboCast != null && now >= s.comboCast.expires()) s.comboCast = null;
        if (s.plasma != null && now >= s.plasma.expires()) s.plasma = null;
    }

    /**
     * Drops everything position-bound that is in flight for this player: a Thunder Acceleration cast (no discharge),
     * a pending Air Slash and the burning trail. Flame Blade itself is a buff and keeps running. Called on
     * teleports, dimension changes and logout ({@code SwordInterrupts}).
     */
    public static void interrupt(ServerPlayer player) {
        if (!player.hasData(IEAttachments.ABILITY_STATE)) return;
        State s = state(player);
        s.thunder = null;
        s.airSlash = null;
        s.fireTrail.clear();
        s.comboCast = null;
        s.prime = null;
    }

    static void launch(ServerLevel level, SlashProjectile projectile) {
        PROJECTILES.computeIfAbsent(level, l -> new ArrayList<>()).add(projectile);
        projectile.announce(level);
    }

    public static void launchResonantCounter(ServerPlayer player, Vec3 origin, Vec3 dir, float damage) {
        var spec = new SwordCombat.HitSpec(damage, com.intelligentevolution.combat.IEDamageTypes.SWORD_MAGIC,
                0.6f, 0.08f, 3f, SwordCombat.TIER_MAJOR, com.intelligentevolution.network.HitConfirmedPayload.RESONANT,
                false, 0x60D7FF);
        launch(player.serverLevel(), new SlashProjectile(player, SlashProjectile.Kind.RESONANT, origin, dir,
                14f, 1.1f, 1.15f, 10.0, 1, spec, 1f, 0));
    }

    private static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level) tickProjectiles(level);
    }

    /** Advances every projectile in {@code level} one tick (the level tick does this; public for GameTests). */
    public static void tickProjectiles(ServerLevel level) {
        List<SlashProjectile> list = PROJECTILES.get(level);
        if (list == null || list.isEmpty()) return;
        Iterator<SlashProjectile> it = list.iterator();
        while (it.hasNext()) {
            if (!it.next().tick(level)) it.remove();
        }
    }

    /** Live projectiles in a level (tests). */
    public static List<SlashProjectile> projectiles(ServerLevel level) {
        return PROJECTILES.getOrDefault(level, List.of());
    }

    // ------------------------------------------------------------------ Flame Blade hooks for melee

    public static boolean flameActive(ServerPlayer player) {
        return player.hasData(IEAttachments.ABILITY_STATE) && state(player).flameUntil > player.level().getGameTime();
    }

    /** Extra fire damage per strike while Flame Blade burns. */
    public static float flameBonus(ServerPlayer player) {
        return FlameBlade.bonus(player, state(player));
    }

    public static void onFlameStrike(ServerPlayer player, LivingEntity target) {
        FlameBlade.onStrike(player, target);
    }

    public static Vec3 swordCentre(ServerPlayer player) {
        Vec3 held = com.intelligentevolution.resonance.ResonanceService.heldCentre(player);
        if (held != null) return held;
        return player.position().add(0, com.intelligentevolution.sword.SwordFormRules.HEIGHT * 0.5, 0);
    }

    private AbilityService() {}
}
