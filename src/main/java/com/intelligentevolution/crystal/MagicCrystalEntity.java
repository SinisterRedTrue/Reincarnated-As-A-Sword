package com.intelligentevolution.crystal;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.Optional;
import java.util.UUID;

/**
 * A magic crystal dropped by a mob a sword killed. Server-authoritative: it falls to the ground and rests; only its
 * claimant may shatter it for {@link #CLAIM_TICKS}, then any eligible blade. Untouched stones expire after
 * {@link #LIFETIME_TICKS}. The client draws the procedural stone while the server owns contact and rewards.
 * <p>
 * The server syncs rarity, colour, claimant, age, fracture time and the recipient of the released energy.
 */
public class MagicCrystalEntity extends Entity implements GeoEntity {
    public static final int LIFETIME_TICKS = 1200;
    public static final int CLAIM_TICKS = 200;
    /** Height of the crystal's visual centre above the entity position. */
    public static final double CENTRE_HEIGHT = 0.45;

    private static final EntityDataAccessor<Byte> RARITY = SynchedEntityData.defineId(MagicCrystalEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> COLOR = SynchedEntityData.defineId(MagicCrystalEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<UUID>> CLAIMANT = SynchedEntityData.defineId(MagicCrystalEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<Long> BORN = SynchedEntityData.defineId(MagicCrystalEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> ABSORBER = SynchedEntityData.defineId(MagicCrystalEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> ABSORB_START = SynchedEntityData.defineId(MagicCrystalEntity.class, EntityDataSerializers.LONG);

    /** Server only: the crystal_sources entry, the mob type it came from and the potency at the kill. */
    private @Nullable ResourceLocation sourceId;
    private @Nullable ResourceLocation mobType;
    private @Nullable UUID breaker;
    private long shatteredAt;
    private float potency = 1f;
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
    private final AnimatableInstanceCache animations = GeckoLibUtil.createInstanceCache(this);

    public MagicCrystalEntity(EntityType<? extends MagicCrystalEntity> type, Level level) {
        super(type, level);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(RARITY, (byte) 0);
        builder.define(COLOR, 0xB59CFF);
        builder.define(CLAIMANT, Optional.empty());
        builder.define(BORN, 0L);
        builder.define(ABSORBER, -1);
        builder.define(ABSORB_START, 0L);
    }

    /** Sets everything a freshly dropped crystal needs. */
    public void setup(ResourceLocation sourceId, ResourceLocation mobType, CrystalSource source, float potency, @Nullable UUID claimant) {
        this.sourceId = sourceId;
        this.mobType = mobType;
        this.potency = potency;
        entityData.set(RARITY, (byte) source.rarity().ordinal());
        entityData.set(COLOR, CrystalSource.color(source.affinity()));
        entityData.set(CLAIMANT, Optional.ofNullable(claimant));
        entityData.set(BORN, level().getGameTime());
    }

    public void setRarity(CrystalRarity rarity) {
        entityData.set(RARITY, (byte) rarity.ordinal());
    }

    public CrystalRarity rarity() {
        return CrystalRarity.byId(entityData.get(RARITY));
    }

    public int color() {
        return entityData.get(COLOR);
    }

    public Optional<UUID> claimant() {
        return entityData.get(CLAIMANT);
    }

    public long born() {
        return entityData.get(BORN);
    }

    public long age() {
        return level().getGameTime() - born();
    }

    /** Ticks until anyone may absorb it (0 = open). */
    public long claimLeft() {
        return claimant().isEmpty() ? 0 : Math.max(0, CLAIM_TICKS - age());
    }

    public boolean mayAbsorb(UUID player) {
        return claimLeft() == 0 || claimant().map(player::equals).orElse(true);
    }

    public int absorber() {
        return entityData.get(ABSORBER);
    }

    public long absorbStart() {
        return entityData.get(ABSORB_START);
    }

    /** 0..1 through the absorption (0 when nobody is absorbing). */
    public float absorbProgress(float partial) {
        if (absorbStart() == 0) return 0f;
        float t = level().getGameTime() - absorbStart() + partial;
        return Math.max(0f, Math.min(1f, t / CrystalService.ABSORB_TICKS));
    }

    boolean shattered() {
        return breaker != null;
    }

    @Nullable UUID breaker() {
        return breaker;
    }

    void startFracture(ServerPlayer player) {
        breaker = player.getUUID();
        shatteredAt = level().getGameTime();
        entityData.set(ABSORBER, player.getId());
        entityData.set(ABSORB_START, shatteredAt);
        setDeltaMovement(Vec3.ZERO);
    }

    void trackRecipient(@Nullable ServerPlayer player) {
        entityData.set(ABSORBER, player == null ? -1 : player.getId());
    }

    public @Nullable ResourceLocation sourceId() {
        return sourceId;
    }

    public @Nullable ResourceLocation mobType() {
        return mobType;
    }

    public float potency() {
        return potency;
    }

    public Vec3 centre() {
        return position().add(0, CENTRE_HEIGHT, 0);
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) return;
        if (shattered()) {
            CrystalService.tickFracture(this);
            return;
        }
        if (age() >= LIFETIME_TICKS) {
            discard();
            return;
        }
        if (isNoGravity() && getDeltaMovement().lengthSqr() < 1e-8) return;
        if (onGround() && getDeltaMovement().lengthSqr() < 1e-8) {
            if ((tickCount + getId()) % 12 != 0 || level().getBlockCollisions(this,
                    getBoundingBox().move(0, -0.07, 0)).iterator().hasNext()) return;
            setOnGround(false);
        }
        Vec3 v = getDeltaMovement();
        if (!onGround() && !isNoGravity()) v = v.add(0, -0.02, 0);
        move(MoverType.SELF, v);
        setDeltaMovement(onGround() ? Vec3.ZERO : v.scale(0.92));
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean canCollideWith(Entity other) {
        return false;
    }

    @Override
    public void push(Entity other) {}

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "core", 0, state -> state.setAndContinue(IDLE)));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return animations;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("source")) sourceId = ResourceLocation.tryParse(tag.getString("source"));
        if (tag.contains("mob")) mobType = ResourceLocation.tryParse(tag.getString("mob"));
        potency = tag.contains("potency") ? tag.getFloat("potency") : 1f;
        entityData.set(RARITY, tag.getByte("rarity"));
        entityData.set(COLOR, tag.contains("color") ? tag.getInt("color") : 0xB59CFF);
        entityData.set(CLAIMANT, tag.hasUUID("claimant") ? Optional.of(tag.getUUID("claimant")) : Optional.empty());
        // Saved as age so unloading the chunk does not use up the lifetime.
        entityData.set(BORN, level().getGameTime() - tag.getLong("age"));
        if (tag.hasUUID("breaker")) {
            breaker = tag.getUUID("breaker");
            shatteredAt = tag.getLong("shattered_at");
            entityData.set(ABSORB_START, shatteredAt);
        }
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        if (sourceId != null) tag.putString("source", sourceId.toString());
        if (mobType != null) tag.putString("mob", mobType.toString());
        tag.putFloat("potency", potency);
        tag.putByte("rarity", entityData.get(RARITY));
        tag.putInt("color", color());
        claimant().ifPresent(id -> tag.putUUID("claimant", id));
        tag.putLong("age", Math.max(0, age()));
        if (breaker != null) {
            tag.putUUID("breaker", breaker);
            tag.putLong("shattered_at", shatteredAt);
        }
    }
}
