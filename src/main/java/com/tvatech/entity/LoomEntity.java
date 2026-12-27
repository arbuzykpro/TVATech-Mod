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

/** The spinning rings and threads above a running Temporal Loom. */
public class LoomEntity extends Entity {

    /** How full the loom is, in percent. Above 100 it is about to go off. */
    private static final EntityDataAccessor<Integer> LOAD =
            SynchedEntityData.defineId(LoomEntity.class, EntityDataSerializers.INT);

    private int lastKept;

    public LoomEntity(EntityType<LoomEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
        setPermanentlyInvulnerable(true);
        setSilent(true);
        noPhysics = true;
    }

    /** Builds the registry type. Never spawns naturally and never saves to disk. */
    public static EntityType.Builder<LoomEntity> buildType() {
        return EntityType.Builder.of(LoomEntity::new, MobCategory.MISC)
                .sized(1.0F, 3.0F)
                .noSave()
                .noSummon()
                .fireImmune()
                .clientTrackingRange(6);
    }

    /** The loom below calls this every tick; without it the rings vanish. */
    public void keepAlive(int load) {
        entityData.set(LOAD, load);
        lastKept = tickCount;
    }

    public int load() {
        return entityData.get(LOAD);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide() && tickCount - lastKept > 5) {
            discard();
        }
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(LOAD, 0);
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
