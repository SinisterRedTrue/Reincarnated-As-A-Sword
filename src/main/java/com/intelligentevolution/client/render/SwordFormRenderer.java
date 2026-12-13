package com.intelligentevolution.client.render;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.sword.SwordFormRules;
import com.intelligentevolution.sword.SwordFormService;
import software.bernie.geckolib.model.GeoModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.model.DefaultedEntityGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.renderer.GeoReplacedEntityRenderer;
import software.bernie.geckolib.renderer.layer.AutoGlowingGeoLayer;
import software.bernie.geckolib.util.RenderUtil;

import com.intelligentevolution.client.combat.ClientCombat;
import com.intelligentevolution.combat.BladePose;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Draws a player in sword form. At rest the sword hovers centred in its hitbox, turned to the look yaw and leaning
 * tip-down; as it speeds up it swings tip-first along its path of travel (a quaternion blend between the two poses).
 * On top of the keyframed idle (roll sway, gem pulse) it adds procedural, frame-rate independent motion: a
 * world-space bob that fades with speed, banking into curves of the flight path, and smoothed pitch follow.
 * Velocity comes from the entity's position change, so remote players animate the same as the local one.
 * The model follows the player's public evolution stage ({@code sword_stage<n>}); the core gem, channels and runes glow
 * through each stage's glowmask (GeckoLib {@link AutoGlowingGeoLayer}).
 */
public class SwordFormRenderer extends GeoReplacedEntityRenderer<AbstractClientPlayer, SwordAnimatable> {
    /** Model is ~56 units long; 0.33 gives a ~1.15-block longsword next to a 1.8-block human. */
    public static final float MODEL_SCALE = 0.33f;
    /** Model-space Z of the sword's centre (tip -35.5 .. pommel end 20.4). */
    private static final float MODEL_CENTRE_Z = -7.5f;
    public static final float SHADOW_RADIUS = 0.3f;

    /** Blade angle from horizontal at level gaze; negative is tip down. */
    private static final float HOVER_LEAN = -70f;
    private static final float PITCH_FOLLOW = 0.5f;
    private static final float BOB_AMPLITUDE = 0.035f; // blocks
    private static final float BOB_PERIOD = 3.0f;       // seconds
    /** Speeds (blocks/tick) over which the pose blends from hover to tip-first. */
    private static final float TRAVEL_BLEND_START = 0.12f;
    private static final float TRAVEL_BLEND_FULL = 0.45f;
    /** Roll per degree/second of path curvature, at cruise speed. */
    private static final float BANK_PER_DEG_PER_SEC = 0.22f;
    private static final float MAX_BANK = 45f;
    /** Ticks over which an attack pose blends in from (and back out to) the flight pose. */
    private static final float ATTACK_BLEND_TICKS = 2.5f;

    /** Smoothed motion per rendered player. Client-only; weak keys so departed players are dropped. */
    private final Map<AbstractClientPlayer, Motion> motion = new WeakHashMap<>();
    private boolean heldPass;
    private float heldContactBlend;

    private static final class Motion {
        long lastNanos;
        float pitch;
        float roll;
        float speed;
        float travelYaw;
        float travelPitch;
        boolean initialised;
    }

    /** One model per evolution stage (see {@link SwordModels}); picked per rendered player. */
    private final GeoModel<SwordAnimatable>[] stageModels = SwordModels.create();

    public SwordFormRenderer(EntityRendererProvider.Context context) {
        super(context, new DefaultedEntityGeoModel<>(IntelligentEvolution.id("sword_stage1")), SwordAnimatable.INSTANCE);
        addRenderLayer(new AutoGlowingGeoLayer<>(this));
        this.shadowRadius = SHADOW_RADIUS;
    }

    /** The current player's stage model; the public {@code SwordForm.stage} decides, so everyone sees the same form. */
    @Override
    public GeoModel<SwordAnimatable> getGeoModel() {
        if (stageModels == null || this.currentEntity == null) return super.getGeoModel(); // during construction
        return stageModels[SwordModels.clamp(SwordFormService.form(this.currentEntity).stage()) - 1];
    }

