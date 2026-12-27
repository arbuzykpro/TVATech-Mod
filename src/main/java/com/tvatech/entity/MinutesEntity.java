package com.tvatech.entity;

import com.tvatech.system.MinutesAI;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

import java.util.Set;
import java.util.UUID;

/**
 * Miss Minutes, the body: a little clock-hologram that hovers at her agent's
 * right hand, bobs, faces them wherever they turn - and every few minutes
 * gets bored of the post and drifts off on a lazy orbit around them.
 *
 * <p>She is a projection tuned to one agent, so only her summoner ever
 * receives her tracking packets - to everyone else the server pretends she
 * does not exist. She collides with nothing, falls with no gravity, and
 * glides after her owner, teleporting if they get too far ahead.</p>
 *
 * <p>Right-clicking her makes her wave and chat; sneaking while doing it
 * sends her back to the Vault.</p>
 */
public class MinutesEntity extends Entity {

    public static final double SIDE_OFFSET = 1.35;
    public static final double HEIGHT_OFFSET = 1.55;

    private UUID ownerId;
    /** True when her agent just clicked her: the renderer plays the wave. */
    private int waveTicks;

    /** Synced so the client's copy of her plays the wave too. */
    private static final EntityDataAccessor<Boolean> DATA_WAVING =
            SynchedEntityData.defineId(MinutesEntity.class, EntityDataSerializers.BOOLEAN);

    // ------------------------------------------------------------------
    // Drifting: she is a projection, not a lamp. Every so often she leaves
    // the post at your hand and floats a lazy orbit around you instead.
    // ------------------------------------------------------------------

    /** Ticks between wander urges (6.5-20 s of standing to attention). */
    private static final int WANDER_MIN_GAP = 130;
    private static final int WANDER_MAX_GAP = 400;

    /** She never drifts farther than this from her agent, in blocks. */
    private static final double WANDER_MAX_RADIUS = 4.0;

    private double wanderRadius;
    private double wanderAngle;
    private double wanderHeight;
    private double wanderSpin;
    private int wanderTicksLeft;
    private int nextWanderIn = 100;

    public MinutesEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    public static EntityType.Builder<MinutesEntity> buildType() {
        return EntityType.Builder.<MinutesEntity>of(MinutesEntity::new, MobCategory.MISC)
                .sized(0.75F, 0.95F)
                .clientTrackingRange(6)
                .updateInterval(2)
                // A projection, not a mob: summoned again each time, never saved.
                .noSave();
    }

    public void setOwner(UUID id) {
        this.ownerId = id;
    }

    public UUID getOwnerId() {
        return ownerId;
    }

    public boolean isOwner(Player player) {
        return ownerId != null && ownerId.equals(player.getUUID());
    }

    /** The renderer plays a little arm-wave after her agent says hi. */
    public void wave() {
        this.waveTicks = 30;
        this.entityData.set(DATA_WAVING, true);
    }

    public boolean isWaving() {
        return this.entityData.get(DATA_WAVING);
    }

