package com.intelligentevolution.crystal;

import com.intelligentevolution.config.IEConfig;
import com.intelligentevolution.registry.IEAttachments;
import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobSpawnType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Anti-farming: mobs from spawners, trial spawners or breeding are marked at spawn and never drop crystals; per player
 * and mob type, kills inside a rolling window beyond {@code farmMaxPerWindow} give weaker crystals (potency halves per
 * extra kill), and below {@link #MIN_POTENCY} none at all. The kill history is saved with the player, so relogging
 * does not reset it.
 */
public final class FarmGuard {
    public static final float MIN_POTENCY = 0.12f;

    /** Kill times (game time) per mob type. Saved with the player, never synced. */
    public static final class History {
        public static final Codec<History> CODEC = Codec.unboundedMap(ResourceLocation.CODEC, Codec.LONG.listOf())
                .xmap(History::new, History::snapshot);
        private final Map<ResourceLocation, LongArrayList> kills = new HashMap<>();

        public History() {}

        private History(Map<ResourceLocation, List<Long>> saved) {
            saved.forEach((k, v) -> kills.put(k, new LongArrayList(v)));
        }

        private Map<ResourceLocation, List<Long>> snapshot() {
            Map<ResourceLocation, List<Long>> m = new HashMap<>();
            kills.forEach((k, v) -> m.put(k, new ArrayList<>(v)));
            return m;
        }

        /** Kills of {@code type} within the window ending at {@code now}; drops older entries. */
        public int recent(ResourceLocation type, long now, long window) {
            LongArrayList list = kills.get(type);
            if (list == null) return 0;
            list.removeIf((long t) -> now - t >= window || t > now);
            return list.size();
        }

        public void record(ResourceLocation type, long now) {
            kills.computeIfAbsent(type, k -> new LongArrayList()).add(now);
        }
    }

    /** True if mobs spawned this way never drop crystals. */
    public static boolean excludedSpawn(MobSpawnType type) {
        return type == MobSpawnType.SPAWNER || type == MobSpawnType.TRIAL_SPAWNER || type == MobSpawnType.BREEDING;
    }

    public static void markNoCrystal(Entity mob) {
        mob.setData(IEAttachments.NO_CRYSTAL, true);
    }

    public static boolean noCrystal(Entity mob) {
        return IEConfig.FARM_GUARD.get() && mob.getData(IEAttachments.NO_CRYSTAL);
    }

    /** Potency for a crystal from this kill (call before {@link #recordKill}). */
    public static float potency(ServerPlayer player, ResourceLocation type) {
        if (!IEConfig.FARM_GUARD.get()) return 1f;
        long now = player.level().getGameTime();
        int recent = player.getData(IEAttachments.CRYSTAL_HISTORY).recent(type, now, IEConfig.FARM_WINDOW_SECONDS.get() * 20L);
        return potency(recent, IEConfig.FARM_MAX_PER_WINDOW.get());
    }

    /** Full value for the first {@code max} kills in the window, then halving per extra kill. */
    public static float potency(int recentKills, int max) {
        return recentKills < max ? 1f : (float) Math.pow(0.5, recentKills - max + 1);
    }

    public static void recordKill(ServerPlayer player, ResourceLocation type) {
        player.getData(IEAttachments.CRYSTAL_HISTORY).record(type, player.level().getGameTime());
    }

    private FarmGuard() {}
}
