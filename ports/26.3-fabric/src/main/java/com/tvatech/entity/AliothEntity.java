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
 * Alioth, the living storm at the end of time.
 *
 * <p>A body only: {@code TheVoid} decides where it goes and whom it eats.</p>
 */
public class AliothEntity extends Entity {

    /** 0 while it only follows, 100 when it is about to bite. */
    private static final EntityDataAccessor<Integer> HUNGER =
            SynchedEntityData.defineId(AliothEntity.class, EntityDataSerializers.INT);

    public AliothEntity(EntityType<AliothEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
        setPermanentlyInvulnerable(true);
        setSilent(true);
        noPhysics = true;
    }

    /** Builds the registry type. Never spawns naturally and never saves to disk. */
    public static EntityType.Builder<AliothEntity> buildType() {
        return EntityType.Builder.of(AliothEntity::new, MobCategory.MISC)
                .sized(6.0F, 8.0F)
                .noSave()
                .noSummon()
                .fireImmune()
                .clientTrackingRange(12)
                .updateInterval(1);
    }

    public void setHunger(int hunger) {
        entityData.set(HUNGER, hunger);
    }

    public int hunger() {
        return entityData.get(HUNGER);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(HUNGER, 0);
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
