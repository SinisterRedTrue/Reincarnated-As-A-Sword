package com.intelligentevolution.client.render;

import com.intelligentevolution.combat.BladePose;
import com.intelligentevolution.client.ResonanceClient;
import com.intelligentevolution.resonance.HeldBladeMotion;
import com.intelligentevolution.sword.SwordFormService;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.zigythebird.playeranim.accessors.IAnimatedPlayer;
import com.zigythebird.playeranimcore.api.firstPerson.FirstPersonMode;
import com.zigythebird.playeranimcore.bones.PlayerAnimBone;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.PlayerItemInHandLayer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Replaces the main-hand draw while the carrier has a real Sword player mounted. */
public final class HeldSwordLayer extends PlayerItemInHandLayer<AbstractClientPlayer, PlayerModel<AbstractClientPlayer>> {
    public static final float HILT_Z = 9.5f;
    public static int firstPersonDraws, worldDraws;
    private final SwordFormRenderer swordRenderer;
    private final PlayerAnimBone leftItem = new PlayerAnimBone("left_item");
    private final PlayerAnimBone rightItem = new PlayerAnimBone("right_item");

    public HeldSwordLayer(PlayerRenderer playerRenderer, ItemInHandRenderer items, SwordFormRenderer swordRenderer) {
        super(playerRenderer, items);
        this.swordRenderer = swordRenderer;
    }

    public static @Nullable AbstractClientPlayer heldSword(Player carrier) {
        for (var passenger : carrier.getPassengers()) {
            if (passenger instanceof AbstractClientPlayer sword && SwordFormService.isSword(sword)) return sword;
        }
        return null;
    }

    @Override
    public void render(PoseStack stack, MultiBufferSource buffer, int light, AbstractClientPlayer carrier, float swing,
                       float swingAmount, float partial, float age, float yaw, float pitch) {
        AbstractClientPlayer sword = heldSword(carrier);
        if (sword == null) {
            super.render(stack, buffer, light, carrier, swing, swingAmount, partial, age, yaw, pitch);
            return;
        }
        HumanoidArm arm = carrier.getMainArm();
        HumanoidArm off = arm.getOpposite();
        boolean left = arm == HumanoidArm.LEFT;
        boolean firstPerson = FirstPersonMode.isFirstPersonPass() && Minecraft.getInstance().getCameraEntity() == carrier;
        renderArmWithItem(carrier, carrier.getOffhandItem(), left ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                : ItemDisplayContext.THIRD_PERSON_LEFT_HAND, off, stack, buffer, light);

        stack.pushPose();
        getParentModel().translateToHand(arm, stack);
        PlayerAnimBone item = left ? leftItem : rightItem;
        item.setToInitialPose();
        ((IAnimatedPlayer) carrier).playerAnimLib$getAnimManager().get3DTransform(item);
        stack.translate(item.getPosX() / 16f, -item.getPosY() / 16f, item.getPosZ() / 16f);
        stack.translate(left ? 0.045 : -0.045, 0.60, -0.10);
        stack.mulPose(Axis.XP.rotationDegrees(firstPerson ? 42 : -35));
        stack.mulPose(Axis.ZP.rotationDegrees(left ? 6 : -6));
        stack.mulPose(Axis.YP.rotation(item.getRotZ()));
        stack.mulPose(Axis.XP.rotation(-item.getRotX()));
        stack.mulPose(Axis.ZP.rotation(item.getRotY()));
        stack.scale(item.getScaleX(), item.getScaleY(), item.getScaleZ());

        ResonanceClient.HeldSwing swingPose = ResonanceClient.heldSwing(carrier);
        float contactBlend = swingPose == null ? 0f : HeldBladeMotion.contactBlend(swingPose.age(carrier, partial));
        if (contactBlend > 0f) {
            Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            alignContact(stack, camera, swingPose.pose(carrier, partial), contactBlend);
        }
        swordRenderer.renderHeld(sword, partial, stack, buffer, light, contactBlend);
        if (firstPerson) firstPersonDraws++;
        else worldDraws++;
        stack.popPose();
    }

    private static void alignContact(PoseStack stack, Vec3 camera, BladePose contact, float blend) {
        // The hand stack and the contact pose both use camera-relative world coordinates here.
        // Interpolate around the model's centre, then place the renderer's grip origin behind it.
        float centreZ = (BladePose.CENTRE_Z - HILT_Z) * BladePose.MODEL_SCALE / 16f;
        var transform = stack.last().pose();
        Vector3f centre = transform.transformPosition(0f, 0f, centreZ, new Vector3f())
                .lerp(contact.offset().subtract(camera).toVector3f(), blend);
        Quaternionf rotation = transform.getUnnormalizedRotation(new Quaternionf()).normalize()
                .slerp(contact.orientation(), blend);
        Vector3f scale = transform.getScale(new Vector3f()).lerp(new Vector3f(1f), blend);
        stack.setIdentity();
        stack.translate(centre.x, centre.y, centre.z);
        stack.mulPose(rotation);
        stack.scale(scale.x, scale.y, scale.z);
        stack.translate(0f, 0f, -centreZ);
    }
}
