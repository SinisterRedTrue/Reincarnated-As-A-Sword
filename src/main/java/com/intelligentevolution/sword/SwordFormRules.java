package com.intelligentevolution.sword;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.registry.IEAttachments;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/**
 * What being a sword means mechanically. Runs on both sides where prediction matters (size, interaction),
 * server-authoritative where it counts (flight permission, block breaking, item tossing).
 * <p>
 * State is <b>reconciled every tick</b> from the {@link SwordForm} attachment rather than applied once, so login,
 * respawn, dimension change, gamemode change and revert all converge to the right state without special cases.
 */
public final class SwordFormRules {
    public static final float WIDTH = 0.6f;
    /** 0.9 keeps 1-block gaps passable while matching the ~1.1-block sword hovering tip-down. */
    public static final float HEIGHT = 0.9f;
    public static final float EYE_HEIGHT = 0.45f;
    public static final EntityDimensions DIMENSIONS = EntityDimensions.scalable(WIDTH, HEIGHT).withEyeHeight(EYE_HEIGHT);

    /** Blocks a sword can operate with "telekinetic touch" (doors, buttons, levers...). Data-driven tag. */
    public static final TagKey<Block> TELEKINETIC_INTERACTABLE =
            TagKey.create(Registries.BLOCK, IntelligentEvolution.id("telekinetic_interactable"));

    /** Vanilla {@code Abilities} default flying speed, restored on revert. */
    public static final float VANILLA_FLYING_SPEED = 0.05f;

    private static final ResourceLocation FLIGHT_MODIFIER = IntelligentEvolution.id("sword_form_flight");


    public static void register(IEventBus bus) {
        bus.addListener(SwordFormRules::onSize);
        bus.addListener(SwordFormRules::onPlayerTick);
        bus.addListener(SwordFormRules::onLeftClickBlock);
        bus.addListener(SwordFormRules::onBreakBlock);
        bus.addListener(SwordFormRules::onRightClickBlock);
        bus.addListener(SwordFormRules::onRightClickItem);
        bus.addListener(SwordFormRules::onEntityInteract);
        bus.addListener(SwordFormRules::onEntityInteractSpecific);
        bus.addListener(SwordFormRules::onAttackEntity);
        bus.addListener(SwordFormRules::onPickup);
        bus.addListener(SwordFormRules::onToss);
    }

    // ------------------------------------------------------------------ size

    private static void onSize(EntityEvent.Size event) {
        if (event.getEntity() instanceof Player player && SwordFormService.isSword(player)) {
            event.setNewSize(DIMENSIONS);
        }
    }

    // ------------------------------------------------------------------ per-tick reconciliation

    private static void onPlayerTick(PlayerTickEvent.Post event) {
        reconcile(event.getEntity());
    }

    /** Brings size and flight in line with the current form. Called every player tick; public for GameTests. */
    public static void reconcile(Player player) {
        boolean sword = SwordFormService.isSword(player);

        // Both sides: dimensions follow the form. refreshDimensions re-fires EntityEvent.Size. Tracked with an
        // unsaved per-object attachment: bbHeight is ambiguous (poses, scale attribute), and a map keyed by Player
        // breaks because Entity.equals compares ids, which client/server copies and respawned players share.
        if (player.getData(IEAttachments.SIZED_AS_SWORD) != sword) {
            player.setData(IEAttachments.SIZED_AS_SWORD, sword);
            player.refreshDimensions();
        }

        if (player instanceof ServerPlayer serverPlayer) {
            reconcileFlight(serverPlayer, sword);
            if (sword) {
                // A sword does not eat or breathe: hunger is frozen (not refilled) and air stays full.
                serverPlayer.getFoodData().setExhaustion(0f);
                serverPlayer.setAirSupply(serverPlayer.getMaxAirSupply());
            }
        }
    }

    /**
     * Sword flight rides on vanilla flight (no gravity, no fall damage, accepted by vanilla's movement checks) with
     * the vanilla flying speed set to 0, so vanilla input adds nothing and the client {@code FlightController}
     * supplies the whole velocity. The server only grants permission and checks speed ({@code FlightGuard}).
     */
    private static void reconcileFlight(ServerPlayer player, boolean sword) {
        AttributeInstance flight = player.getAttribute(NeoForgeMod.CREATIVE_FLIGHT);
        if (flight == null) return;
        boolean granted = flight.hasModifier(FLIGHT_MODIFIER);
        Abilities abilities = player.getAbilities();

        if (sword) {
            boolean changed = false;
            if (!granted) {
                flight.addTransientModifier(new AttributeModifier(FLIGHT_MODIFIER, 1.0, AttributeModifier.Operation.ADD_VALUE));
            }
            if (!abilities.flying) {
                abilities.flying = true; // swords never walk
                changed = true;
            }
            if (abilities.getFlyingSpeed() != 0f) {
                abilities.setFlyingSpeed(0f);
                changed = true;
            }
            if (changed || !granted) player.onUpdateAbilities();
        } else if (granted) {
            flight.removeModifier(FLIGHT_MODIFIER);
            abilities.setFlyingSpeed(VANILLA_FLYING_SPEED);
            if (!player.mayFly()) {
                abilities.flying = false;
                player.resetFallDistance();
                if (!player.onGround()) {
                    // Leaving sword form mid-air should not be a death sentence.
                    player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 100, 0, false, false, true));
                }
            }
            player.onUpdateAbilities();
        }
    }

    // ------------------------------------------------------------------ interaction lock

    private static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (SwordFormService.isSword(event.getEntity())) event.setCanceled(true);
    }

    private static void onBreakBlock(BlockEvent.BreakEvent event) {
        if (SwordFormService.isSword(event.getPlayer())) event.setCanceled(true);
    }

    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!SwordFormService.isSword(event.getEntity())) return;
        if (event.getLevel().getBlockState(event.getPos()).is(TELEKINETIC_INTERACTABLE)) {
            // Telekinetic touch: operate the block, never place or use the held item.
            event.setUseBlock(TriState.TRUE);
            event.setUseItem(TriState.FALSE);
        } else {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    private static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (SwordFormService.isSword(event.getEntity())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    private static void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (SwordFormService.isSword(event.getEntity())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    private static void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (SwordFormService.isSword(event.getEntity())) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
        }
    }

    /** Vanilla melee is disabled in sword form; the sword combat engine (Phase 6) replaces it. */
    private static void onAttackEntity(AttackEntityEvent event) {
        if (SwordFormService.isSword(event.getEntity())) event.setCanceled(true);
    }

    /** The inventory is frozen while a sword: no pickups. */
    private static void onPickup(ItemEntityPickupEvent.Pre event) {
        if (SwordFormService.isSword(event.getPlayer())) event.setCanPickup(TriState.FALSE);
    }

    /**
     * Tossing is blocked by putting the stack back. Cancelling alone would delete the items (see ItemTossEvent docs).
     * Whatever fits goes back into the inventory; any remainder still drops, so the item total never changes.
     */
    private static void onToss(ItemTossEvent event) {
        Player player = event.getPlayer();
        if (player.level().isClientSide() || !SwordFormService.isSword(player)) return;
        ItemStack remainder = event.getEntity().getItem().copy();
        player.getInventory().add(remainder); // shrinks `remainder` by what fit
        if (remainder.isEmpty()) {
            event.setCanceled(true);
        } else {
            event.getEntity().setItem(remainder);
        }
    }

    private SwordFormRules() {}
}
