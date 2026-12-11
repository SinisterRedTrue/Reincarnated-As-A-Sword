package com.intelligentevolution.crystal;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.intelligentevolution.IntelligentEvolution;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.EntityType;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Loads {@code data/<ns>/crystal_sources/*.json} on world load and /reload (server only). */
public final class CrystalSources extends SimpleJsonResourceReloadListener {
    public static final String DIRECTORY = "crystal_sources";
    private static volatile Map<ResourceLocation, CrystalSource> sources = Map.of();
    /** GameTests add fixed sources here; checked before the datapack ones. */
    private static final Map<ResourceLocation, CrystalSource> TEST_SOURCES = new HashMap<>();

    public CrystalSources() {
        super(new Gson(), DIRECTORY);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Map<ResourceLocation, CrystalSource> loaded = new LinkedHashMap<>();
        files.forEach((id, json) -> CrystalSource.CODEC.parse(JsonOps.INSTANCE, json)
                .resultOrPartial(err -> IntelligentEvolution.LOGGER.error("Bad crystal source {}: {}", id, err))
                .ifPresent(s -> loaded.put(id, s)));
        sources = Map.copyOf(loaded);
        IntelligentEvolution.LOGGER.info("Loaded {} crystal sources", loaded.size());
    }

    public static Map<ResourceLocation, CrystalSource> all() {
        return sources;
    }

    public static @Nullable CrystalSource get(@Nullable ResourceLocation id) {
        if (id == null) return null;
        CrystalSource test = TEST_SOURCES.get(id);
        return test != null ? test : sources.get(id);
    }

    /** Id of the best-matching source for a mob, or null if it gives no crystal. */
    public static @Nullable ResourceLocation match(EntityType<?> type, boolean charged) {
        ResourceLocation best = null;
        int bestScore = 0;
        for (var e : sources.entrySet()) {
            int s = e.getValue().specificity(type, charged);
            if (s > bestScore) {
                bestScore = s;
                best = e.getKey();
            }
        }
        return best;
    }

    public static void putForTest(ResourceLocation id, CrystalSource source) {
        TEST_SOURCES.put(id, source);
    }
}
