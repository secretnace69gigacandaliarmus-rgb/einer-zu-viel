package de.nacedev.einerzuviel.presence;

import de.nacedev.einerzuviel.core.PlayerMind;
import de.nacedev.einerzuviel.core.Snapshot;
import de.nacedev.einerzuviel.core.logic.Dice;
import de.nacedev.einerzuviel.core.logic.Place;
import de.nacedev.einerzuviel.core.logic.PresenceBrain;
import de.nacedev.einerzuviel.core.logic.PresenceState;
import de.nacedev.einerzuviel.core.logic.Progress;
import de.nacedev.einerzuviel.memory.Trail;
import de.nacedev.einerzuviel.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Das Wesen, auch wenn man es nicht sieht. Es hat immer genau eine Position und muss Wege wirklich
 * zuruecklegen. Tiere, Kompass, Karte und Geraeusche zeigen alle auf diese eine Stelle.
 */
public final class Presence {
    /** Bloecke pro halber Sekunde. */
    private static final double SPEED = 3.4;
    private static final double ARRIVED = 5.0;
    private static final double LOST = 420.0;

    private PresenceState state = PresenceState.FAR;
    private int halfSeconds;
    private int thinkIn = 20;
    private int goalIn;
    private Vec3 pos;
    private Vec3 goal;
    private float irritation;
    private PresenceEntity body;
    /** Gestalt, die gerade ausblendet, und wann sie spaetestens weg sein muss. */
    private PresenceEntity fading;
    private long fadedAt;

    /** Alle 10 Ticks. @param busy eine Szene laeuft gerade und bestimmt, was es tut */
    public void tick(ServerPlayer player, PlayerMind mind, Snapshot now, Dice dice, boolean busy) {
        halfSeconds++;
        irritation = Math.max(0f, irritation - 0.0004f);
        if (fading != null && player.level().getGameTime() >= fadedAt) removeFading();
        if (busy) return;
        if (now.resting() && state != PresenceState.RESTS) {
            enter(PresenceState.RESTS);
        }
        if (--thinkIn <= 0) {
            thinkIn = dice.between(40, 90);
            PresenceState next = PresenceBrain.next(state, halfSeconds / 2, now.toSituation(mind.stage()), dice);
            if (next != state) enter(next);
        }
        if (state == PresenceState.RESTS) return;
        if (pos == null || pos.distanceTo(player.position()) > LOST) {
            pos = around(player, dice, 100, 150);
            goalIn = 0;
        }
        updateGoal(player, mind, now, dice);
        if (goal != null) {
            Vec3 way = goal.subtract(pos);
            double d = way.length();
            pos = d <= SPEED ? goal : pos.add(way.scale(SPEED / d));
        }
    }

    private void enter(PresenceState next) {
        state = next;
        halfSeconds = 0;
        goalIn = 0;
        if (next == PresenceState.RESTS) goal = null;
    }

    private void updateGoal(ServerPlayer player, PlayerMind mind, Snapshot now, Dice dice) {
        double dist = goal == null ? 0 : goal.distanceTo(player.position());
        goalIn--;
        switch (state) {
            case FAR -> {
                if (goal == null || goalIn <= 0 || dist > 200 || dist < 70) {
                    goal = around(player, dice, 90, 160);
                    goalIn = dice.between(100, 220);
                }
            }
            case WATCHES -> {
                if (goal == null || goalIn <= 0 || dist > 75 || dist < 20) {
                    goal = around(player, dice, 28, 58);
                    goalIn = dice.between(80, 160);
                }
            }
            case FOLLOWS -> {
                Trail.Step step = mind.trail.behind(15);
                goal = step != null ? step.pos() : behind(player, 15);
            }
            case IN_HOUSE -> {
                BlockPos home = mind.home.center();
                if (home == null) enter(PresenceState.FAR);
                else goal = Vec3.atBottomCenterOf(home);
            }
            case BELOW -> {
                if (goal == null || goalIn <= 0 || dist > 26) {
                    BlockPos home = mind.home.center();
                    if (now.place() == Place.HOME && home != null) {
                        goal = Vec3.atBottomCenterOf(home).add(0, -6, 0);
                    } else {
                        Vec3 rock = Spots.inRock(player, 11, 18, dice);
                        goal = rock != null ? rock : player.position().add(0, -8, 0);
                    }
                    goalIn = dice.between(40, 90);
                }
            }
            default -> {
            }
        }
    }

    private static Vec3 behind(ServerPlayer player, double d) {
        float r = player.getYRot() * Mth.DEG_TO_RAD;
        return player.position().add(Mth.sin(r) * d, 0, -Mth.cos(r) * d);
    }

    private static Vec3 around(ServerPlayer player, Dice dice, float min, float max) {
        float a = dice.between(0f, Mth.TWO_PI);
        float d = dice.between(min, max);
        int x = Mth.floor(player.getX() + Mth.cos(a) * d);
        int z = Mth.floor(player.getZ() + Mth.sin(a) * d);
        ServerLevel level = player.serverLevel();
        double y = level.hasChunk(x >> 4, z >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) : player.getY();
        return new Vec3(x + 0.5, y, z + 0.5);
    }

    // ------------------------------------------------------------------ Abfragen

    public PresenceState state() {
        return state;
    }

    public boolean here() {
        return state != PresenceState.RESTS && pos != null;
    }

    public boolean arrived() {
        return here() && goal != null && pos.distanceTo(goal) < ARRIVED;
    }

    @Nullable
    public Vec3 position() {
        return here() ? pos : null;
    }

    public float irritation() {
        return irritation;
    }

    /** Der Spieler jagt oder schlaegt es. Dann kommt es eher naeher. */
    public void irritate(float amount) {
        irritation = Mth.clamp(irritation + amount, 0f, 1f);
    }

    // ------------------------------------------------------------------ Eingriffe durch Szenen

    /** Eine Szene setzt es an einen bestimmten Ort. */
    public void force(PresenceState next, Vec3 where) {
        if (state != next) enter(next);
        pos = where;
        goal = where;
        goalIn = 60;
        thinkIn = Math.max(thinkIn, 30);
    }

    public void moveTo(Vec3 where) {
        pos = where;
    }

    public void rest() {
        enter(PresenceState.RESTS);
        thinkIn = 120;
    }

    /** Macht das Wesen fuer diesen Spieler sichtbar. */
    public PresenceEntity appear(ServerPlayer player, PlayerMind mind, Vec3 where, Dice dice) {
        dissolve(false);
        float reveal = Progress.reveal(mind.imitation);
        PresenceEntity e = new PresenceEntity(ModRegistry.PRESENCE.get(), player.level());
        e.bind(player, reveal, mind.stage() >= 4, dice.between(3f, 9f) * (dice.chance(0.5f) ? 1 : -1));
        e.moveTo(where.x, where.y, where.z, PresenceEntity.yawTo(where, player.position()), 0f);
        player.serverLevel().addFreshEntity(e);
        body = e;
        pos = where;
        return e;
    }

    /** @param fade sichtbar ausblenden statt sofort verschwinden */
    public void dissolve(boolean fade) {
        if (body != null && !body.isRemoved()) {
            if (fade) {
                removeFading();
                body.leave();
                fading = body;
                fadedAt = body.level().getGameTime() + 6;
            } else {
                body.discard();
            }
        }
        body = null;
    }

    private void removeFading() {
        if (fading != null && !fading.isRemoved()) fading.discard();
        fading = null;
    }

    /** Alles sofort weg, auch was gerade ausblendet (Tod, Abmeldung, anderer Ort). */
    public void clear() {
        dissolve(false);
        removeFading();
    }
}
