package com.tvatech.entity;

import com.tvatech.system.VariantHunts;
import java.util.UUID;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Everybody with two legs in this mod: the Authority's staff, and the variants
 * they are after.
 *
 * <p>A body only. {@code TvaStaff} and {@link VariantHunts} decide who is
 * where and what they do. Nobody is saved with the world: the staff is put
 * back whenever somebody visits, and a hunt is remembered by its hunter.</p>
 */
public class TvaPerson extends PathfinderMob {

    public static final int MINUTEMAN = 0;
    public static final int CLERK = 1;
    public static final int JUDGE = 2;
    public static final int MOBIUS = 3;
    /** From here on they are variants. */
    public static final int RUNNER = 4;
    public static final int BRUISER = 5;
    public static final int TRICKSTER = 6;
    /** A copy of a player, wearing that player's own face. */
    public static final int DOUBLE = 7;
    /** The one at the end of time. */
    public static final int REMAINS = 8;

    /** Ouroboros, repairs and advancement. */
    public static final int OB = 9;

    private static final int SITTING = 1;
    private static final int DAZED = 2;
    private static final int CUFFED = 4;
    private static final int ILLUSION = 8;
    private static final int EMPLOYED = 16;

    private static final EntityDataAccessor<Integer> ROLE =
            SynchedEntityData.defineId(TvaPerson.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LOOK =
            SynchedEntityData.defineId(TvaPerson.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> FLAGS =
            SynchedEntityData.defineId(TvaPerson.class, EntityDataSerializers.INT);
    /** Whose face a double wears. */
    private static final EntityDataAccessor<String> FACE =
            SynchedEntityData.defineId(TvaPerson.class, EntityDataSerializers.STRING);

    /** Server only: who is after this variant. */
    public UUID hunter;
    /** Server only: which line of theirs comes next. */
    public int chatter;

    public TvaPerson(EntityType<? extends TvaPerson> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    /** Builds the registry type. Never spawns naturally and never saves to disk. */
    public static EntityType.Builder<TvaPerson> buildType() {
        return EntityType.Builder.<TvaPerson>of(TvaPerson::new, MobCategory.MISC)
                .sized(0.6F, 1.8F)
                .noSave()
                .noSummon()
                .clientTrackingRange(8);
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 48.0)
                .add(Attributes.ATTACK_DAMAGE, 1.0);
    }

    /** They are steered from outside; all they do by themselves is swim. */
    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ROLE, CLERK);
        builder.define(LOOK, 0);
        builder.define(FLAGS, 0);
        builder.define(FACE, "");
    }

    // ------------------------------------------------------------------
    // Who they are
    // ------------------------------------------------------------------

    public void become(int role, int look, String face) {
        entityData.set(ROLE, role);
        entityData.set(LOOK, look);
        entityData.set(FACE, face);
    }

    public int role() {
        return entityData.get(ROLE);
    }

    public int look() {
        return entityData.get(LOOK);
    }

    public String face() {
        return entityData.get(FACE);
    }

    private boolean has(int flag) {
        return (entityData.get(FLAGS) & flag) != 0;
    }

    private void set(int flag, boolean on) {
        int now = entityData.get(FLAGS);
        entityData.set(FLAGS, on ? now | flag : now & ~flag);
    }

    public boolean isSitting() {
        return has(SITTING);
    }

    public void setSitting(boolean on) {
        set(SITTING, on);
    }

    /** Worn down: sits on the ground seeing stars, and can be collared. */
    public boolean isDazed() {
        return has(DAZED);
    }

    public void setDazed(boolean on) {
        set(DAZED, on);
    }

    public boolean isCuffed() {
        return has(CUFFED);
    }

    public void setCuffed(boolean on) {
        set(CUFFED, on);
    }

    /** A copy somebody made of themselves: gone at the first touch. */
    public boolean isIllusion() {
        return has(ILLUSION);
    }

    public void setIllusion(boolean on) {
        set(ILLUSION, on);
    }

    /** Works here, variant or not. */
    public boolean isStaff() {
        return role() < RUNNER || has(EMPLOYED);
    }

    public void setEmployed(boolean on) {
        set(EMPLOYED, on);
    }

    // ------------------------------------------------------------------
    // What can happen to them
    // ------------------------------------------------------------------

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            // The void, or /kill. Whoever still belongs somewhere is put back there.
            discard();
            return true;
        }
        if (isStaff() || isCuffed() || isDazed() || !VariantHunts.mayHurt(this, source)) {
            return false;
        }
        return super.hurtServer(level, source, amount);
    }

    /** A variant is wanted alive: the last blow knocks it down instead. */
    @Override
    public void setHealth(float health) {
        if (health < 1.0F && !level().isClientSide() && role() >= RUNNER) {
            super.setHealth(1.0F);
            VariantHunts.wornDown(this);
            return;
        }
        super.setHealth(health);
    }

    @Override
    public boolean isPushable() {
        return !isSitting() && !isStaff() && super.isPushable();
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected BodyRotationControl createBodyControl() {
        return new BodyRotationControl(this) {
            @Override
            public void clientTick() {
                if (isSitting()) {
                    // Only the head turns; the legs are under a desk.
                    yBodyRot = getYRot();
                    yHeadRot = Mth.rotateIfNecessary(yHeadRot, yBodyRot, 55.0F);
                } else {
                    super.clientTick();
                }
            }
        };
    }

    @Override
    public void readAdditionalSaveData(ValueInput input) {
        // Never saved.
    }

    @Override
    public void addAdditionalSaveData(ValueOutput output) {
        // Never saved.
    }
}
