package com.intelligentevolution.registry;

import com.intelligentevolution.IntelligentEvolution;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordForm;
import com.intelligentevolution.combat.Poise;
import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.sword.flight.FlightGuard;
import com.intelligentevolution.sword.resources.SwordResources;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.payload.SyncAttachmentsPayload;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/**
 * Player data attachments. Both survive death and are saved with the player.
 * <p>
 * NeoForge 21.1 syncs these automatically on login, respawn, dimension change, when another player starts tracking,
 * and on every {@code setData}/first {@code getData}. After mutating {@link SwordData} in place, call
 * {@code player.syncData(SWORD_DATA)} (see {@code SwordFormService.syncData}).
 */
public final class IEAttachments {
    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, IntelligentEvolution.MODID);

    /** Public cosmetic state: synced to everyone who can see the player. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<SwordForm>> SWORD_FORM =
            ATTACHMENT_TYPES.register("sword_form", () -> AttachmentType.builder(() -> SwordForm.HUMAN)
                    .serialize(SwordForm.CODEC)
                    .copyOnDeath()
                    .sync((holder, to) -> canReceive(to), SwordForm.STREAM_CODEC)
                    .build());

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Boolean>> WIELDER =
            ATTACHMENT_TYPES.register("wielder", () -> AttachmentType.builder(() -> Boolean.FALSE)
                    .serialize(com.mojang.serialization.Codec.BOOL).copyOnDeath().build());

    /** Recovery record for a Creative development session interrupted by a server shutdown or crash. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<net.minecraft.nbt.CompoundTag>> LAB_BACKUP =
            ATTACHMENT_TYPES.register("lab_backup", () -> AttachmentType.builder(() -> new net.minecraft.nbt.CompoundTag())
                    .serialize(net.minecraft.nbt.CompoundTag.CODEC).copyOnDeath().build());

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<com.intelligentevolution.resonance.ResonanceService.State>> RESONANCE =
            ATTACHMENT_TYPES.register("resonance", () ->
                    AttachmentType.builder(com.intelligentevolution.resonance.ResonanceService.State::new).build());

    /** Private progression: synced to the owning player only. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<SwordData>> SWORD_DATA =
            ATTACHMENT_TYPES.register("sword_data", () -> AttachmentType.builder(() -> new SwordData())
                    .serialize(SwordData.CODEC)
                    .copyOnDeath()
                    .sync((holder, to) -> holder == to && canReceive(to), SwordData.STREAM_CODEC)
                    .build());

    /**
     * Runtime-only: which form this entity object's dimensions were last refreshed for. Not saved, not synced, not
     * copied, so a fresh object (respawn, client copy) starts false and re-sizes on its first tick.
     */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Boolean>> SIZED_AS_SWORD =
            ATTACHMENT_TYPES.register("sized_as_sword", () -> AttachmentType.builder(() -> Boolean.FALSE).build());

    /** Runtime-only server state of the flight speed check. Not saved or synced; fresh after respawn. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<FlightGuard.State>> FLIGHT_GUARD =
            ATTACHMENT_TYPES.register("flight_guard", () -> AttachmentType.builder(() -> new FlightGuard.State()).build());

    /** Runtime-only resource sync and regen state. Not saved or synced. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<SwordResources.State>> SWORD_RESOURCES =
            ATTACHMENT_TYPES.register("sword_resources", () -> AttachmentType.builder(() -> new SwordResources.State()).build());

    /** Runtime-only poise pool of any living entity (see {@link Poise}). */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Poise.State>> POISE =
            ATTACHMENT_TYPES.register("poise", () -> AttachmentType.builder(() -> new Poise.State()).build());

    /** Runtime-only attack state of a sword player (see {@link SwordCombat}). */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<SwordCombat.State>> COMBAT =
            ATTACHMENT_TYPES.register("combat", () -> AttachmentType.builder(() -> new SwordCombat.State()).build());

    /** Public ability visuals (Flame Blade): runtime only, synced to everyone who can see the player. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<com.intelligentevolution.skill.AbilityVisuals>> ABILITY_VISUALS =
            ATTACHMENT_TYPES.register("ability_visuals", () -> AttachmentType.builder(() -> com.intelligentevolution.skill.AbilityVisuals.NONE)
                    .sync((holder, to) -> canReceive(to), com.intelligentevolution.skill.AbilityVisuals.STREAM_CODEC)
                    .build());

    /** Runtime-only server ability state (pending casts, burning trail, buff timer). */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<com.intelligentevolution.skill.AbilityService.State>> ABILITY_STATE =
            ATTACHMENT_TYPES.register("ability_state", () -> AttachmentType.builder(() -> new com.intelligentevolution.skill.AbilityService.State()).build());

    /** Runtime-only client → server input budgets (see {@code IENet.allowInput}). */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<com.intelligentevolution.network.IENet.InputBudget>> INPUT_BUDGET =
            ATTACHMENT_TYPES.register("input_budget", () -> AttachmentType.builder(() -> new com.intelligentevolution.network.IENet.InputBudget()).build());

    /** Mob marked at spawn (spawner, trial spawner, breeding): never drops a crystal. Saved with the mob. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Boolean>> NO_CRYSTAL =
            ATTACHMENT_TYPES.register("no_crystal", () -> AttachmentType.builder(() -> Boolean.FALSE)
                    .serialize(com.mojang.serialization.Codec.BOOL)
                    .build());

    /** Per-player crystal kill history for the farm guard. Saved, survives death, never synced. */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<com.intelligentevolution.crystal.FarmGuard.History>> CRYSTAL_HISTORY =
            ATTACHMENT_TYPES.register("crystal_history", () -> AttachmentType.builder(() -> new com.intelligentevolution.crystal.FarmGuard.History())
                    .serialize(com.intelligentevolution.crystal.FarmGuard.History.CODEC)
                    .copyOnDeath()
                    .build());

    /**
     * Only send to connections that negotiated NeoForge's attachment channel. Without this, sync throws for
     * GameTest mock players (and any connection still mid-handshake).
     */
    private static boolean canReceive(ServerPlayer to) {
        return to.connection != null && to.connection.hasChannel(SyncAttachmentsPayload.TYPE);
    }

    private IEAttachments() {}
}
