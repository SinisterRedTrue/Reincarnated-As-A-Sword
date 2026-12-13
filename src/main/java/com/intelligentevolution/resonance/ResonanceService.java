package com.intelligentevolution.resonance;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.combat.IEDamageTypes;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.combat.BladePose;
import com.intelligentevolution.combat.OrientedBox;
import com.intelligentevolution.crystal.CrystalService;
import com.intelligentevolution.network.HitConfirmedPayload;
import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.skill.AbilityService;
import com.intelligentevolution.skill.IESkills;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.resources.SwordResources;
import com.intelligentevolution.vfx.VfxEvents;
import com.intelligentevolution.vfx.VfxIds;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import java.util.List;

import static com.intelligentevolution.config.IEConfig.RESONANCE;

public final class ResonanceService {
    static final int CYAN = 0x60D7FF, GOLD = 0xFFD692;
    static final int RUSH_CONTACT = HeldBladeMotion.FIRST_HIT_TICK, RUSH_END = HeldBladeMotion.LAST_HIT_TICK;
    private static final ResourceLocation MOVEMENT_BUFF = IntelligentEvolution.id("resonance_overdrive");
    private static int nextToken;

    public static final class State {
        @Nullable Bond bond;
        @Nullable BladeClash clash;
        @Nullable UUID inviteFrom;
        long invitationUntil, nextInput, readyAt, dodgeUntil, parryUntil, staggerUntil, clashReady;
        long rushStart = -1;
        float rushYaw, rushPitch, rushEyeHeight, stamina = 100;
        Vec3 dodgeDirection = Vec3.ZERO;
        @Nullable ResonanceStatus sent;
        boolean rushHit, rushHeld, rushLight, rushReverse, rushBoost;
        HeldBladeMotion heldMotion = HeldBladeMotion.RUSH;
        int rushToken;
        long lastCut, launchedUntil;
    }

    static final class Bond {
        final ServerPlayer wielder, sword;
        final IntelligentWeapon weapon = new IntelligentWeapon();
        int meter, votes, counterToken;
        long counterUntil, voteUntil, driveUntil, infusionUntil, recallAt, gripReady, parryFollowupUntil,
                lastAssist = -1, lastWielderHit;
        @Nullable LivingEntity counterTarget, parriedTarget, lastWielderTarget;
        boolean carrierSyncedHeld;

        Bond(ServerPlayer wielder, ServerPlayer sword) {
            this.wielder = wielder;
            this.sword = sword;
        }

        ServerPlayer other(ServerPlayer player) {
            return player == wielder ? sword : wielder;
        }

        boolean held() {
            return sword.getVehicle() == wielder;
        }

        boolean nearby(double range) {
            return valid(wielder) && valid(sword) && wielder.level() == sword.level()
                    && wielder.distanceToSqr(sword) <= range * range;
        }

        boolean drive() {
            return driveUntil > time(wielder) && nearby(RESONANCE.supportRange.get());
        }
    }

