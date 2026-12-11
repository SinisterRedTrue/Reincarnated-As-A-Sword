package com.intelligentevolution.crystal;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/** Crystal rarity: picks the crystal's shape (one shard, a shard with side shards, a crown) and its size. */
public enum CrystalRarity implements StringRepresentable {
    COMMON("common", 1.0f),
    UNCOMMON("uncommon", 1.2f),
    RARE("rare", 1.45f);

    public static final Codec<CrystalRarity> CODEC = StringRepresentable.fromEnum(CrystalRarity::values);

    private final String name;
    public final float size;

    CrystalRarity(String name, float size) {
        this.name = name;
        this.size = size;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    public static CrystalRarity byId(int id) {
        CrystalRarity[] all = values();
        return all[Math.floorMod(id, all.length)];
    }

    public static CrystalRarity byName(String name) {
        for (CrystalRarity r : values()) if (r.name.equals(name)) return r;
        return COMMON;
    }
}