    void renderHeld(AbstractClientPlayer sword, float partial, PoseStack stack, MultiBufferSource buffers, int light, float contactBlend) {
        heldPass = true;
        heldContactBlend = contactBlend;
        try {
            render(sword, 0, partial, stack, buffers, light);
        } finally {
            heldPass = false;
            heldContactBlend = 0f;
        }
    }

    @Override
    public void renderRecursively(PoseStack stack, SwordAnimatable animatable, GeoBone bone, RenderType type,
                                  MultiBufferSource buffers, VertexConsumer vertices, boolean rerender, float partial,
                                  int light, int overlay, int colour) {
        if (heldPass && !rerender && bone.getName().equals("blade")) {
            // Sample the blade after GeckoLib has applied the model's parent animation and scale.
            stack.pushPose();
            RenderUtil.prepMatrixForBone(stack, bone);
            var matrix = stack.last().pose();
            var centre = matrix.transformPosition(0f, 0f, BladePose.CENTRE_Z / 16f, new Vector3f());
            var rotation = matrix.getUnnormalizedRotation(new Quaternionf()).normalize();
            var scale = matrix.getScale(new Vector3f());
            var camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            BladeFrames.put(this.currentEntity, new BladeFrames.Frame(camera.add(centre.x, centre.y, centre.z),
                    rotation, scale.x, scale.z));
            stack.popPose();
        }
        if (heldPass && heldContactBlend > 0f && bone.getName().equals("sword")) {
            // Keep gem and guard animation, but the idle root roll must yield to the damage pose.
            float idleRoll = bone.getRotZ();
            bone.setRotZ(idleRoll * (1f - heldContactBlend));
            try {
                super.renderRecursively(stack, animatable, bone, type, buffers, vertices, rerender, partial, light, overlay, colour);
            } finally {
                bone.setRotZ(idleRoll);
            }
        } else {
            super.renderRecursively(stack, animatable, bone, type, buffers, vertices, rerender, partial, light, overlay, colour);
        }
    }

    @Override
    protected void applyRotations(SwordAnimatable animatable, PoseStack poseStack, float ageInTicks, float rotationYaw,
                                  float partialTick, float nativeScale) {
        AbstractClientPlayer player = this.currentEntity;
        if (heldPass) {
            float scale = MODEL_SCALE / nativeScale;
            poseStack.scale(scale, scale, scale);
            poseStack.translate(0, -0.01, -HeldSwordLayer.HILT_Z / 16f);
            return;
        }
        float yaw = player.getViewYRot(partialTick);
        Motion m = updateMotion(player, yaw, player.getViewXRot(partialTick));

        float travel = smoothstep(TRAVEL_BLEND_START, TRAVEL_BLEND_FULL, m.speed);
        float seconds = (player.tickCount + partialTick) / 20f;
        float bob = Mth.sin(seconds * Mth.TWO_PI / BOB_PERIOD) * BOB_AMPLITUDE * (1f - travel);

        // Model blade points to -Z. After the yaw turn local -Z is forward; Z roll banks; X +90 points the tip up.
        Quaternionf hover = new Quaternionf()
                .rotateY((180f - yaw) * Mth.DEG_TO_RAD)
                .rotateX((HOVER_LEAN - m.pitch * PITCH_FOLLOW) * Mth.DEG_TO_RAD);
        Quaternionf tipFirst = new Quaternionf()
                .rotateY((180f - m.travelYaw) * Mth.DEG_TO_RAD)
                .rotateZ(m.roll * Mth.DEG_TO_RAD)
                .rotateX(m.travelPitch * Mth.DEG_TO_RAD);

        Quaternionf rotation = hover.slerp(tipFirst, travel);
        Vector3f offset = new Vector3f(0, SwordFormRules.HEIGHT * 0.5f + bob, 0);

        // An attack takes over the pose; it starts and ends on the hover pose and blends in/out over a few ticks
        // so it also joins cleanly from the travel pose. Same BladePose the server's hitbox uses.
        ClientCombat.AttackView attack = ClientCombat.view(player, partialTick);
        if (attack != null) {
            BladePose pose = BladePose.of(attack.def(), attack.t(), attack.yaw(), attack.pitch());
            float total = attack.def().totalTicks();
            float w = smoothstep(0f, ATTACK_BLEND_TICKS, attack.t()) * (1f - smoothstep(total - ATTACK_BLEND_TICKS, total, attack.t()));
            rotation.slerp(pose.orientation(), w);
            offset.lerp(new Vector3f((float) pose.offset().x, (float) pose.offset().y, (float) pose.offset().z), w);
        }

        BladeFrames.put(player, player.getPosition(partialTick).add(offset.x, offset.y, offset.z), rotation);
        poseStack.translate(offset.x / nativeScale, offset.y / nativeScale, offset.z / nativeScale);
        poseStack.mulPose(rotation);
        poseStack.scale(MODEL_SCALE, MODEL_SCALE, MODEL_SCALE);
        poseStack.translate(0, 0, -MODEL_CENTRE_Z / 16f);
    }

