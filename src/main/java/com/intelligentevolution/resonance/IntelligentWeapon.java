package com.intelligentevolution.resonance;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.network.LaunchImpulsePayload;
import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.skill.AbilityService;
import com.intelligentevolution.skill.IESkills;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.flight.FlightGuard;
import com.intelligentevolution.sword.resources.SwordResources;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Voluntary abilities whose authority and resource pools belong to the Sword in an existing bond. */
final class IntelligentWeapon {
    static final int LAUNCH_WINDOW = 36;
    private static final ResourceLocation WARD_COOLDOWN = IntelligentEvolution.id("resonance_ward");
    private static final ResourceLocation LAUNCH_COOLDOWN = IntelligentEvolution.id("resonance_launch");
    private static final float ASSIST_COST = 16f, WARD_COST = 18f, LAUNCH_COST = 24f;
    private static final int WARD_TICKS = 16, WARD_COOLDOWN_TICKS = 140, LAUNCH_COOLDOWN_TICKS = 80;
    private static final double LAUNCH_SPEED = 1.08;

    private final ResourceLocation[] grants = new ResourceLocation[SwordData.EQUIP_SLOTS];
    long wardUntil, launchUntil;
    private float wardHp;
    int launchToken;
    private Vec3 launchDirection = Vec3.ZERO;

    void clearHeld() {
        java.util.Arrays.fill(grants, null);
        wardUntil = launchUntil = 0;
        wardHp = 0;
    }

    private @Nullable ResourceLocation grant(SwordData data, int slot) {
        ResourceLocation skill = grants[slot];
        return skill != null && skill.equals(data.equipped(slot)) && data.knows(skill) ? skill : null;
    }

    boolean toggle(ResonanceService.Bond bond, int slot) {
        var sword = bond.sword;
        SwordData data = SwordFormService.data(sword);
        if (grants[slot] != null) {
            grants[slot] = null;
            ResonanceService.message(sword, "Shared slot " + (slot + 1) + " revoked.");
            return true;
        }
        ResourceLocation skill = data.equipped(slot);
        if ((!IESkills.AIR_SLASH.equals(skill) && !IESkills.FLAME_BLADE.equals(skill)) || !data.knows(skill)) {
            ResonanceService.message(sword, "Equip a learned Air Slash or Flame Blade in that slot.");
            return false;
        }
        grants[slot] = skill;
        sword.displayClientMessage(Component.translatable("skill." + skill.getNamespace() + "." + skill.getPath())
                .append(" shared in slot " + (slot + 1) + "."), true);
        return true;
    }

    List<ResonanceStatus.Shared> shared(ResonanceService.Bond bond, long now) {
        if (!bond.held()) return List.of();
        SwordData data = SwordFormService.data(bond.sword);
        List<ResonanceStatus.Shared> entries = new ArrayList<>(3);
        for (int i = 0; i < grants.length; i++) {
            ResourceLocation skill = grant(data, i);
            if (skill != null) {
                int seconds = (int) Math.min(Integer.MAX_VALUE, Math.ceil(data.cooldownRemaining(skill, now) / 20d));
                entries.add(new ResonanceStatus.Shared(i, skill, seconds));
            } else {
                grants[i] = null;
            }
        }
        return List.copyOf(entries);
    }

    void cast(ResonanceService.Bond bond, int slot, boolean combo) {
        ResourceLocation skill = grant(SwordFormService.data(bond.sword), slot);
        if (skill == null) return;
        if (combo) {
            AbilityService.showComboResult(bond.wielder, com.intelligentevolution.skill.ComboService.press(bond.wielder,
                    bond.sword, skill, bond.wielder.getYRot(), bond.wielder.getXRot()));
            return;
        }
        AbilityService.Result result = AbilityService.cast(bond.sword, skill, bond.wielder.getYRot(), bond.wielder.getXRot(), false);
        if (result != AbilityService.Result.OK)
            bond.wielder.displayClientMessage(Component.translatable(result.key()), true);
    }

