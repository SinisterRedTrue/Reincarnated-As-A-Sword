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
    /** Bumped in P11 (dev animation payloads removed) and for evolution (skill tree action payload). */
    public static final String PROTOCOL = "3";

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL);

        // ---------------------------------------------------------------- client → server (intent)
        registrar.playToServer(AttackInputPayload.TYPE, AttackInputPayload.STREAM_CODEC, (payload, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player && IENet.allowInput(player, IENet.Input.ATTACK)) {
                SwordCombat.onInput(player, payload.kind(), payload.yaw(), payload.pitch());
            }
        });
        registrar.playToServer(CrystalAbsorbPayload.TYPE, CrystalAbsorbPayload.STREAM_CODEC, (payload, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player && (!payload.start() || IENet.allowInput(player, IENet.Input.CRYSTAL))) {
                com.intelligentevolution.crystal.CrystalService.request(player, payload.entityId(), payload.start());
            }
        });
        registrar.playToServer(UseAbilityPayload.TYPE, UseAbilityPayload.STREAM_CODEC, (payload, ctx) -> {
            if (ctx.player() instanceof ServerPlayer player && IENet.allowInput(player, IENet.Input.ABILITY)) {
                com.intelligentevolution.skill.AbilityService.use(player, payload.slot(), payload.yaw(), payload.pitch());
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
    }

    private static <T extends CustomPacketPayload> void toClient(PayloadRegistrar registrar, CustomPacketPayload.Type<T> type,
                                                                 StreamCodec<? super RegistryFriendlyByteBuf, T> codec, IPayloadHandler<T> handler) {
        registrar.playToClient(type, codec, handler);
        IENet.codec(type, codec);
    }

    private IEPayloads() {}
}
