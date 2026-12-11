package com.intelligentevolution.client.render;

import net.minecraft.world.entity.EntityType;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.constant.DataTickets;
import com.intelligentevolution.sword.SwordFormService;
import net.minecraft.world.entity.player.Player;
import software.bernie.geckolib.util.GeckoLibUtil;

/**
 * GeckoLib animatable standing in for a player in sword form. One shared instance; GeckoLib keeps separate
 * animation state per player via the entity id (it is a singleton animatable).
 */
public final class SwordAnimatable implements GeoReplacedEntity {
    public static final SwordAnimatable INSTANCE = new SwordAnimatable();

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    private SwordAnimatable() {}

    @Override
    public EntityType<?> getReplacingEntityType() {
        return EntityType.PLAYER;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // Each player's controller plays its own stage's idle (the entity is in the state's data).
        controllers.add(new AnimationController<>(this, "main", 4, state -> state.setAndContinue(SwordModels.idle(
                state.getData(DataTickets.ENTITY) instanceof Player p ? SwordFormService.form(p).stage() : 1))));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