    private Motion updateMotion(AbstractClientPlayer player, float yaw, float pitch) {
        Motion m = motion.computeIfAbsent(player, p -> new Motion());
        long now = Util.getNanos();
        if (!m.initialised) {
            m.initialised = true;
            m.lastNanos = now;
            m.pitch = pitch;
            m.travelYaw = yaw;
            return m;
        }
        float dt = Math.min((now - m.lastNanos) / 1.0e9f, 0.1f);
        if (dt < 1.0e-3f) return m; // drawn twice in one frame (e.g. inventory preview): keep state
        m.lastNanos = now;

        // Per-tick displacement: works for the local player and for interpolated remote players alike.
        Vec3 v = new Vec3(player.getX() - player.xo, player.getY() - player.yo, player.getZ() - player.zo);
        float speed = (float) v.length();
        m.speed = approach(m.speed, speed, 8f, dt);
        m.pitch = approach(m.pitch, pitch, 10f, dt);

        float targetRoll = 0f;
        if (speed > 0.05f) {
            float horizontal = (float) Math.sqrt(v.x * v.x + v.z * v.z);
            float heading = horizontal > 0.03f ? (float) (Mth.atan2(-v.x, v.z) * Mth.RAD_TO_DEG) : m.travelYaw;
            float headingDelta = Mth.wrapDegrees(heading - m.travelYaw);
            // travelYaw trails the heading with rate 8/s, so in a steady turn the lag times 8 is the turn rate (deg/s).
            float turnRate = headingDelta * 8f;
            float rawPitch = (float) (Mth.atan2(v.y, horizontal) * Mth.RAD_TO_DEG);
            m.travelYaw = Mth.wrapDegrees(m.travelYaw + headingDelta * (1f - (float) Math.exp(-8f * dt)));
            m.travelPitch = approach(m.travelPitch, rawPitch, 8f, dt);
            float cruiseFactor = Math.min(1f, speed / TRAVEL_BLEND_FULL);
            targetRoll = Mth.clamp(-turnRate * BANK_PER_DEG_PER_SEC * cruiseFactor, -MAX_BANK, MAX_BANK);
        } else {
            m.travelYaw = yaw; // so the next take-off starts from where the sword faces
            m.travelPitch = approach(m.travelPitch, HOVER_LEAN, 8f, dt);
        }
        m.roll = approach(m.roll, targetRoll, 6f, dt);
        return m;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Mth.clamp((x - edge0) / (edge1 - edge0), 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    /** Exponential smoothing toward a target at `rate` per second, independent of frame rate. */
    private static float approach(float current, float target, float rate, float dt) {
        return current + (target - current) * (1f - (float) Math.exp(-rate * dt));
    }
}
