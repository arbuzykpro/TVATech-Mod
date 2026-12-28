package com.tvatech.entity;

import com.tvatech.system.TvaPortalStyle;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * The animated TVA portal: a short-lived, non-solid entity that carries the
 * doorway's look and animation state to every client.
 *
 * <p>No blocks are placed any more. The server owns the session (who goes
 * where, when it closes); this entity is only the visual body, synced through
 * entity data and drawn by {@code com.tvatech.client.TvaPortalRenderer} as a
 * glowing doorway that opens and closes with a configurable animation.</p>
 *
 * <p>Only the phase is synced. Each client counts the ticks within it for
 * itself, so the animation stays smooth however the packets arrive.</p>
 */
public class TvaPortalEntity extends Entity {

    /** 0 = opening, 1 = fully open, 2 = closing. */
    public static final byte PHASE_OPENING = 0;
    public static final byte PHASE_OPEN = 1;
    public static final byte PHASE_CLOSING = 2;

    private static final EntityDataAccessor<Integer> COLOR =
            SynchedEntityData.defineId(TvaPortalEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> OPEN_ANIM =
            SynchedEntityData.defineId(TvaPortalEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> CLOSE_ANIM =
            SynchedEntityData.defineId(TvaPortalEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Integer> OPEN_TICKS =
            SynchedEntityData.defineId(TvaPortalEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> CLOSE_TICKS =
            SynchedEntityData.defineId(TvaPortalEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> PHASE =
            SynchedEntityData.defineId(TvaPortalEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Float> PORTAL_WIDTH =
            SynchedEntityData.defineId(TvaPortalEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> PORTAL_HEIGHT =
            SynchedEntityData.defineId(TvaPortalEntity.class, EntityDataSerializers.FLOAT);

    /** True for a preview or an arrival portal, which drives its own animation. */
    private boolean preview;
    private int previewAge;
    /** Ticks it stands open between the two animations. */
    private int previewHold;

    /** The {@code tickCount} at which the current phase began. */
    private int phaseStart;

    public TvaPortalEntity(EntityType<TvaPortalEntity> type, Level level) {
        super(type, level);
        setNoGravity(true);
        setPermanentlyInvulnerable(true);
        setSilent(true);
    }

    /** Builds the registry type. Never spawns naturally and never saves to disk. */
    public static EntityType.Builder<TvaPortalEntity> buildType() {
        return EntityType.Builder.of(TvaPortalEntity::new, MobCategory.MISC)
                .sized(1.4F, 2.4F)
                .noSave()
                .noSummon()
                .fireImmune()
                .clientTrackingRange(96);
    }

    public static ResourceKey<EntityType<?>> key(String name) {
        return ResourceKey.create(Registries.ENTITY_TYPE,
                Identifier.fromNamespaceAndPath(com.tvatech.TVATech.MODID, name));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(COLOR, TvaPortalStyle.DEFAULT_COLOR);
        builder.define(OPEN_ANIM, (byte) TvaPortalStyle.IRIS);
        builder.define(CLOSE_ANIM, (byte) TvaPortalStyle.IRIS);
        builder.define(OPEN_TICKS, 14);
        builder.define(CLOSE_TICKS, 16);
        builder.define(PHASE, PHASE_OPENING);
        builder.define(PORTAL_WIDTH, 1.4F);
        builder.define(PORTAL_HEIGHT, 2.4F);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        // Ephemeral: a portal never survives a world save.
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        // Ephemeral: a portal never survives a world save.
    }

    /** Turns this entity into a standalone, non-travelling style preview. */
    public void startPreview() {
        playOnce(50);
    }

    /** Opens, stands for {@code hold} ticks, closes and is gone. */
    public void playOnce(int hold) {
        preview = true;
        previewHold = hold;
        previewAge = 0;
        setPhase(PHASE_OPENING);
    }

    /** For a door someone just walked out of: it already stands open. */
    public void skipOpening() {
        previewAge = openTicks();
        setPhase(PHASE_OPEN);
    }

    @Override
    public void tick() {
        super.tick();
        if (!preview || level().isClientSide()) {
            // A real doorway's animation is driven by its server session.
            return;
        }
        previewAge++;
        int open = openTicks();
        int close = closeTicks();
        int hold = previewHold;
        if (previewAge < open) {
            setPhase(PHASE_OPENING);
        } else if (previewAge < open + hold) {
            setPhase(PHASE_OPEN);
        } else if (previewAge < open + hold + close) {
            setPhase(PHASE_CLOSING);
        } else {
            discard();
        }
    }

    @Override
    public boolean hurtServer(net.minecraft.server.level.ServerLevel level,
                              net.minecraft.world.damagesource.DamageSource source,
                              float amount) {
        return false;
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

    /** Applies a snapshot of the current portal style when the door first opens. */
    public void configure(int color, int openAnim, int closeAnim,
                          int openTicks, int closeTicks, float width, float height) {
        entityData.set(COLOR, color & 0xFFFFFF);
        entityData.set(OPEN_ANIM, (byte) openAnim);
        entityData.set(CLOSE_ANIM, (byte) closeAnim);
        entityData.set(OPEN_TICKS, openTicks);
        entityData.set(CLOSE_TICKS, closeTicks);
        entityData.set(PORTAL_WIDTH, width);
        entityData.set(PORTAL_HEIGHT, height);
        setPhase(PHASE_OPENING);
    }

    public void setPhase(byte phase) {
        entityData.set(PHASE, phase);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (PHASE.equals(key)) {
            phaseStart = tickCount;
        }
    }

    public int portalColor() {
        return entityData.get(COLOR);
    }

    public int openAnim() {
        return entityData.get(OPEN_ANIM) & 0xFF;
    }

    public int closeAnim() {
        return entityData.get(CLOSE_ANIM) & 0xFF;
    }

    public int openTicks() {
        return Math.max(1, entityData.get(OPEN_TICKS));
    }

    public int closeTicks() {
        return Math.max(1, entityData.get(CLOSE_TICKS));
    }

    public byte phase() {
        return entityData.get(PHASE);
    }

    /** Ticks since the current phase began, as seen by this side. */
    public int phaseAge() {
        return tickCount - phaseStart;
    }

    public float portalWidth() {
        return entityData.get(PORTAL_WIDTH);
    }

    public float portalHeight() {
        return entityData.get(PORTAL_HEIGHT);
    }
}
