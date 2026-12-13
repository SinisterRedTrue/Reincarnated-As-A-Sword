package com.intelligentevolution.network;

import com.intelligentevolution.client.network.ClientPayloadHandler;
import com.intelligentevolution.combat.SwordCombat;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadHandler;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * All payloads. Client → server ones carry intent only and are rate limited ({@link IENet#allowInput}); the server
 * validates everything else. Server → client ones are sent through {@link IENet}.
 */
public final class IEPayloads {
    public static final String PROTOCOL = "5";

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL);
        registrar.playToServer(com.intelligentevolution.resonance.ResonanceInput.TYPE,
                com.intelligentevolution.resonance.ResonanceInput.STREAM_CODEC, (payload, ctx) -> {
                    if (ctx.player() instanceof ServerPlayer player)
                        com.intelligentevolution.resonance.ResonanceService.input(player, payload);
                });
        registrar.playToClient(com.intelligentevolution.resonance.ResonanceStatus.TYPE,
                com.intelligentevolution.resonance.ResonanceStatus.STREAM_CODEC,
                (payload, ctx) -> com.intelligentevolution.client.ResonanceClient.receive(payload));
        registrar.playToClient(LaunchImpulsePayload.TYPE, LaunchImpulsePayload.STREAM_CODEC,
                (payload, ctx) -> com.intelligentevolution.client.flight.FlightController.launch(payload.velocity()));

        // ---------------------------------------------------------------- client → server (intent)
        registrar.playToServer(AttackInputPayload.TYPE, AttackInputPayload.STREAM_CODEC, (payload, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player && IENet.allowInput(player, IENet.Input.ATTACK)) {
                SwordCombat.onInput(player, payload.kind(), payload.yaw(), payload.pitch());
            }
        });
        registrar.playToServer(UseAbilityPayload.TYPE, UseAbilityPayload.STREAM_CODEC, (payload, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player && IENet.allowInput(player, IENet.Input.ABILITY)) {
                if (payload.combo()) com.intelligentevolution.skill.AbilityService.useCombo(player, payload.slot(), payload.yaw(), payload.pitch());
                else com.intelligentevolution.skill.AbilityService.use(player, payload.slot(), payload.yaw(), payload.pitch());
            }
        });

        registrar.playToServer(SkillTreeActionPayload.TYPE, SkillTreeActionPayload.STREAM_CODEC, (payload, ctx) -> {
            if (!(ctx.player() instanceof ServerPlayer player) || !IENet.allowInput(player, IENet.Input.MENU)) return;
            switch (payload.action()) {
                case UNLOCK -> payload.node().ifPresent(id -> com.intelligentevolution.evolution.EvolutionService.unlock(player, id));
                case EVOLVE -> com.intelligentevolution.evolution.EvolutionService.evolve(player);
                case MARK_SEEN -> com.intelligentevolution.evolution.EvolutionService.markSeen(player);
            }
        });

        // ---------------------------------------------------------------- server → client (events)
        // The lambda bodies only touch client classes when a packet arrives on a client, so this is server-safe.
        toClient(registrar, AttackStatePayload.TYPE, AttackStatePayload.STREAM_CODEC, (p, ctx) -> ClientPayloadHandler.handleAttackState(p));
        toClient(registrar, DebugTogglePayload.TYPE, DebugTogglePayload.STREAM_CODEC, (p, ctx) -> ClientPayloadHandler.handleDebugToggle(p));
        toClient(registrar, SwordResourcesPayload.TYPE, SwordResourcesPayload.STREAM_CODEC, (p, ctx) -> ClientPayloadHandler.handleResources(p));
        toClient(registrar, NotifyPayload.TYPE, NotifyPayload.STREAM_CODEC, (p, ctx) -> ClientPayloadHandler.handleNotify(p));
        toClient(registrar, VfxEventPayload.TYPE, VfxEventPayload.STREAM_CODEC, (p, ctx) -> ClientPayloadHandler.handleVfx(p));
        toClient(registrar, VfxDebugPayload.TYPE, VfxDebugPayload.STREAM_CODEC, (p, ctx) -> ClientPayloadHandler.handleVfxDebug(p));
        toClient(registrar, HitConfirmedPayload.TYPE, HitConfirmedPayload.STREAM_CODEC, (p, ctx) -> ClientPayloadHandler.handleHit(p));
        toClient(registrar, FxDebugPayload.TYPE, FxDebugPayload.STREAM_CODEC, (p, ctx) -> ClientPayloadHandler.handleFxDebug(p));
        toClient(registrar, WielderAnimationPayload.TYPE, WielderAnimationPayload.STREAM_CODEC,
                (p, ctx) -> ClientPayloadHandler.handleWielderAnimation(p));
        toClient(registrar, ComboStatePayload.TYPE, ComboStatePayload.STREAM_CODEC,
                (p, ctx) -> com.intelligentevolution.client.ability.AbilityClient.updateCombo(p));
        toClient(registrar, ImpactPreviewPayload.TYPE, ImpactPreviewPayload.STREAM_CODEC,
                (p, ctx) -> com.intelligentevolution.client.fx.HitFeedback.preview(p));
    }

    private static <T extends CustomPacketPayload> void toClient(PayloadRegistrar registrar, CustomPacketPayload.Type<T> type,
                                                                 StreamCodec<? super RegistryFriendlyByteBuf, T> codec, IPayloadHandler<T> handler) {
        registrar.playToClient(type, codec, handler);
        IENet.codec(type, codec);
    }

    private IEPayloads() {}
}
