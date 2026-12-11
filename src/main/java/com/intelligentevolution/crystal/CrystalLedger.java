package com.intelligentevolution.crystal;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * World-wide record of absorbed crystal UUIDs (saved with the overworld). A crystal whose UUID is here is removed as
 * it joins a level, so a chunk saved before the absorption (crash, chunk reload, copied region) cannot bring it back.
 * Keeps the newest {@link #CAPACITY} entries.
 */
public final class CrystalLedger extends SavedData {
    public static final String NAME = "intelligent_evolution_crystals";
    static final int CAPACITY = 20000;
    private final LinkedHashMap<UUID, Long> consumed = new LinkedHashMap<>();

    public static CrystalLedger get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(new SavedData.Factory<>(CrystalLedger::new, CrystalLedger::load), NAME);
    }

    private static CrystalLedger load(CompoundTag tag, HolderLookup.Provider registries) {
        CrystalLedger ledger = new CrystalLedger();
        ListTag list = tag.getList("consumed", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag e = list.getCompound(i);
            if (e.hasUUID("id")) ledger.consumed.put(e.getUUID("id"), e.getLong("t"));
        }
        return ledger;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        consumed.forEach((id, t) -> {
            CompoundTag e = new CompoundTag();
            e.putUUID("id", id);
            e.putLong("t", t);
            list.add(e);
        });
        tag.put("consumed", list);
        return tag;
    }

    public boolean isConsumed(UUID id) {
        return consumed.containsKey(id);
    }

    /** Claims {@code id}; false if it was already consumed (then nothing may be granted). */
    public boolean consume(UUID id, long gameTime) {
        if (consumed.containsKey(id)) return false;
        consumed.put(id, gameTime);
        while (consumed.size() > CAPACITY) {
            UUID oldest = consumed.keySet().iterator().next();
            consumed.remove(oldest);
        }
        setDirty();
        return true;
    }
}