    static void assist(ResonanceService.Bond bond, int token) {
        var carrier = ResonanceService.state(bond.wielder);
        long age = ResonanceService.time(bond.wielder) - carrier.rushStart;
        if (carrier.rushStart < 0 || !carrier.rushHeld || carrier.rushBoost || carrier.rushToken != token
                || age < 0 || age >= ResonanceService.RUSH_CONTACT || ResonanceService.locked(bond.wielder)) return;
        if (!spendTelekinesis(bond.sword, ASSIST_COST)) return;
        carrier.rushBoost = true;
        ResonanceService.effect(bond.wielder, VfxIds.RESONANCE_REINFORCE, AbilityService.swordCentre(bond.sword),
                ResonanceService.facing(bond.wielder), ResonanceService.GOLD);
        bond.wielder.serverLevel().playSound(null, bond.wielder, SoundEvents.BREEZE_INHALE, SoundSource.PLAYERS, 0.65f, 1.55f);
    }

    void ward(ResonanceService.Bond bond, long now) {
        SwordData data = SwordFormService.data(bond.sword);
        if (data.isOnCooldown(WARD_COOLDOWN, now) || !data.trySpendMana(WARD_COST)) return;
        data.startCooldown(WARD_COOLDOWN, now, WARD_COOLDOWN_TICKS);
        SwordResources.pauseManaRegen(bond.sword);
        SwordResources.sendNow(bond.sword);
        wardUntil = now + WARD_TICKS;
        wardHp = 5f;
        ResonanceService.effect(bond.wielder, VfxIds.RESONANCE_WARD, bond.wielder.position().add(0, 0.85, 0),
                ResonanceService.facing(bond.wielder), ResonanceService.CYAN);
        bond.wielder.serverLevel().playSound(null, bond.wielder, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.75f, 1.28f);
    }

    void intercept(ResonanceService.Bond bond, LivingIncomingDamageEvent event, long now) {
        if (!bond.held() || wardUntil <= now || wardHp <= 0) return;
        float blocked = Math.min(wardHp, event.getAmount());
        wardHp -= blocked;
        if (wardHp <= 0.001f) wardUntil = 0;
        if (blocked >= event.getAmount()) event.setCanceled(true);
        else event.setAmount(event.getAmount() - blocked);
        ResonanceService.effect(bond.wielder, VfxIds.RESONANCE_PULSE, bond.wielder.getBoundingBox().getCenter(),
                ResonanceService.facing(bond.wielder), ResonanceService.CYAN);
    }

    void requestLaunch(ResonanceService.Bond bond, long now) {
        if (launchUntil > now || SwordFormService.data(bond.sword).isOnCooldown(LAUNCH_COOLDOWN, now)) return;
        launchDirection = Vec3.directionFromRotation(Mth.clamp(bond.wielder.getXRot(), -35, 25), bond.wielder.getYRot());
        launchToken = ResonanceService.token();
        launchUntil = now + LAUNCH_WINDOW;
        ResonanceService.send(bond.sword);
    }

    void acceptLaunch(ResonanceService.Bond bond, long now, int token) {
        if (launchUntil <= now || launchToken != token || ResonanceService.locked(bond.wielder)) return;
        ServerPlayer sword = bond.sword;
        SwordData data = SwordFormService.data(sword);
        if (data.isOnCooldown(LAUNCH_COOLDOWN, now) || !spendTelekinesis(sword, LAUNCH_COST)) return;
        data.startCooldown(LAUNCH_COOLDOWN, now, LAUNCH_COOLDOWN_TICKS);
        Vec3 impulse = launchDirection.scale(LAUNCH_SPEED);
        ResonanceService.releaseSword(sword);
        ResonanceService.state(sword).launchedUntil = now + 23;
        sword.getData(IEAttachments.FLIGHT_GUARD).allowDash(LAUNCH_SPEED, 32 + FlightGuard.DASH_SLACK_TICKS);
        sword.setDeltaMovement(impulse);
        sword.hurtMarked = true;
        if (sword.connection != null && sword.connection.hasChannel(LaunchImpulsePayload.TYPE))
            PacketDistributor.sendToPlayer(sword, new LaunchImpulsePayload(impulse));
        ResonanceService.effect(sword, VfxIds.RESONANCE_REINFORCE, sword.position().add(0, 0.35, 0),
                launchDirection, ResonanceService.CYAN);
        sword.serverLevel().playSound(null, sword, SoundEvents.BREEZE_SHOOT, SoundSource.PLAYERS, 0.9f, 0.85f);
    }

    private static boolean spendTelekinesis(ServerPlayer player, float amount) {
        SwordData data = SwordFormService.data(player);
        if (data.telekinesis() < amount) {
            ResonanceService.message(player, "Telekinesis too low.");
            return false;
        }
        data.setTelekinesis(data.telekinesis() - amount);
        SwordResources.sendNow(player);
        return true;
    }
}
