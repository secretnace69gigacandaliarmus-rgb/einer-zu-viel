package de.nacedev.einerzuviel.memory;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** Eine aufgezeichnete Runde des Spielers durch sein Haus: Weg, Blick und jede Tuer oder Truhe. */
public final class Routine {
    public static final int FRAME_TICKS = 3;
    private static final double SCALE = 32.0;

    public enum Act { DOOR_OPEN, DOOR_CLOSE, CONTAINER_OPEN, CONTAINER_CLOSE, BED, WORK }

    public record Event(int frame, Act act, BlockPos pos) {}

    private final BlockPos origin;
    /** je Bild vier Werte: x, y, z (in 1/32 Bloecken ab origin) und Blickrichtung mal vier, Bit 0 = geduckt */
    private final int[] data;
    private final List<Event> events;

    Routine(BlockPos origin, int[] data, List<Event> events) {
        this.origin = origin;
        this.data = data;
        this.events = events;
    }

    static int[] encode(BlockPos origin, Vec3 pos, float yaw, boolean crouching) {
        int packedYaw = Math.round(Mth.positiveModulo(yaw, 360f) * 4f) << 1 | (crouching ? 1 : 0);
        return new int[]{
                (int) Math.round((pos.x - origin.getX()) * SCALE),
                (int) Math.round((pos.y - origin.getY()) * SCALE),
                (int) Math.round((pos.z - origin.getZ()) * SCALE), packedYaw};
    }

    public int frames() {
        return data.length / 4;
    }

    public int ticks() {
        return frames() * FRAME_TICKS;
    }

    public List<Event> events() {
        return events;
    }

    private Vec3 frame(int i) {
        int k = Mth.clamp(i, 0, frames() - 1) * 4;
        return new Vec3(origin.getX() + data[k] / SCALE, origin.getY() + data[k + 1] / SCALE, origin.getZ() + data[k + 2] / SCALE);
    }

    /** Position nach so vielen Ticks, zwischen den Bildern weich ueberblendet. */
    public Vec3 positionAt(int tick) {
        int i = tick / FRAME_TICKS;
        double t = (tick % FRAME_TICKS) / (double) FRAME_TICKS;
        return frame(i).lerp(frame(i + 1), t);
    }

    public float yawAt(int tick) {
        int k = Mth.clamp(tick / FRAME_TICKS, 0, frames() - 1) * 4;
        return (data[k + 3] >> 1) / 4f;
    }

    public boolean crouchingAt(int tick) {
        int k = Mth.clamp(tick / FRAME_TICKS, 0, frames() - 1) * 4;
        return (data[k + 3] & 1) != 0;
    }

    public Vec3 start() {
        return frame(0);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("Origin", origin.asLong());
        tag.putIntArray("Data", data);
        ListTag list = new ListTag();
        for (Event e : events) {
            CompoundTag t = new CompoundTag();
            t.putInt("F", e.frame());
            t.putByte("A", (byte) e.act().ordinal());
            t.putLong("P", e.pos().asLong());
            list.add(t);
        }
        tag.put("Events", list);
        return tag;
    }

    public static Routine load(CompoundTag tag) {
        List<Event> events = new ArrayList<>();
        ListTag list = tag.getList("Events", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            int act = Mth.clamp(t.getByte("A"), 0, Act.values().length - 1);
            events.add(new Event(t.getInt("F"), Act.values()[act], BlockPos.of(t.getLong("P"))));
        }
        return new Routine(BlockPos.of(tag.getLong("Origin")), tag.getIntArray("Data"), events);
    }
}
