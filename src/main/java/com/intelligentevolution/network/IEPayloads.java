package com.intelligentevolution.network;

import com.intelligentevolution.client.network.ClientPayloadHandler;
import com.intelligentevolution.combat.SwordCombat;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class IEPayloads {
    public static final String PROTOCOL = "1";

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL);

        registrar.playToServer(DevAnimRequestPayload.TYPE, DevAnimRequestPayload.STREAM_CODEC, (payload, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) {
                // Server echoes the request to everyone tracking the player (and the player), so all clients animate.
                PacketDistributor.sendToPlayersTrackingEntityAndSelf(player,
                        new DevAnimPlayPayload(player.getId(), payload.animation()));
            }
        });

        // The lambda body only touches the client class when the packet arrives on a client, so this is server-safe.
        registrar.playToClient(DevAnimPlayPayload.TYPE, DevAnimPlayPayload.STREAM_CODEC,
                (payload, ctx) -> ClientPayloadHandler.handleDevAnim(payload));
        registrar.playToServer(AttackInputPayload.TYPE, AttackInputPayload.STREAM_CODEC, (payload, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) SwordCombat.onInput(player, payload.kind(), payload.yaw(), payload.pitch());
        });
        registrar.playToServer(CrystalAbsorbPayload.TYPE, CrystalAbsorbPayload.STREAM_CODEC, (payload, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) {
                com.intelligentevolution.crystal.CrystalService.request(player, payload.entityId(), payload.start());
            }
        });
        registrar.playToServer(UseAbilityPayload.TYPE, UseAbilityPayload.STREAM_CODEC, (payload, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player) {
                com.intelligentevolution.skill.AbilityService.use(player, payload.slot(), payload.yaw(), payload.pitch());
            }
        });
        registrar.playToClient(AttackStatePayload.TYPE, AttackStatePayload.STREAM_CODEC,
                (payload, ctx) -> ClientPayloadHandler.handleAttackState(payload));
        registrar.playToClient(DebugTogglePayload.TYPE, DebugTogglePayload.STREAM_CODEC,
                (payload, ctx) -> ClientPayloadHandler.handleDebugToggle(payload));
        registrar.playToClient(SwordResourcesPayload.TYPE, SwordResourcesPayload.STREAM_CODEC,
                (payload, ctx) -> ClientPayloadHandler.handleResources(payload));
        registrar.playToClient(NotifyPayload.TYPE, NotifyPayload.STREAM_CODEC,
                (payload, ctx) -> ClientPayloadHandler.handleNotify(payload));
        registrar.playToClient(VfxEventPayload.TYPE, VfxEventPayload.STREAM_CODEC,
                (payload, ctx) -> ClientPayloadHandler.handleVfx(payload));
        registrar.playToClient(VfxDebugPayload.TYPE, VfxDebugPayload.STREAM_CODEC,
                (payload, ctx) -> ClientPayloadHandler.handleVfxDebug(payload));
        registrar.playToClient(HitConfirmedPayload.TYPE, HitConfirmedPayload.STREAM_CODEC,
                (payload, ctx) -> ClientPayloadHandler.handleHit(payload));
        registrar.playToClient(FxDebugPayload.TYPE, FxDebugPayload.STREAM_CODEC,
                (payload, ctx) -> ClientPayloadHandler.handleFxDebug(payload));
    }

    private IEPayloads() {}
}
