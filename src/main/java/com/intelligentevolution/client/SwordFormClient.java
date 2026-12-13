package com.intelligentevolution.client;

import com.intelligentevolution.client.flight.FlightController;
import com.intelligentevolution.client.render.SwordFormRenderer;
import com.intelligentevolution.client.render.HeldSwordLayer;
import com.intelligentevolution.config.IEClientConfig;
import com.intelligentevolution.sword.SwordFormService;
import net.minecraft.client.Camera;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.layers.PlayerItemInHandLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.CalculateDetachedCameraDistanceEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ComputeFovModifierEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Client presentation of sword form: swaps the player model for the sword, hides the first-person hand and gives
 * the local player a chase camera. Purely visual; all rules live server-side in {@code SwordFormRules}.
 */
public final class SwordFormClient {
    /** Chase distance in blocks at rest (vanilla third person is 4); pulls back by up to CHASE_PULLBACK at boost. */
    public static final float CHASE_DISTANCE = 3.0f;
    public static final float CHASE_PULLBACK = 1.0f;
    /** Camera height above the sword's eye at rest, and extra at full boost (blocks). */
    public static final float CHASE_LIFT = 0.55f;
    public static final float CHASE_LIFT_AT_SPEED = 0.45f;
    /** FOV multiplier added at full boost speed (before config scaling). */
    public static final float MAX_FOV_WIDENING = 0.15f;

    /** Dev capture only: overrides the chase distance for close-up screenshots. Null in normal play. */
    @Nullable public static Float debugChaseDistance;

    /** Vanilla PlayerRenderer shadow radius (PlayerRenderer constructor passes 0.5). */
    private static final float PLAYER_SHADOW_RADIUS = 0.5f;

    @Nullable private static SwordFormRenderer renderer;

    /** Camera mode to restore on revert; null while the local player is human. */
    @Nullable private static CameraType cameraBeforeSword;

    public static void registerModEvents(IEventBus modBus) {
        modBus.addListener(SwordFormClient::onAddLayers);
    }

    public static void registerGameEvents(IEventBus gameBus) {
        gameBus.addListener(SwordFormClient::onRenderPlayer);
        gameBus.addListener(SwordFormClient::onRenderHand);
        gameBus.addListener(SwordFormClient::onCameraDistance);
        gameBus.addListener(SwordFormClient::onFov);
        gameBus.addListener(SwordFormClient::onClientTick);
    }

    /** Fired on every resource reload with a fresh context, so the renderer always has current models. */
    private static void onAddLayers(EntityRenderersEvent.AddLayers event) {
        renderer = new SwordFormRenderer(event.getContext());
        for (var skin : event.getSkins()) {
            PlayerRenderer playerRenderer = event.getSkin(skin);
            if (playerRenderer == null) continue;
            playerRenderer.layers.replaceAll(layer -> layer.getClass() == PlayerItemInHandLayer.class
                    ? new HeldSwordLayer(playerRenderer, event.getContext().getItemInHandRenderer(), renderer) : layer);
        }
    }

    private static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        if (renderer == null || !(event.getEntity() instanceof AbstractClientPlayer player)) return;
        // The dispatcher draws the shadow after this event using the player renderer's radius, so set it per player.
        boolean sword = SwordFormService.isSword(player);
        event.getRenderer().shadowRadius = !sword ? PLAYER_SHADOW_RADIUS
                : player.getVehicle() instanceof AbstractClientPlayer ? 0f : SwordFormRenderer.SHADOW_RADIUS;
        if (!sword) return;
        event.setCanceled(true);
        if (player.getVehicle() instanceof AbstractClientPlayer carrier && HeldSwordLayer.heldSword(carrier) == player) return;
        float yaw = player.getViewYRot(event.getPartialTick());
        renderer.render(player, yaw, event.getPartialTick(), event.getPoseStack(), event.getMultiBufferSource(), event.getPackedLight());
    }

    private static void onRenderHand(RenderHandEvent event) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null && SwordFormService.isSword(player)) event.setCanceled(true);
    }

    private static void onCameraDistance(CalculateDetachedCameraDistanceEvent event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !SwordFormService.isSword(player)) return;
        if (debugChaseDistance != null) {
            event.setDistance(debugChaseDistance);
            return;
        }
        float speed = FlightController.speedFraction(mc.getTimer().getGameTimeDeltaPartialTick(true));
        liftCamera(event.getCamera(), player, CHASE_LIFT + CHASE_LIFT_AT_SPEED * speed);
        event.setDistance(CHASE_DISTANCE + CHASE_PULLBACK * speed * (float) motionScale());
    }

    /**
     * Raises the camera above the sword so a tip-first sword is seen from above rather than end-on. Runs while the
     * camera still sits at the eye, before vanilla clips and pulls it back, so vanilla's wall clipping works from
     * the raised point. The view direction is unchanged, so the crosshair still aims along the player's look.
     */
    private static void liftCamera(Camera camera, LocalPlayer player, float lift) {
        Vec3 from = camera.getPosition();
        Vec3 to = from.add(0, lift, 0);
        BlockHitResult hit = player.level().clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
        double allowed = hit.getType() == HitResult.Type.MISS ? lift : Math.max(0, hit.getLocation().y - from.y - 0.2);
        camera.setPosition(from.add(0, allowed, 0));
    }

    /**
     * Replaces vanilla's flying/sprint FOV with a speed-based widening. Scaled by the client config FOV setting
     * (and halved with reduced camera motion); vanilla's own FOV-effects slider still applies on top.
     */
    private static void onFov(ComputeFovModifierEvent event) {
        if (!(event.getPlayer() instanceof LocalPlayer player) || !SwordFormService.isSword(player)) return;
        float speed = FlightController.speedFraction(Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true));
        float scale = (float) (IEClientConfig.FOV_EFFECTS.get() * motionScale());
        event.setNewFovModifier(1.0f + MAX_FOV_WIDENING * speed * scale);
    }

    private static double motionScale() {
        return IEClientConfig.REDUCED_CAMERA_MOTION.get() ? 0.5 : 1.0;
    }

    /**
     * Switches to third person when the local player becomes a sword and restores the previous view on revert.
     * Only on the transition, so F5 still works while a sword.
     */
    private static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        boolean sword = player != null && SwordFormService.isSword(player);

        if (sword && cameraBeforeSword == null) {
            cameraBeforeSword = mc.options.getCameraType();
            if (cameraBeforeSword.isFirstPerson()) mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        } else if (!sword && cameraBeforeSword != null) {
            if (player != null) mc.options.setCameraType(cameraBeforeSword);
            cameraBeforeSword = null;
        }
    }

    private SwordFormClient() {}
}
