package com.intelligentevolution.resonance;

import com.intelligentevolution.combat.AttackKind;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.command.LabSnapshot;
import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.skill.AbilityService;
import com.intelligentevolution.skill.ComboService;
import com.intelligentevolution.sword.SwordFormRules;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.flight.FlightGuard;
import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** A server-local player for real Resonance gameplay. It has no login, account, or player-data file. */
public final class SoloPartner {
    private static final Map<ServerPlayer, Session> SESSIONS = new IdentityHashMap<>();

    private static final class Session {
        final ServerPlayer dummy;
        final EmbeddedChannel channel;
        boolean following;

        Session(ServerPlayer dummy, EmbeddedChannel channel) {
            this.dummy = dummy;
            this.channel = channel;
        }
    }

    public static void register(IEventBus bus) {
        bus.addListener((PlayerTickEvent.Post event) -> {
            if (event.getEntity() instanceof ServerPlayer player && SESSIONS.containsKey(player)) tick(player);
        });
    }

    public static ServerPlayer partner(ServerPlayer owner) {
        Session session = SESSIONS.get(owner);
        return session == null ? null : session.dummy;
    }

    public static boolean spawn(ServerPlayer owner, boolean swordPartner) {
        if (!LabSnapshot.allowed(owner) || SESSIONS.containsKey(owner) || owner.isPassenger() || owner.isVehicle()
                || ResonanceService.state(owner).bond != null) return false;
        LabSnapshot.begin(owner);
        var profile = new GameProfile(UUID.randomUUID(), "IE_Training");
        var cookie = CommonListenerCookie.createInitial(profile, false);
        var dummy = new ServerPlayer(owner.server, owner.serverLevel(), profile, cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(new ChannelOutboundHandlerAdapter() {
            @Override
            public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) {
                ReferenceCountUtil.release(message);
                promise.setSuccess();
            }
        }, connection);
        new ServerGamePacketListenerImpl(owner.server, connection, dummy, cookie);
        dummy.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        dummy.setNoGravity(true);
        dummy.setHealth(dummy.getMaxHealth());
        position(dummy, owner.position().add(ResonanceService.facing(owner).scale(1.7)), owner.getYRot() + 180f, 0f);
        SESSIONS.put(owner, new Session(dummy, channel));
        owner.server.getPlayerList().broadcastAll(ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(List.of(dummy)),
                owner.level().dimension());
        owner.serverLevel().addNewPlayer(dummy);
        setRole(owner, !swordPartner);
        setRole(dummy, swordPartner);
        if (!pair(owner, dummy)) {
            LabSnapshot.close(owner);
            return false;
        }
        return true;
    }

    private static void setRole(ServerPlayer player, boolean sword) {
        if (sword) {
            ResonanceService.setWielder(player, false);
            SwordFormService.reincarnate(player);
        } else {
            SwordFormService.revert(player);
            ResonanceService.setWielder(player, true);
            if (player.getMainHandItem().isEmpty()) player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        }
        SwordFormRules.reconcile(player);
    }

    private static boolean pair(ServerPlayer owner, ServerPlayer dummy) {
        ServerPlayer sword = SwordFormService.isSword(owner) ? owner : dummy;
        ServerPlayer wielder = sword == owner ? dummy : owner;
        return ResonanceService.invite(wielder, sword) && ResonanceService.accept(sword, wielder);
    }

    public static boolean remove(ServerPlayer owner) {
        Session session = SESSIONS.remove(owner);
        if (session == null) return false;
        ResonanceService.clearSession(owner);
        ResonanceService.clearSession(session.dummy);
        session.dummy.serverLevel().removePlayerImmediately(session.dummy, Entity.RemovalReason.DISCARDED);
        owner.server.getPlayerList().broadcastAll(new ClientboundPlayerInfoRemovePacket(List.of(session.dummy.getUUID())));
        session.channel.finishAndReleaseAll();
        return true;
    }

