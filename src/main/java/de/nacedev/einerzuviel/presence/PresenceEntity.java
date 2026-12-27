package de.nacedev.einerzuviel.presence;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Die sichtbare Gestalt. Sie wird nur an einen einzigen Spieler gesendet, hat keine Kollision, kann nicht
 * getroffen werden und denkt nicht selbst: Die laufende Szene bewegt sie. Meldet sich keine Szene mehr,
 * loest sie sich nach einer halben Sekunde auf, es bleibt also nie eine Gestalt haengen.
 */
public class PresenceEntity extends Entity {
    private static final EntityDataAccessor<Byte> FLAGS = SynchedEntityData.defineId(PresenceEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Float> REVEAL = SynchedEntityData.defineId(PresenceEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> TILT = SynchedEntityData.defineId(PresenceEntity.class, EntityDataSerializers.FLOAT);

    private static final int CROUCH = 1;
    private static final int STARE = 2;
    private static final int FACE = 4;
    private static final int LEAVING = 8;
    private static final int REACH = 16;

    // Server
    private ServerPlayer viewer;
    private int heartbeat = 20;

    // Client: weiche Bewegung und Laufanimation
    private int lerpSteps;
    private double lerpX;
    private double lerpY;
    private double lerpZ;
    private float lerpYaw;
    public float walk;
    public float walkO;
    public float walkSpeed;
    public float walkSpeedO;
    public float crouch;
    public float crouchO;
    public float reach;
    public float reachO;
    public float alpha = 1f;
    public float alphaO = 1f;

    public PresenceEntity(EntityType<? extends PresenceEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
        this.setSilent(true);
        this.setInvulnerable(true);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(FLAGS, (byte) STARE);
        entityData.define(REVEAL, 0f);
        entityData.define(TILT, 0f);
    }

    // ------------------------------------------------------------------ Steuerung durch die Szene (Server)

    public void bind(ServerPlayer player, float reveal, boolean face, float tilt) {
        this.viewer = player;
        entityData.set(REVEAL, reveal);
        entityData.set(TILT, tilt);
        setFlag(FACE, face);
    }

    @Nullable
    public ServerPlayer viewer() {
        return viewer;
    }

    public void keepAlive() {
        heartbeat = 10;
    }

    /** Bewegt die Gestalt. Der Koerper dreht sich in Laufrichtung, der Kopf bleibt beim Spieler. */
    public void place(Vec3 pos, float bodyYaw) {
        setPos(pos.x, pos.y, pos.z);
        setYRot(bodyYaw);
        keepAlive();
    }

    public void turnTo(Vec3 target) {
        setYRot(yawTo(position(), target));
    }

    public static float yawTo(Vec3 from, Vec3 to) {
        return (float) (Mth.atan2(to.z - from.z, to.x - from.x) * Mth.RAD_TO_DEG) - 90f;
    }

    private void setFlag(int bit, boolean on) {
        byte f = entityData.get(FLAGS);
        entityData.set(FLAGS, (byte) (on ? f | bit : f & ~bit));
    }

    private boolean flag(int bit) {
        return (entityData.get(FLAGS) & bit) != 0;
    }

    public void setCrouching(boolean on) {
        setFlag(CROUCH, on);
    }

    public boolean isDucked() {
        return flag(CROUCH);
    }

    public void setStaring(boolean on) {
        setFlag(STARE, on);
    }

    public boolean isStaring() {
        return flag(STARE);
    }

    /** Arm nach vorn, z. B. an einer Tuer oder Truhe. */
    public void setReaching(boolean on) {
        setFlag(REACH, on);
    }

    public boolean hasFace() {
        return flag(FACE);
    }

    /** Schnell ausblenden, falls die Gestalt vor den Augen des Spielers gehen muss. */
    public void leave() {
        setFlag(LEAVING, true);
        heartbeat = Math.min(heartbeat, 6);
    }

    public boolean isLeaving() {
        return flag(LEAVING);
    }

    public float reveal() {
        return entityData.get(REVEAL);
    }

    public float tilt() {
        return entityData.get(TILT);
    }

    // ------------------------------------------------------------------ Tick

    @Override
    public void tick() {
        if (level().isClientSide) {
            clientTick();
            return;
        }
        if (--heartbeat < 0 || viewer == null || viewer.isRemoved() || viewer.level() != level()) {
            discard();
        }
    }

    private void clientTick() {
        xo = getX();
        yo = getY();
        zo = getZ();
        yRotO = getYRot();
        if (lerpSteps > 0) {
            double t = 1.0 / lerpSteps;
            setPos(Mth.lerp(t, getX(), lerpX), Mth.lerp(t, getY(), lerpY), Mth.lerp(t, getZ(), lerpZ));
            setYRot(Mth.rotLerp((float) t, getYRot(), lerpYaw));
            lerpSteps--;
        }
        walkO = walk;
        walkSpeedO = walkSpeed;
        double dx = getX() - xo;
        double dz = getZ() - zo;
        float speed = Math.min(1f, (float) Math.sqrt(dx * dx + dz * dz) * 4f);
        walkSpeed += (speed - walkSpeed) * 0.4f;
        walk += walkSpeed;
        crouchO = crouch;
        crouch += ((isDucked() ? 1f : 0f) - crouch) * 0.6f;
        reachO = reach;
        reach += ((flag(REACH) ? 1f : 0f) - reach) * 0.45f;
        alphaO = alpha;
        if (isLeaving()) alpha = Math.max(0f, alpha - 0.3f);
    }

    @Override
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int steps, boolean teleport) {
        lerpX = x;
        lerpY = y;
        lerpZ = z;
        lerpYaw = yaw;
        lerpSteps = 3;
    }

    // ------------------------------------------------------------------ Nur ein Spieler sieht sie, niemand beruehrt sie

    @Override
    public boolean broadcastToPlayer(ServerPlayer player) {
        return viewer != null && viewer.getUUID().equals(player.getUUID());
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double distance) {
        return distance < 190.0 * 190.0;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    public boolean isIgnoringBlockTriggers() {
        return true;
    }

    @Override
    public PushReaction getPistonPushReaction() {
        return PushReaction.IGNORE;
    }

    @Override
    public boolean canChangeDimensions() {
        return false;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