    // ==================================================================
    // Tracking: only her summoner can see her
    // ==================================================================

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        if (isOwner(player)) {
            super.startSeenByPlayer(player);
        } else {
            // The spawn bundle went out with the pairing packet before this
            // callback ever ran, so without this removal everyone nearby saw
            // a clock that answered to nobody else. An immediate remove
            // packet takes her off that player's screen: to them she never
            // was. (Their later position/data packets carry an unknown id
            // and are ignored by the client.)
            player.connection.send(
                    new net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket(this.getId()));
        }
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        if (isOwner(player)) {
            super.stopSeenByPlayer(player);
        }
    }

    // ==================================================================
    // Clicks: wave and chat, or sneak to send her home
    // ==================================================================

    @Override
    public InteractionResult interact(Player player, InteractionHand hand, Vec3 hitPos) {
        if (player instanceof ServerPlayer serverPlayer && isOwner(serverPlayer)) {
            if (player.isShiftKeyDown()) {
                MinutesAI.toggle(serverPlayer);
            } else {
                wave();
                MinutesAI.onClicked(serverPlayer);
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    // ==================================================================
    // Behaviour
    // ==================================================================

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            return;
        }
        if (!(level() instanceof ServerLevel serverLevel)) {
            return;
        }
        ServerPlayer owner = ownerId == null
                ? null : serverLevel.getServer().getPlayerList().getPlayer(ownerId);
        if (owner == null || owner.isDeadOrDying()) {
            discard();
            MinutesAI.onBodyGone(ownerId);
            return;
        }

        // Where she wants to be. Usually the post at her agent's right hand;
        // on a wander, a lazy orbit around them instead.
        double tx;
        double ty;
        double tz;
        double glide;
        if (wanderTicksLeft > 0) {
            wanderTicksLeft--;
            wanderAngle += wanderSpin;
            double dirX = Math.cos(wanderAngle);
            double dirZ = Math.sin(wanderAngle);
            tx = owner.getX() + dirX * wanderRadius;
            ty = owner.getY() + wanderHeight + Math.sin(tickCount * 0.07) * 0.15;
            tz = owner.getZ() + dirZ * wanderRadius;
            glide = 0.07;
        } else {
            // The spot she holds: the owner's right-hand side, above eye
            // height, with a slow bob riding on top.
            double yaw = Math.toRadians(owner.getYRot());
            double rightX = -Math.cos(yaw);
            double rightZ = -Math.sin(yaw);
            tx = owner.getX() + rightX * SIDE_OFFSET;
            ty = owner.getY() + HEIGHT_OFFSET + Math.sin(tickCount * 0.09) * 0.08;
            tz = owner.getZ() + rightZ * SIDE_OFFSET;
            glide = 0.12;
            if (--nextWanderIn <= 0) {
                startWander();
            }
        }

        if (!owner.level().equals(level())) {
            // Changing dimension would make a copy of her that the session does
            // not know. MinutesAI projects a new body next to the agent instead.
            discard();
            return;
        }
        if (distanceToSqr(tx, ty, tz) > 64.0) {
            // Left her far behind: jump to their side.
            teleportTo(serverLevel, tx, ty, tz, Set.of(), owner.getYRot(), 0.0F, true);
        } else if (distanceToSqr(tx, ty, tz) > 0.0025) {
            // Glide: a fraction of the way every tick, so the client's own
            // position smoothing turns it into a lazy hover.
            setPos(getX() + (tx - getX()) * glide,
                    getY() + (ty - getY()) * glide,
                    getZ() + (tz - getZ()) * glide);
        }

        // A projector's tell: the occasional mote drifting off her outline,
        // sent only to the agent she is tuned to.
        if (tickCount % 30 == 0) {
            serverLevel.sendParticles(owner, ParticleTypes.END_ROD, true, false,
                    getX(), getY() + 0.8, getZ(),
                    2, 0.25, 0.35, 0.25, 0.01);
        }

        // Face her agent.
        double dx = owner.getX() - getX();
        double dz = owner.getZ() - getZ();
        setYRot((float) (Math.toDegrees(Math.atan2(-dx, dz))));
        // yRotO set via setter not available; server broadcasts the rotation via position packet.
        if (waveTicks > 0 && --waveTicks == 0) {
            this.entityData.set(DATA_WAVING, false);
        }
    }

    /** Picks the next little trip: a ring around her agent, either way round. */
    private void startWander() {
        var random = level().getRandom();
        this.wanderRadius = 1.8 + random.nextDouble() * (WANDER_MAX_RADIUS - 1.8);
        this.wanderAngle = random.nextDouble() * Math.PI * 2.0;
        this.wanderHeight = 0.9 + random.nextDouble() * 1.6;
        this.wanderSpin = (random.nextBoolean() ? 1 : -1)
                * (0.015 + random.nextDouble() * 0.03);
        this.wanderTicksLeft = 60 + random.nextInt(120);
        this.nextWanderIn = WANDER_MIN_GAP + random.nextInt(WANDER_MAX_GAP - WANDER_MIN_GAP);
    }

    // ==================================================================
    // Plumbing
    // ==================================================================

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        // The wave is synced; her face animates from the world clock alone.
        builder.define(DATA_WAVING, false);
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
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isPickable() {
        // So the crosshair can reach her for the wave / dismiss clicks.
        return true;
    }

    @Override
    public boolean canBeCollidedWith(Entity other) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }
}
