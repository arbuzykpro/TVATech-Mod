package com.tvatech.entity;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;

/**
 * A branch of the timeline, growing out of the ground into the sky.
 *
 * <p>A body only: {@code NexusEvents} decides when it grows and when it is
 * put right.</p>
 */
public class BranchEntity extends Entity {

    /** 0 for a sprout, 100 when it reaches the red line. */
    private static final EntityDataAccessor<Integer> GROWTH =
            SynchedEntityData.defineId(BranchEntity.class, EntityDataSerializers.INT);
    /** 0 while it is wild, 100 when it has been put right. */
    private static final EntityDataAccessor<Integer> MENDED =
            SynchedEntityData.defineId(BranchEntity.class, EntityDataSerializers.INT);

    public BranchEntity(EntityType<BranchEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
        setPermanentlyInvulnerable(true);
        setSilent(true);
        noPhysics = true;
    }

    /** Builds the registry type. Never spawns naturally and never saves to disk. */
    public static EntityType.Builder<BranchEntity> buildType() {
        return EntityType.Builder.of(BranchEntity::new, MobCategory.MISC)
                .sized(1.0F, 2.0F)
                .noSave()
                .noSummon()
                .fireImmune()
                .clientTrackingRange(12)
                .updateInterval(5);
    }

    public void setGrowth(int growth) {
        entityData.set(GROWTH, growth);
    }

    public int growth() {
        return entityData.get(GROWTH);
    }

    public void setMended(int mended) {
        entityData.set(MENDED, mended);
    }

    public int mended() {
        return entityData.get(MENDED);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(GROWTH, 0);
        builder.define(MENDED, 0);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        // Never saved.
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        // Never saved.
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean canBeHitByProjectile() {
        return false;
    }
}