    public static void register(IEventBus bus) {
        bus.addListener(ResonanceCommands::register);
        bus.addListener(ResonanceService::incoming);
        bus.addListener(ResonanceService::damagePre);
        bus.addListener(ResonanceService::damagePost);
        bus.addListener(ResonanceService::onAttack);
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) clearSession(p);
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) clearSession(p);
        });
        bus.addListener((LivingDeathEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) clearSession(p);
        });
    }

    static State state(ServerPlayer p) { return p.getData(IEAttachments.RESONANCE); }
    static long time(ServerPlayer p) { return p.serverLevel().getGameTime(); }
    static int token() { return ++nextToken; }
    static boolean valid(ServerPlayer p) { return p.isAlive() && !p.isRemoved() && !p.isSpectator(); }

    public static boolean isWielder(ServerPlayer p) {
        return !SwordFormService.isSword(p) && p.hasData(IEAttachments.WIELDER) && p.getData(IEAttachments.WIELDER);
    }

    public static void help(ServerPlayer p) {
        message(p, "/resonance wielder · invite <sword> · accept <wielder> · share <1–3> · unbond · leave");
    }

    public static void setWielder(ServerPlayer p, boolean on) {
        if (on && (!valid(p) || SwordFormService.isSword(p))) {
            message(p, "Enter Wielder mode in human form.");
            return;
        }
        if (!on) clearSession(p);
        p.setData(IEAttachments.WIELDER, on);
        state(p).sent = null;
        send(p);
        message(p, on ? "Wielder ready. See Controls for your Resonance keys." : "Wielder mode left.");
    }

    public static void leave(ServerPlayer p) {
        if (isWielder(p)) setWielder(p, false);
        else unbond(p);
    }

    public static boolean invite(ServerPlayer wielder, ServerPlayer sword) {
        if (!canPair(wielder, sword)) {
            message(wielder, "Choose a nearby unbonded Sword player while in Wielder mode.");
            return false;
        }
        State s = state(sword);
        if (s.invitationUntil > time(sword)) return false;
        s.inviteFrom = wielder.getUUID();
        s.invitationUntil = time(sword) + RESONANCE.confirmTicks.get();
        message(wielder, "Bond invitation sent to " + name(sword) + ".");
        message(sword, name(wielder) + " invited you. /resonance accept " + name(wielder));
        return true;
    }

    public static boolean accept(ServerPlayer sword, ServerPlayer wielder) {
        State s = state(sword);
        if (!wielder.getUUID().equals(s.inviteFrom) || s.invitationUntil <= time(sword) || !canPair(wielder, sword)) {
            message(sword, "There is no active bond invitation from that nearby Wielder.");
            return false;
        }
        Bond bond = new Bond(wielder, sword);
        s.inviteFrom = null;
        s.invitationUntil = 0;
        s.bond = bond;
        state(wielder).bond = bond;
        animate(wielder, "bond");
        effect(wielder, VfxIds.RESONANCE_PULSE, wielder.position(), facing(wielder), CYAN);
        effect(sword, VfxIds.RESONANCE_PULSE, sword.position(), facing(sword), GOLD);
        send(wielder);
        send(sword);
        return true;
    }

    private static boolean canPair(ServerPlayer w, ServerPlayer s) {
        double range = RESONANCE.bondRange.get();
        return w != s && valid(w) && valid(s) && isWielder(w) && SwordFormService.isSword(s)
                && w.level() == s.level() && w.distanceToSqr(s) <= range * range
                && state(w).bond == null && state(s).bond == null;
    }

    public static void unbond(ServerPlayer p) {
        if (!p.hasData(IEAttachments.RESONANCE)) return;
        Bond b = state(p).bond;
        if (b == null) return;
        detach(b);
        state(b.wielder).bond = null;
        state(b.sword).bond = null;
        for (ServerPlayer member : new ServerPlayer[]{b.wielder, b.sword}) {
            if (valid(member)) {
                send(member);
                message(member, "Resonance bond ended.");
            }
        }
    }

    public static void clearSession(ServerPlayer p) {
        if (!p.hasData(IEAttachments.RESONANCE)) return;
        State s = state(p);
        if (s.clash != null) s.clash.cancel();
        unbond(p);
        s.inviteFrom = null;
        s.invitationUntil = 0;
        s.rushStart = -1;
        s.dodgeUntil = s.parryUntil = 0;
        s.launchedUntil = 0;
        syncMovementBuff(p, false);
    }

    public static void input(ServerPlayer p, ResonanceInput input) {
        ResonanceInput.Action action = ResonanceInput.Action.byId(input.action());
        if (action == null || !valid(p)) return;
        State s = state(p);
        long now = time(p);
        if (s.nextInput > now) return;
        s.nextInput = now + 1;
        switch (action) {
            case RELEASE -> releaseSword(p);
            case GRIP -> grip(p);
            case INFUSE -> requestInfusion(p);
            case OVERDRIVE -> confirmDrive(p);
            case ASSIST, WARD, LAUNCH, ACCEPT_LAUNCH, SHARED_1, SHARED_2, SHARED_3 -> weaponInput(p, s.bond, action, input.token(), now);
            case COUNTER -> respondCounter(p, input.token());
            case FORCE, DUEL_COUNTER, FEINT -> {
                if (s.clash != null) s.clash.choose(p, action, input.token());
            }
            case REINFORCE -> {
                if (s.bond != null && s.bond.sword == p && s.bond.nearby(RESONANCE.supportRange.get())) {
                    BladeClash clash = state(s.bond.wielder).clash;
                    if (clash != null) clash.reinforce(s.bond.wielder, input.token());
                }
            }
            default -> startWielderAction(p, s, action, Mth.clamp(input.forward(), -1, 1),
                    Mth.clamp(input.strafe(), -1, 1));
        }
        send(p);
    }

    private static void weaponInput(ServerPlayer p, @Nullable Bond b, ResonanceInput.Action action, int token, long now) {
        if (b == null || !b.held() || !b.nearby(4) || locked(p)) return;
        if (p == b.sword) {
            switch (action) {
                case ASSIST -> IntelligentWeapon.assist(b, token);
                case WARD -> b.weapon.ward(b, now);
                case ACCEPT_LAUNCH -> b.weapon.acceptLaunch(b, now, token);
            }
        } else {
            switch (action) {
                case LAUNCH -> b.weapon.requestLaunch(b, now);
                case SHARED_1, SHARED_2, SHARED_3 -> b.weapon.cast(b, action.ordinal() - ResonanceInput.Action.SHARED_1.ordinal(), token == -1);
            }
        }
    }

    public static boolean share(ServerPlayer p, int slot) {
        Bond b = state(p).bond;
        if (b == null || b.sword != p || !b.held() || slot < 0 || slot >= com.intelligentevolution.sword.SwordData.EQUIP_SLOTS) {
            message(p, "Shared slots are selected by the Sword while held.");
            return false;
        }
        if (!b.weapon.toggle(b, slot)) return false;
        send(b.wielder);
        return true;
    }

    private static void startWielderAction(ServerPlayer p, State s, ResonanceInput.Action action, int forward, int strafe) {
        long now = time(p);
        if (!isWielder(p) || locked(p) || p.isPassenger() || p.isSleeping() || s.readyAt > now) return;
        Vec3 look = facing(p);
        switch (action) {
            case STEP -> {
                if (!spend(p, s, RESONANCE.stepCost.get())) return;
                Vec3 wish = look.scale(forward).add(look.z * strafe, 0, -look.x * strafe);
                s.dodgeDirection = wish.lengthSqr() > 0 ? wish.normalize() : look;
                s.dodgeUntil = now + RESONANCE.dodgeTicks.get();
                s.readyAt = now + Math.max(RESONANCE.dodgeTicks.get(), recovery(p, RESONANCE.stepRecovery.get()));
                animate(p, "step");
                VfxEvents.broadcast(p.serverLevel(), VfxIds.RESONANCE_STEP, p.position(), s.dodgeDirection,
                        1f, CYAN, p, p.onGround() ? 1f : 0f, 0, 0);
            }
            case PARRY -> {
                if (!spend(p, s, RESONANCE.parryCost.get())) return;
                s.parryUntil = now + RESONANCE.parryTicks.get();
                s.readyAt = now + Math.max(RESONANCE.parryTicks.get(), recovery(p, RESONANCE.parryRecovery.get()));
                animate(p, "parry");
            }
            case RUSH, CUT -> {
                boolean cut = action == ResonanceInput.Action.CUT;
                boolean held = heldSword(p) != null;
                if (cut && !held) return;
                if (!hasBlade(p)) {
                    message(p, "Blade Rush requires a sword in hand.");
                    return;
                }
                if (!cut && !spend(p, s, RESONANCE.rushCost.get())) return;
                s.rushStart = now;
                s.rushYaw = p.getYRot();
                s.rushPitch = Mth.clamp(p.getXRot(), -22, 38);
                s.rushEyeHeight = p.getEyeHeight();
                s.rushHit = false;
                s.rushHeld = held;
                s.rushLight = cut;
                s.rushBoost = false;
                s.rushReverse = cut && s.lastCut != 0 && now - s.lastCut <= 25 && !s.rushReverse;
                s.heldMotion = !cut ? HeldBladeMotion.RUSH : forward < 0 ? HeldBladeMotion.OVERHEAD
                        : forward > 0 ? HeldBladeMotion.RISING : strafe > 0 ? HeldBladeMotion.THRUST
                        : s.rushReverse ? HeldBladeMotion.LEFT : HeldBladeMotion.RIGHT;
                s.lastCut = cut ? now : 0;
                s.rushToken = token();
                s.readyAt = now + (cut ? RUSH_END + 2 : Math.max(RUSH_END + 2, recovery(p, RESONANCE.rushRecovery.get())));
                animate(p, s.heldMotion.clip);
                if (held) send(state(p).bond.sword);
            }
        }
    }

    private static boolean spend(ServerPlayer p, State s, int cost) {
        if (s.stamina >= cost) {
            s.stamina -= cost;
            return true;
        }
        message(p, "Stamina too low.");
        return false;
    }

    public static boolean startComboCut(ServerPlayer carrier, ServerPlayer sword,
                                        com.intelligentevolution.skill.ComboDefinition.Behavior behavior) {
        if (heldSword(carrier) != sword) return false;
        State state = state(carrier);
        long previous = state.rushStart;
        boolean fast = behavior == com.intelligentevolution.skill.ComboDefinition.Behavior.SEVERANCE;
        startWielderAction(carrier, state, fast ? ResonanceInput.Action.RUSH : ResonanceInput.Action.CUT, 1, 0);
        return state.rushStart != previous;
    }

    static boolean hasBlade(ServerPlayer p) {
        Bond b = state(p).bond;
        return p.getMainHandItem().getItem() instanceof SwordItem || b != null && b.wielder == p && b.held();
    }

    public static @Nullable ServerPlayer heldSword(ServerPlayer wielder) {
        if (!wielder.hasData(IEAttachments.RESONANCE)) return null;
        Bond b = state(wielder).bond;
        return b != null && b.wielder == wielder && b.held() && b.nearby(4) ? b.sword : null;
    }

    public static void tick(ServerPlayer p) {
        if (!p.hasData(IEAttachments.RESONANCE) && !isWielder(p)) return;
        State s = state(p);
        Bond b = s.bond;
        long now = time(p);
        if (b != null) {
            if (!valid(b.wielder) || !valid(b.sword) || !isWielder(b.wielder) || !SwordFormService.isSword(b.sword)
                    || b.wielder.level() != b.sword.level()) {
                clearSession(p);
                b = null;
            } else if (p == b.wielder) {
                tickBond(b, now);
            }
        }
        if (s.clash != null) s.clash.tick(p);
        syncMovementBuff(p, valid(p) && isWielder(p) && overdrive(p));
        if (isWielder(p) && valid(p)) {
            if (s.readyAt <= now) s.stamina = (float) Math.min(100, s.stamina + RESONANCE.staminaRegen.get() * regen(p));
            if (s.dodgeUntil > now && !locked(p)) move(p, s.dodgeDirection, RESONANCE.stepSpeed.get() * movement(p));
            if (s.rushStart >= 0) tickRush(p, s, (int) (now - s.rushStart));
        } else {
            s.rushStart = -1;
            s.parryUntil = s.dodgeUntil = 0;
        }
        if (b != null || s.clash != null || isWielder(p) || s.sent != null) send(p);
    }

    private static void syncMovementBuff(ServerPlayer player, boolean active) {
        var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) return;
        double amount = RESONANCE.driveMovement.get() - 1;
        var modifier = speed.getModifier(MOVEMENT_BUFF);
        if (modifier != null && (!active || modifier.amount() != amount)) speed.removeModifier(MOVEMENT_BUFF);
        if (active && speed.getModifier(MOVEMENT_BUFF) == null)
            speed.addTransientModifier(new AttributeModifier(MOVEMENT_BUFF, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    private static void tickRush(ServerPlayer p, State s, int t) {
        ServerPlayer sword = heldSword(p);
        if (locked(p) || t > RUSH_END || !hasBlade(p) || (s.rushHeld && sword == null)) {
            s.rushStart = -1;
            return;
        }
        Vec3 dir = Vec3.directionFromRotation(0, s.rushYaw);
        if (t >= 3 && t <= RUSH_CONTACT && (!s.rushLight || s.rushBoost)) {
            double speed = s.rushLight ? 0.32 : RESONANCE.rushSpeed.get();
            move(p, dir, speed * (s.rushBoost ? 1.32 : 1) * movement(p));
        }
        if (t < RUSH_CONTACT) return;
        if (BladeClash.tryContact(p)) return;
        if (t == RUSH_CONTACT && sword != null) {
            com.intelligentevolution.skill.ComboService.release(sword, p,
                    heldBlade(p, s, t).centre(), Vec3.directionFromRotation(s.rushPitch, s.rushYaw));
        }
        if (t == RUSH_CONTACT && (!s.rushLight || s.rushBoost)) {
            effect(p, s.rushBoost ? VfxIds.RESONANCE_REINFORCE : VfxIds.RESONANCE_RUSH, p.position().add(0, 0.95, 0), dir, CYAN);
        }
        var blade = BladeClash.blade(p, 0);
        if (blade == null) return;
        SwordCombat.BladeSweep sweep = new SwordCombat.BladeSweep(List.of(blade), blade.bounds());
        if (sword != null && s.rushHeld) {
            OrientedBox one = heldBlade(p, s, t - 1f), two = heldBlade(p, s, t - 0.5f);
            sweep = new SwordCombat.BladeSweep(List.of(one, two, blade), one.bounds().minmax(two.bounds()).minmax(blade.bounds()),
                    s.heldMotion.leadingEdge(p.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT));
            CrystalService.strike(p, sword, sweep);
        }
        if (s.rushHit) return;
        final SwordCombat.BladeSweep active = sweep;
        var targets = p.level().getEntitiesOfClass(LivingEntity.class, active.bounds(), target ->
                target != p && target.isAlive() && !target.isSpectator() && !p.isAlliedTo(target)
                        && !bonded(p, target) && p.hasLineOfSight(target) && active.touches(target.getBoundingBox()));
        for (LivingEntity target : targets) {
            float damage = s.rushLight ? 5f : RESONANCE.rushDamage.get().floatValue();
            boolean flame = sword != null && AbilityService.flameActive(sword);
            if (flame) damage += AbilityService.flameBonus(sword);
            float plasma = sword == null ? 0f : com.intelligentevolution.skill.ComboService.plasmaDamage(sword);
            damage += plasma;
            int flags = s.rushBoost ? HitConfirmedPayload.TELEKINETIC : overdrive(p) ? HitConfirmedPayload.RESONANT : 0;
            if (plasma > 0f) flags |= HitConfirmedPayload.PLASMA;
            var spec = new SwordCombat.HitSpec(damage * (s.rushBoost ? 1.22f : 1f), IEDamageTypes.SWORD_SLASH,
                    s.rushBoost ? 0.58f : 0.38f, 0f, s.rushBoost ? 3f : 1.5f,
                    s.rushLight && !s.rushBoost && plasma == 0f ? SwordCombat.TIER_LIGHT : SwordCombat.TIER_HEAVY, flags, flame,
                    flame ? AbilityService.FIRE_COLOR : CYAN);
            if (SwordCombat.applyHit(p, target, spec, dir) >= 0) {
                if (flame) AbilityService.onFlameStrike(sword, target);
                if (plasma > 0f) com.intelligentevolution.skill.ComboService.onBladeHit(sword, p, target, dir);
                s.rushHit = true;
                break;
            }
        }
    }

    static OrientedBox heldBlade(ServerPlayer carrier, State s, float age) {
        return s.heldMotion.pose(carrier.position(), s.rushEyeHeight, s.rushYaw, s.rushPitch,
                carrier.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT, age).hitbox(Vec3.ZERO);
    }

    private static void move(ServerPlayer p, Vec3 dir, double speed) {
        if (p.isPassenger() || p.isSleeping()) return;
        Vec3 movement = dir.scale(speed);
        p.setDeltaMovement(movement.x, p.getDeltaMovement().y, movement.z);
        p.hurtMarked = true;
    }

    private static void incoming(LivingIncomingDamageEvent e) {
        if (!(e.getEntity() instanceof ServerPlayer defender)) return;
        Entity source = e.getSource().getEntity();
        if (source instanceof ServerPlayer attacker && bonded(attacker, defender)) {
            e.setCanceled(true);
            return;
        }
        if (!isWielder(defender) || !valid(defender) || e.getAmount() <= 0 ||
                e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY) || !(source instanceof LivingEntity attacker)
                || source == defender) return;
        State s = state(defender);
        long now = time(defender);
        if (s.dodgeUntil > now) {
            e.setCanceled(true);
            return;
        }
        Entity direct = e.getSource().getDirectEntity();
        if (s.parryUntil <= now || direct == null || locked(defender)) {
            if (s.bond != null) s.bond.weapon.intercept(s.bond, e, now);
            return;
        }
        Vec3 toward = direct.position().subtract(defender.position()).multiply(1, 0, 1).normalize();
        if (facing(defender).dot(toward) < 0.15) {
            if (s.bond != null) s.bond.weapon.intercept(s.bond, e, now);
            return;
        }
        s.parryUntil = 0;
        s.readyAt = Math.min(s.readyAt, now + RESONANCE.parrySuccessRecovery.get());
        e.setCanceled(true);
        if (direct instanceof Projectile projectile) {
            projectile.setOwner(defender);
            projectile.setDeltaMovement(projectile.getDeltaMovement().scale(-0.75));
            projectile.hurtMarked = true;
        } else {
            attacker.knockback(0.35, -toward.x, -toward.z);
        }
        Vec3 contact = defender.getEyePosition().subtract(0, 0.47, 0).add(toward.scale(0.65));
        SwordCombat.confirmCue(defender, attacker, contact, new Vec3(toward.z, 0.35, -toward.x).normalize(),
                HitConfirmedPayload.PARRY);
        effect(defender, VfxIds.RESONANCE_PARRY, contact, toward, GOLD);
        defender.serverLevel().playSound(null, defender, net.minecraft.sounds.SoundEvents.SHIELD_BLOCK,
                net.minecraft.sounds.SoundSource.PLAYERS, 0.8f, 1.35f);
        Bond b = s.bond;
        if (b != null && b.nearby(RESONANCE.supportRange.get())) {
            b.parryFollowupUntil = now + RESONANCE.counterTicks.get();
            b.parriedTarget = attacker;
            if ((b.meter >= 50 || b.drive()) && b.counterUntil <= now) {
                b.counterTarget = attacker;
                b.counterUntil = now + RESONANCE.counterTicks.get();
                b.counterToken = token();
                send(b.sword);
            }
        }
    }

    private static void damagePre(LivingDamageEvent.Pre e) {
        if (e.getSource().getEntity() instanceof ServerPlayer p && e.getNewDamage() > 0 && infusedStrike(p, e.getSource())) {
            e.setNewDamage(e.getNewDamage() + RESONANCE.infusionDamage.get().floatValue() * magic(p));
        }
    }

    private static void damagePost(LivingDamageEvent.Post e) {
        if (!(e.getSource().getEntity() instanceof ServerPlayer p) || e.getNewDamage() <= 0
                || !p.hasData(IEAttachments.RESONANCE)) return;
        Bond b = state(p).bond;
        if (b == null || !b.nearby(RESONANCE.supportRange.get()) || e.getEntity() == b.other(p)) return;
        long now = time(p);
        if (p == b.wielder) {
            b.lastWielderTarget = e.getEntity();
            b.lastWielderHit = now;
            if (infusedStrike(p, e.getSource())) {
                b.infusionUntil = 0;
                gain(b, RESONANCE.infusionGain.get());
                effect(p, VfxIds.RESONANCE_PULSE, e.getEntity().getBoundingBox().getCenter(), facing(p), CYAN);
            }
        } else if (p == b.sword && b.lastAssist != now) {
            if (b.parryFollowupUntil > now && b.parriedTarget == e.getEntity()) {
                b.lastAssist = now;
                b.parryFollowupUntil = 0;
                gain(b, RESONANCE.followupGain.get());
            } else if ((e.getEntity() == b.lastWielderTarget && now - b.lastWielderHit < RESONANCE.confirmTicks.get())
                    || e.getEntity() instanceof Mob mob && mob.getTarget() == b.wielder) {
                b.lastAssist = now;
                gain(b, RESONANCE.assistGain.get());
            }
        }
    }

    private static boolean infusedStrike(ServerPlayer p, DamageSource source) {
        if (!p.hasData(IEAttachments.RESONANCE)) return false;
        Bond b = state(p).bond;
        return source.getDirectEntity() == p && (source.is(DamageTypes.PLAYER_ATTACK) || source.is(IEDamageTypes.SWORD_SLASH))
                && b != null && b.wielder == p && b.infusionUntil > time(p) && b.nearby(RESONANCE.supportRange.get());
    }

    private static void onAttack(AttackEntityEvent e) {
        if (e.getEntity() instanceof ServerPlayer p && (locked(p) || bonded(p, e.getTarget()) || heldSword(p) != null))
            e.setCanceled(true);
    }

    public static boolean bonded(ServerPlayer p, @Nullable Entity target) {
        if (target == null || !p.hasData(IEAttachments.RESONANCE)) return false;
        Bond b = state(p).bond;
        return b != null && b.other(p) == target;
    }

    public static @Nullable Vec3 heldCentre(ServerPlayer sword) {
        if (!sword.hasData(IEAttachments.RESONANCE)) return null;
        Bond b = state(sword).bond;
        if (b == null || b.sword != sword || !b.held()) return null;
        ServerPlayer wielder = b.wielder;
        Vec3 forward = Vec3.directionFromRotation(0, wielder.yBodyRot);
        double hand = wielder.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT ? -0.37 : 0.37;
        return wielder.position().add(forward.scale(0.75))
                .add(-forward.z * hand, wielder.getEyeHeight() * 0.71, forward.x * hand);
    }

    private static void grip(ServerPlayer p) {
        Bond b = state(p).bond;
        if (b == null || b.wielder != p || locked(p) || locked(b.sword)) return;
        if (b.held()) {
            detach(b);
            return;
        }
        if (b.gripReady > time(p) || b.wielder.isPassenger() || b.wielder.isVehicle() || b.sword.isPassenger() || b.sword.isVehicle()
                || !b.nearby(RESONANCE.recallRange.get()) || !p.hasLineOfSight(b.sword) || b.recallAt != 0) return;
        int ticks = b.nearby(RESONANCE.gripRange.get()) ? 5 : 8;
        b.recallAt = time(p) + ticks;
        animate(p, "recall");
        Vec3 path = p.getEyePosition().subtract(b.sword.position());
        VfxEvents.broadcast(p.serverLevel(), VfxIds.RESONANCE_HANDOFF, b.sword.position(), path.normalize(),
                1f, CYAN, b.sword, (float) path.length(), ticks, 0);
    }

    public static void releaseSword(ServerPlayer p) {
        if (!p.hasData(IEAttachments.RESONANCE)) return;
        Bond b = state(p).bond;
        if (b == null || b.sword != p) return;
        if (b.held() || b.recallAt != 0) b.gripReady = time(p) + RESONANCE.releaseGrace.get();
        detach(b);
    }

    private static void detach(Bond b) {
        b.recallAt = 0;
        b.weapon.clearHeld();
        if (b.held()) {
            b.sword.stopRiding();
            com.intelligentevolution.sword.flight.FlightGuard.allowTeleport(b.sword);
        }
        syncCarrierPassengers(b);
    }

    private static void syncCarrierPassengers(Bond b) {
        boolean held = b.held();
        if (b.carrierSyncedHeld == held) return;
        b.carrierSyncedHeld = held;
        // Vanilla broadcasts the passenger update to players tracking a carrier. The carrier does not track itself.
        if (b.wielder.connection != null) b.wielder.connection.send(new ClientboundSetPassengersPacket(b.wielder));
    }

    private static void tickBond(Bond b, long now) {
        if (b.recallAt != 0 && b.recallAt <= now) {
            b.recallAt = 0;
            if (!b.wielder.isPassenger() && !b.wielder.isVehicle() && !b.sword.isPassenger()
                    && !b.sword.isVehicle() && b.nearby(RESONANCE.recallRange.get())
                    && b.wielder.hasLineOfSight(b.sword) && !locked(b.wielder) && !locked(b.sword)) {
                if (b.sword.startRiding(b.wielder, true)) SwordCombat.cancelAttack(b.sword);
            }
        }
        if (!b.held()) b.weapon.clearHeld();
        syncCarrierPassengers(b);
        if (b.counterUntil <= now) b.counterTarget = null;
        if (b.parryFollowupUntil <= now) b.parriedTarget = null;
        if (now - b.lastWielderHit >= RESONANCE.confirmTicks.get()) b.lastWielderTarget = null;
        if (b.voteUntil <= now) b.votes = 0;
        if (b.driveUntil != 0 && b.driveUntil <= now) {
            b.driveUntil = 0;
            b.meter = 0;
        } else if (b.drive() && (b.driveUntil - now) % 20 == 0) {
            effect(b.wielder, VfxIds.RESONANCE_OVERDRIVE, b.wielder.position(), facing(b.wielder), CYAN);
            effect(b.sword, VfxIds.RESONANCE_OVERDRIVE, b.sword.position(), facing(b.sword), GOLD);
        }
        send(b.sword);
    }

    private static void requestInfusion(ServerPlayer p) {
        Bond b = state(p).bond;
        if (b == null || b.sword != p || !b.nearby(RESONANCE.supportRange.get())
                || b.infusionUntil > time(p) || locked(p)) return;
        var data = SwordFormService.data(p);
        if (!data.knows(IESkills.AIR_SLASH)) {
            message(p, "Learn Air Slash before lending it to your Wielder.");
            return;
        }
        if (!data.trySpendMana(RESONANCE.infusionCost.get().floatValue())) return;
        b.infusionUntil = time(p) + RESONANCE.confirmTicks.get();
        SwordResources.pauseManaRegen(p);
        SwordResources.sendNow(p);
        effect(b.wielder, VfxIds.RESONANCE_PULSE, b.wielder.position(), facing(b.wielder), CYAN);
        send(b.wielder);
    }

    private static void confirmDrive(ServerPlayer p) {
        Bond b = state(p).bond;
        if (b == null || b.meter < 100 || b.driveUntil != 0 || !b.nearby(RESONANCE.supportRange.get()) || locked(p)) return;
        long now = time(p);
        if (b.voteUntil <= now) b.votes = 0;
        b.votes |= b.wielder == p ? 1 : 2;
        b.voteUntil = now + RESONANCE.confirmTicks.get();
        if (b.votes == 3) {
            b.votes = 0;
            b.driveUntil = now + RESONANCE.overdriveTicks.get();
            animate(b.wielder, "overdrive");
            effect(b.wielder, VfxIds.RESONANCE_OVERDRIVE, b.wielder.position(), facing(b.wielder), CYAN);
            effect(b.sword, VfxIds.RESONANCE_OVERDRIVE, b.sword.position(), facing(b.sword), GOLD);
            SwordCombat.confirmCue(b.wielder, b.sword, b.wielder.getBoundingBox().getCenter(),
                    facing(b.wielder), HitConfirmedPayload.OVERDRIVE);
        }
        send(b.other(p));
    }

    private static void respondCounter(ServerPlayer p, int token) {
        Bond b = state(p).bond;
        if (b == null || b.sword != p || b.counterToken != token || b.counterUntil <= time(p)
                || b.counterTarget == null || !b.counterTarget.isAlive() || locked(p) || locked(b.wielder)
                || !b.nearby(RESONANCE.supportRange.get()) || !p.hasLineOfSight(b.counterTarget)) return;
        Vec3 origin = AbilityService.swordCentre(p);
        Vec3 to = b.counterTarget.getBoundingBox().getCenter().subtract(origin);
        if (to.lengthSqr() > 100) return;
        if (!SwordFormService.data(p).trySpendMana(RESONANCE.counterCost.get())) {
            message(p, "Mana too low for Resonant Counter.");
            return;
        }
        b.counterTarget = null;
        b.counterUntil = 0;
        b.parryFollowupUntil = 0;
        SwordResources.pauseManaRegen(p);
        SwordResources.sendNow(p);
        AbilityService.launchResonantCounter(p, origin, to.normalize(),
                RESONANCE.counterDamage.get().floatValue() * magic(p));
        gain(b, RESONANCE.counterGain.get());
        animate(b.wielder, "counter");
    }

    private static void gain(Bond b, int amount) {
        if (b.driveUntil == 0) b.meter = Math.min(100, b.meter + amount);
        send(b.wielder);
        send(b.sword);
    }

    public static boolean locked(ServerPlayer p) {
        if (!p.hasData(IEAttachments.RESONANCE)) return false;
        State s = state(p);
        return s.clash != null || s.staggerUntil > time(p);
    }

    public static double regen(ServerPlayer p) {
        if (!p.hasData(IEAttachments.RESONANCE)) return 1;
        Bond b = state(p).bond;
        return b != null && b.meter >= 50 && b.nearby(RESONANCE.supportRange.get()) ? RESONANCE.syncRegen.get() : 1;
    }

    public static boolean launched(ServerPlayer p) {
        return p.hasData(IEAttachments.RESONANCE) && state(p).launchedUntil > time(p);
    }

    public static boolean overdrive(ServerPlayer p) {
        if (!p.hasData(IEAttachments.RESONANCE)) return false;
        Bond b = state(p).bond;
        return b != null && b.drive();
    }

    public static double movement(ServerPlayer p) { return overdrive(p) ? RESONANCE.driveMovement.get() : 1; }
    public static float magic(ServerPlayer p) { return overdrive(p) ? RESONANCE.driveDamage.get().floatValue() : 1; }
    public static int recovery(ServerPlayer p, int ticks) {
        double scale = overdrive(p) ? RESONANCE.driveRecovery.get() : regen(p) > 1 ? RESONANCE.recoveryScale.get() : 1;
        return (int) Math.ceil(ticks * scale);
    }

    static void stopRush(ServerPlayer p) { state(p).rushStart = -1; }

    static void send(ServerPlayer p) {
        State s = state(p);
        if (p.connection == null || !p.connection.hasChannel(ResonanceStatus.TYPE)) return;
        ResonanceStatus status = status(p);
        if (!status.equals(s.sent)) {
            s.sent = status;
            PacketDistributor.sendToPlayer(p, status);
        }
    }

    public static ResonanceStatus status(ServerPlayer p) {
        State s = state(p);
        Bond b = s.bond;
        boolean wielder = isWielder(p);
        int flags = wielder ? ResonanceStatus.WIELDER : 0;
        if (locked(p)) flags |= ResonanceStatus.LOCKED;
        long now = time(p);
        int prompt = 0, id = 0, ticks = 0, duration = 0;
        if (b != null) {
            if (b.held()) flags |= ResonanceStatus.HELD;
            if (b.drive()) flags |= ResonanceStatus.DRIVE;
            if (b.meter == 100 && b.driveUntil == 0) flags |= ResonanceStatus.READY;
            if ((b.votes & (wielder ? 1 : 2)) != 0) flags |= ResonanceStatus.VOTED;
            if (b.infusionUntil > now) flags |= ResonanceStatus.INFUSED;
            if (b.held() && b.weapon.wardUntil > now) flags |= ResonanceStatus.WARDED;
            if (!wielder && b.counterTarget != null && b.counterUntil > now) {
                prompt = ResonanceStatus.COUNTER;
                id = b.counterToken;
                ticks = (int) (b.counterUntil - now);
                duration = RESONANCE.counterTicks.get();
            }
            if (!wielder && b.held() && prompt == 0) {
                State carrier = state(b.wielder);
                long age = now - carrier.rushStart;
                if (carrier.rushStart >= 0 && carrier.rushHeld && !carrier.rushBoost && age < RUSH_CONTACT) {
                    prompt = ResonanceStatus.ASSIST;
                    id = carrier.rushToken;
                    ticks = RUSH_CONTACT - (int) age;
                    duration = RUSH_CONTACT;
                } else if (b.weapon.launchUntil > now) {
                    prompt = ResonanceStatus.LAUNCH;
                    id = b.weapon.launchToken;
                    ticks = (int) (b.weapon.launchUntil - now);
                    duration = IntelligentWeapon.LAUNCH_WINDOW;
                }
            }
        }
        BladeClash clash = s.clash;
        if (clash == null && b != null && b.sword == p && b.nearby(RESONANCE.supportRange.get())) {
            clash = state(b.wielder).clash;
            if (clash != null && clash.canReinforce(b.wielder)) prompt = ResonanceStatus.REINFORCE;
        } else if (clash != null) prompt = ResonanceStatus.CLASH;
        if (clash != null && (prompt == ResonanceStatus.CLASH || prompt == ResonanceStatus.REINFORCE)) {
            id = clash.id;
            ticks = clash.remaining(now);
            duration = clash.duration;
        }
        return new ResonanceStatus(flags, wielder ? Mth.ceil(s.stamina) : 0, b == null ? 0 : b.meter,
                b == null ? "" : name(b.other(p)), prompt, id, ticks, duration,
                wielder && b != null ? b.weapon.shared(b, now) : List.of());
    }

    static Vec3 facing(ServerPlayer p) { return Vec3.directionFromRotation(0, p.getYRot()); }
    static String name(ServerPlayer p) { return p.getGameProfile().getName(); }
    static void message(ServerPlayer p, String value) { p.displayClientMessage(Component.literal(value), true); }

    static void effect(ServerPlayer p, ResourceLocation id, Vec3 pos, Vec3 dir, int color) {
        VfxEvents.broadcast(p.serverLevel(), id, pos, dir, 1, color, p);
    }

    private static void animate(ServerPlayer p, String clip) {
        State s = state(p);
        com.intelligentevolution.network.WielderAnimationPayload packet = new com.intelligentevolution.network.WielderAnimationPayload(
                p.getId(), IntelligentEvolution.id("resonance_" + clip), time(p), s.rushYaw, s.rushPitch, s.rushEyeHeight);
        com.intelligentevolution.network.IENet.sendNear(p.serverLevel(), p.position(), VfxEvents.RANGE, packet, p);
    }

    private ResonanceService() {}
}
