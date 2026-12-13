package com.intelligentevolution.command;

import com.intelligentevolution.combat.SwordCombat;
import com.intelligentevolution.config.IEConfig;
import com.intelligentevolution.registry.IEAttachments;
import com.intelligentevolution.resonance.ResonanceService;
import com.intelligentevolution.skill.AbilityService;
import com.intelligentevolution.sword.SwordData;
import com.intelligentevolution.sword.SwordForm;
import com.intelligentevolution.sword.SwordFormRules;
import com.intelligentevolution.sword.SwordFormService;
import com.intelligentevolution.sword.flight.FlightGuard;
import com.intelligentevolution.sword.resources.SwordResources;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Keeps the real owner's progression and inventory recoverable even if a lab world autosaves. */
public record LabSnapshot(SwordData data, SwordForm form, boolean wielder, ListTag inventory, int selected) {
    public static void register(IEventBus bus) {
        bus.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) restore(p);
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) close(p);
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) close(p);
        });
        bus.addListener((PlayerTickEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p && p.hasData(IEAttachments.LAB_BACKUP) && !allowed(p)) close(p);
        });
        bus.addListener((ServerStoppingEvent e) -> e.getServer().getPlayerList().getPlayers().forEach(LabSnapshot::close));
    }

    public static boolean allowed(ServerPlayer player) {
        return player.hasPermissions(2) && player.gameMode.isCreative()
                && (!player.server.isDedicatedServer() || IEConfig.DEDICATED_DEBUG_TOOLS.get());
    }

    public static LabSnapshot capture(ServerPlayer player) {
        return new LabSnapshot(SwordFormService.data(player).copy(), SwordFormService.form(player),
                player.getData(IEAttachments.WIELDER), player.getInventory().save(new ListTag()), player.getInventory().selected);
    }

    public static void begin(ServerPlayer player) {
        if (player.hasData(IEAttachments.LAB_BACKUP)) return;
        LabSnapshot saved = capture(player);
        CompoundTag tag = new CompoundTag();
        tag.put("data", SwordData.CODEC.encodeStart(NbtOps.INSTANCE, saved.data).getOrThrow());
        tag.put("form", SwordForm.CODEC.encodeStart(NbtOps.INSTANCE, saved.form).getOrThrow());
        tag.putBoolean("wielder", saved.wielder);
        tag.put("inventory", saved.inventory);
        tag.putInt("selected", saved.selected);
        player.setData(IEAttachments.LAB_BACKUP, tag);
    }

    public void apply(ServerPlayer player) {
        ResonanceService.clearSession(player);
        SwordCombat.interrupt(player);
        AbilityService.interrupt(player);
        player.removeData(IEAttachments.ABILITY_STATE);
        player.removeData(IEAttachments.ABILITY_VISUALS);
        player.removeData(IEAttachments.SWORD_RESOURCES);
        player.setData(IEAttachments.WIELDER, wielder);
        player.setData(IEAttachments.SWORD_FORM, form);
        player.setData(IEAttachments.SWORD_DATA, data.copy());
        player.getInventory().load(inventory.copy());
        player.getInventory().selected = selected;
        player.inventoryMenu.broadcastFullState();
        FlightGuard.allowTeleport(player);
        SwordFormRules.reconcile(player);
        SwordResources.sendNow(player);
    }

    public static void close(ServerPlayer player) {
        com.intelligentevolution.resonance.SoloPartner.remove(player);
        restore(player);
    }

    public static boolean restore(ServerPlayer player) {
        if (!player.hasData(IEAttachments.LAB_BACKUP)) return false;
        CompoundTag tag = player.getData(IEAttachments.LAB_BACKUP);
        var savedData = SwordData.CODEC.parse(NbtOps.INSTANCE, tag.getCompound("data")).getOrThrow();
        var savedForm = SwordForm.CODEC.parse(NbtOps.INSTANCE, tag.getCompound("form")).getOrThrow();
        new LabSnapshot(savedData, savedForm, tag.getBoolean("wielder"), tag.getList("inventory", 10),
                tag.getInt("selected")).apply(player);
        player.removeData(IEAttachments.LAB_BACKUP);
        com.intelligentevolution.network.IENet.send(player, new com.intelligentevolution.network.DebugTogglePayload(
                com.intelligentevolution.network.DebugTogglePayload.SKILL_TREE, false));
        return true;
    }
}
