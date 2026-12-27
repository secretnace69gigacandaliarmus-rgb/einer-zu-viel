package de.nacedev.einerzuviel.memory;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Zeichnet mit, was der Spieler zu Hause tut. Langes Herumstehen (offene Truhe, Pause) wird gekuerzt,
 * damit die Wiedergabe wie eine zusammenhaengende Runde wirkt.
 */
public final class RoutineRecorder {
    private static final int MAX_FRAMES = 320;
    private static final int MIN_FRAMES = 30;
    private static final double MIN_PATH = 6.0;
    private static final int MAX_PAUSE_FRAMES = 9;

    private final List<int[]> frames = new ArrayList<>();
    private final List<Routine.Event> events = new ArrayList<>();
    private BlockPos origin;
    private Vec3 lastPos;
    private double path;
    private int pause;

    /** Einmal pro Tick, solange der Spieler zu Hause ist. @return fertige Runde oder null */
    @Nullable
    public Routine tick(ServerPlayer player, long now) {
        if (now % Routine.FRAME_TICKS != 0) return null;
        Vec3 pos = player.position();
        if (origin == null) {
            origin = player.blockPosition();
            lastPos = pos;
        }
        double d = pos.distanceTo(lastPos);
        if (d > 6) {
            reset();
            return null;
        }
        pause = d < 0.02 ? pause + 1 : 0;
        if (pause > MAX_PAUSE_FRAMES || frames.isEmpty() && pause > 0) {
            return null;
        }
        path += d;
        lastPos = pos;
        frames.add(Routine.encode(origin, pos, player.getYRot(), player.isCrouching()));
        if (frames.size() >= MAX_FRAMES) {
            return finish();
        }
        return null;
    }

    public void act(Routine.Act act, BlockPos pos) {
        if (!frames.isEmpty()) {
            events.add(new Routine.Event(frames.size() - 1, act, pos.immutable()));
        }
    }

    /** Beendet die Aufnahme. Zu kurze oder ereignislose Runden werden verworfen. */
    @Nullable
    public Routine finish() {
        Routine result = null;
        if (frames.size() >= MIN_FRAMES && path >= MIN_PATH && events.size() >= 2) {
            int[] data = new int[frames.size() * 4];
            for (int i = 0; i < frames.size(); i++) {
                System.arraycopy(frames.get(i), 0, data, i * 4, 4);
            }
            result = new Routine(origin, data, List.copyOf(events));
        }
        reset();
        return result;
    }

    private void reset() {
        frames.clear();
        events.clear();
        origin = null;
        lastPos = null;
        path = 0;
        pause = 0;
    }
}
