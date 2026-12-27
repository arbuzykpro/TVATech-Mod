package com.tvatech.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;

import java.util.UUID;

/**
 * Stands in for a player who is being spaghettified, so everyone nearby sees it.
 *
 * <p>The same type also serves as the invisible camera the victim watches
 * from. Only who, and which side the crack is on, is synced; each client runs
 * the animation from the entity's own age.</p>
 */
public class NoodleEntity extends Entity {

    private static final EntityDataAccessor<Long> VICTIM_HIGH =
            SynchedEntityData.defineId(NoodleEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> VICTIM_LOW =
            SynchedEntityData.defineId(NoodleEntity.class, EntityDataSerializers.LONG);
    /** +1 when the crack opens to the victim's left, -1 to the right, 0 for the camera. */
    private static final EntityDataAccessor<Byte> SIDE =
            SynchedEntityData.defineId(NoodleEntity.class, EntityDataSerializers.BYTE);

    public NoodleEntity(EntityType<NoodleEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
        setInvulnerable(true);
        setSilent(true);
        noPhysics = true;
    }

    @Override
    protected float getEyeHeight(net.minecraft.world.entity.Pose pose, net.minecraft.world.entity.EntityDimensions size) {
        return 1.6F;
    }

    /** Builds the registry type. Never spawns naturally and never saves to disk. */
    public static EntityType.Builder<NoodleEntity> buildType() {
        return EntityType.Builder.of(NoodleEntity::new, MobCategory.MISC)
                .sized(0.6F, 1.8F)
                .noSave()
                .noSummon()
                .fireImmune()
                .clientTrackingRange(8);
    }

    public void configure(UUID victim, int side) {
        entityData.set(VICTIM_HIGH, victim.getMostSignificantBits());
        entityData.set(VICTIM_LOW, victim.getLeastSignificantBits());
        entityData.set(SIDE, (byte) side);
    }

    public UUID victim() {
        return new UUID(entityData.get(VICTIM_HIGH), entityData.get(VICTIM_LOW));
    }

    public int side() {
        return entityData.get(SIDE);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(VICTIM_HIGH, 0L);
        entityData.define(VICTIM_LOW, 0L);
        entityData.define(SIDE, (byte) 0);
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        // Never saved.
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        // Never saved.
    }

    @Override
    public boolean shouldBeSaved() {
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
