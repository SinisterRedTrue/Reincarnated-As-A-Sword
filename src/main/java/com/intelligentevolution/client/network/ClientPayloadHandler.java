package com.intelligentevolution.client.network;

import com.intelligentevolution.client.hud.SystemNotifications;
import com.intelligentevolution.client.combat.ClientCombat;
import com.intelligentevolution.client.combat.CombatDebugRenderer;
import com.intelligentevolution.network.AttackStatePayload;
import com.intelligentevolution.network.DebugTogglePayload;
import com.intelligentevolution.network.NotifyPayload;
import com.intelligentevolution.network.SwordResourcesPayload;
import com.intelligentevolution.network.WielderAnimationPayload;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordFormService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;

/** Client-side packet handling. Only ever class-loaded on the physical client. */
public final class ClientPayloadHandler {
    /** Received-event counters (dev checks: the two-client test and the capture script). */
    public static int attackStates, vfxEvents, hitEvents;

    public static void handleWielderAnimation(WielderAnimationPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getEntity(payload.entityId()) instanceof AbstractClientPlayer player) {
            com.intelligentevolution.client.ResonanceClient.play(player, payload.clip(), payload.startTick(),
                    payload.yaw(), payload.pitch(), payload.eyeHeight());
        }
    }

    /** Owner-only resource update; applied to the client copy of the player's SwordData. */
    public static void handleResources(SwordResourcesPayload payload) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        SwordData data = SwordFormService.data(mc.player);
        data.setMana(payload.mana());
        data.setTelekinesis(payload.telekinesis());
        com.intelligentevolution.client.flight.FlightController.syncEndurance(payload.exhausted(), payload.unlimitedFlight());
    }

    public static void handleNotify(NotifyPayload payload) {
        SystemNotifications.push(payload.message());
    }

    public static void handleAttackState(AttackStatePayload payload) {
        attackStates++;
        ClientCombat.handleState(payload);
    }

    public static void handleDebugToggle(DebugTogglePayload payload) {
        if (DebugTogglePayload.HITBOXES.equals(payload.key())) CombatDebugRenderer.enabled = payload.enabled();
        if (DebugTogglePayload.SKILL_TREE.equals(payload.key()))
            com.intelligentevolution.client.screen.SwordScreen.enableDiagnostics(payload.enabled());
    }

    public static void handleVfx(com.intelligentevolution.network.VfxEventPayload payload) {
        vfxEvents++;
        com.intelligentevolution.client.ability.AbilityClient.onVfxEvent(payload);
        com.intelligentevolution.client.vfx.VfxLibrary.play(payload);
    }

    public static void handleVfxDebug(com.intelligentevolution.network.VfxDebugPayload payload) {
        com.intelligentevolution.client.vfx.VfxDebug.handle(payload);
    }

    public static void handleHit(com.intelligentevolution.network.HitConfirmedPayload payload) {
        hitEvents++;
        com.intelligentevolution.client.fx.HitFeedback.onHit(payload);
    }

    public static void handleFxDebug(com.intelligentevolution.network.FxDebugPayload payload) {
        com.intelligentevolution.client.fx.HitFeedback.onDebug(payload);
    }

    private ClientPayloadHandler() {}
}