    public static boolean switchRole(ServerPlayer owner) {
        ServerPlayer dummy = partner(owner);
        if (dummy == null || !dummy.isAlive() || ResonanceService.locked(owner) || ResonanceService.locked(dummy)) return false;
        var bond = ResonanceService.state(owner).bond;
        boolean held = bond != null && bond.held();
        int meter = bond == null ? 0 : bond.meter;
        long driveUntil = bond == null ? 0 : bond.driveUntil;
        var shares = bond == null ? List.<ResonanceStatus.Shared>of() : bond.weapon.shared(bond, ResonanceService.time(owner));
        Vec3 ownerPos = owner.position(), partnerPos = dummy.position();
        if (held) {
            Vec3 offset = ResonanceService.facing(bond.wielder).scale(1.4);
            if (bond.sword == owner) ownerPos = ownerPos.add(offset);
            else partnerPos = partnerPos.add(offset);
        }
        float yaw = owner.getYRot(), pitch = owner.getXRot();
        float partnerYaw = dummy.getYRot(), partnerPitch = dummy.getXRot();
        LabSnapshot ownerRole = LabSnapshot.capture(owner);
        LabSnapshot partnerRole = LabSnapshot.capture(dummy);
        ownerRole.apply(dummy);
        partnerRole.apply(owner);
        position(dummy, ownerPos, yaw, pitch);
        position(owner, partnerPos, partnerYaw, partnerPitch);
        if (!pair(owner, dummy)) return false;
        var newBond = ResonanceService.state(owner).bond;
        newBond.meter = meter;
        newBond.driveUntil = driveUntil;
        if (held && newBond.sword.startRiding(newBond.wielder, true)) {
            for (var share : shares) newBond.weapon.toggle(newBond, share.slot());
        }
        ResonanceService.send(newBond.wielder);
        ResonanceService.send(newBond.sword);
        return true;
    }

    public static boolean hold(ServerPlayer owner) {
        var bond = ResonanceService.state(owner).bond;
        if (partner(owner) == null || bond == null) return false;
        if (!bond.held()) ResonanceService.input(bond.wielder, intent(ResonanceInput.Action.GRIP, 0));
        return true;
    }

    public static boolean release(ServerPlayer owner) {
        var bond = ResonanceService.state(owner).bond;
        if (partner(owner) == null || bond == null) return false;
        ResonanceService.releaseSword(bond.sword);
        return true;
    }

    public static boolean follow(ServerPlayer owner) {
        Session session = SESSIONS.get(owner);
        if (session == null) return false;
        session.following = !session.following;
        return session.following;
    }

    public static boolean attack(ServerPlayer owner) {
        ServerPlayer dummy = partner(owner);
        if (dummy == null) return false;
        if (SwordFormService.isSword(dummy)) {
            if (dummy.isPassenger()) {
                var bond = ResonanceService.state(dummy).bond;
                if (bond != null) ResonanceService.input(dummy, intent(ResonanceInput.Action.ASSIST, ResonanceService.state(bond.wielder).rushToken));
            } else {
                SwordCombat.onInput(dummy, AttackKind.LIGHT, dummy.getYRot(), dummy.getXRot());
            }
        } else {
            ResonanceService.input(dummy, intent(ResonanceService.heldSword(dummy) == null ? ResonanceInput.Action.RUSH : ResonanceInput.Action.CUT, 0));
        }
        return true;
    }

    public static boolean parry(ServerPlayer owner) {
        ServerPlayer dummy = partner(owner);
        if (dummy == null || !ResonanceService.isWielder(dummy)) return false;
        ResonanceService.input(dummy, intent(ResonanceInput.Action.PARRY, 0));
        return true;
    }

