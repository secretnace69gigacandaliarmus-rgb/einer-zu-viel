package de.nacedev.einerzuviel.memory;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.Iterator;

/**
 * Die Spur der letzten Minuten: jeder einzelne Schritt mit dem Block darunter und zweimal pro Sekunde
 * Ort und Blickrichtung. Daraus entstehen Schritte hinter dem Spieler und der Ort nach einem Aussetzer.
 */
public final class Trail {
    /** Strecke zwischen zwei Schrittgeraeuschen, wie im Original. */
    public static final double STRIDE = 1.67;

    public record Step(Vec3 pos, BlockState ground, long tick) {}

    public record Sample(Vec3 pos, float yaw, float pitch, long tick) {}

    private static final int MAX_STEPS = 160;
    private static final int MAX_SAMPLES = 260;

    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private final ArrayDeque<Sample> samples = new ArrayDeque<>();
    private Vec3 last;
    private double travelled;
    private int still;
    private int moving;
    private int totalSteps;

    public void tick(ServerPlayer player, long now) {
        Vec3 pos = player.position();
        if (last == null || last.distanceToSqr(pos) > 100) {
            // Teleport: die alte Spur gilt nicht mehr
            clear();
            last = pos;
        }
        double dx = pos.x - last.x;
        double dz = pos.z - last.z;
        double d = Math.sqrt(dx * dx + dz * dz);
        if (d < 0.004) {
            still++;
            if (still > 5) moving = 0;
        } else {
            still = 0;
            moving++;
        }
        if (player.onGround() && !player.isPassenger()) {
            travelled += d;
            if (travelled >= STRIDE) {
                travelled = 0;
                BlockPos below = player.getOnPos();
                BlockState ground = player.level().getBlockState(below);
                if (!ground.isAir()) {
                    steps.addLast(new Step(pos, ground, now));
                    totalSteps++;
                    if (steps.size() > MAX_STEPS) steps.removeFirst();
                }
            }
        }
        if (now % 10 == 0) {
            samples.addLast(new Sample(pos, player.getYRot(), player.getXRot(), now));
            if (samples.size() > MAX_SAMPLES) samples.removeFirst();
        }
        last = pos;
    }

    public void clear() {
        steps.clear();
        samples.clear();
        travelled = 0;
        still = 0;
        moving = 0;
    }

    public int stillTicks() {
        return still;
    }

    public int movingTicks() {
        return moving;
    }

    public int stepCount() {
        return steps.size();
    }

    public int takeTotalSteps() {
        int n = totalSteps;
        totalSteps = 0;
        return n;
    }

    /** Der Punkt auf der eigenen Spur, der so viele Bloecke Weg zurueckliegt. */
    @Nullable
    public Step behind(double pathLength) {
        double sum = 0;
        Vec3 prev = last;
        Step result = null;
        for (Iterator<Step> it = steps.descendingIterator(); it.hasNext(); ) {
            Step s = it.next();
            if (prev != null) sum += s.pos().distanceTo(prev);
            prev = s.pos();
            result = s;
            if (sum >= pathLength) return s;
        }
        return sum >= pathLength * 0.7 ? result : null;
    }

    /** Wo der Spieler vor so vielen Ticks war. */
    @Nullable
    public Sample ago(long now, int ticks) {
        Sample best = null;
        for (Sample s : samples) {
            if (now - s.tick() >= ticks) best = s;
            else break;
        }
        return best;
    }

    public Iterable<Sample> samplesOldestFirst() {
        return samples;
    }

    public Iterable<Step> stepsOldestFirst() {
        return steps;
    }
}