    public static boolean cast(ServerPlayer owner, ResourceLocation skill, boolean combo) {
        ServerPlayer dummy = partner(owner);
        if (dummy == null) return false;
        var bond = ResonanceService.state(owner).bond;
        if (combo && bond == null) return false;
        if (SwordFormService.isSword(dummy)) {
            if (combo) {
                var result = ComboService.press(dummy, dummy, skill, dummy.getYRot(), dummy.getXRot());
                return result == ComboService.Result.COMBINED || result == ComboService.Result.PRIMED;
            }
            return AbilityService.cast(dummy, skill, dummy.getYRot(), dummy.getXRot(), false) == AbilityService.Result.OK;
        }
        if (bond == null || !bond.held()) return false;
        for (var shared : bond.weapon.shared(bond, ResonanceService.time(owner))) {
            if (!shared.skill().equals(skill)) continue;
            bond.weapon.cast(bond, shared.slot(), combo);
            return true;
        }
        return false;
    }

    public static boolean support(ServerPlayer owner, ResonanceInput.Action action) {
        ServerPlayer dummy = partner(owner);
        var bond = ResonanceService.state(owner).bond;
        if (dummy == null || bond == null || dummy != bond.sword) return false;
        int token = action == ResonanceInput.Action.COUNTER ? bond.counterToken
                : ResonanceService.state(bond.wielder).rushToken;
        ResonanceService.input(dummy, intent(action, token));
        return true;
    }

    public static boolean meter(ServerPlayer owner, int value, boolean overdrive) {
        var bond = ResonanceService.state(owner).bond;
        if (partner(owner) == null || bond == null) return false;
        bond.meter = value;
        if (overdrive) {
            ResonanceService.input(bond.wielder, intent(ResonanceInput.Action.OVERDRIVE, 0));
            ResonanceService.input(bond.sword, intent(ResonanceInput.Action.OVERDRIVE, 0));
        }
        ResonanceService.send(bond.wielder);
        ResonanceService.send(bond.sword);
        return !overdrive || bond.drive();
    }

    public static boolean spar(ServerPlayer owner) {
        ServerPlayer dummy = partner(owner);
        if (dummy == null) return false;
        ResonanceService.unbond(owner);
        position(dummy, owner.position().add(ResonanceService.facing(owner).scale(1.9)), owner.getYRot() + 180f, 0f);
        return attack(owner);
    }

    public static boolean rebond(ServerPlayer owner) {
        ServerPlayer dummy = partner(owner);
        return dummy != null && pair(owner, dummy);
    }

    private static void tick(ServerPlayer owner) {
        Session s = SESSIONS.get(owner);
        ServerPlayer dummy = s.dummy;
        if (!owner.isAlive() || !dummy.isAlive() || owner.level() != dummy.level()) {
            LabSnapshot.close(owner);
            return;
        }
        if (!dummy.isPassenger() && s.following) {
            Vec3 target = owner.position().add(ResonanceService.facing(owner).scale(-1.7));
            Vec3 delta = target.subtract(dummy.position());
            if (delta.lengthSqr() > 0.6 && !dummy.isVehicle()) {
                Vec3 step = delta.normalize().scale(Math.min(0.19, delta.length()));
                if (!SwordFormService.isSword(dummy)) step = new Vec3(step.x, 0, step.z);
                dummy.move(net.minecraft.world.entity.MoverType.SELF, step);
            }
            if (delta.horizontalDistanceSqr() > 0.35) dummy.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
        }
        if (!dummy.isRemoved()) dummy.doTick();
    }

    private static void position(ServerPlayer player, Vec3 pos, float yaw, float pitch) {
        FlightGuard.allowTeleport(player);
        player.connection.teleport(pos.x, pos.y, pos.z, yaw, pitch);
        player.setDeltaMovement(Vec3.ZERO);
        player.setYRot(yaw);
        player.setXRot(pitch);
        player.setYHeadRot(yaw);
    }

    private static ResonanceInput intent(ResonanceInput.Action action, int token) {
        return new ResonanceInput(action.ordinal(), token, 0, 0);
    }

    private SoloPartner() {}
}
