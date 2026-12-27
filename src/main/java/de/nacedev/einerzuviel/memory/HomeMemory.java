package de.nacedev.einerzuviel.memory;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Lernt, wo der Spieler wohnt. Das am meisten benutzte Bett ist der Mittelpunkt. Ohne Bett zaehlt die Stelle,
 * an der er am haeufigsten Tueren und Truhen benutzt.
 */
public final class HomeMemory {
    public enum Kind { BED, DOOR, CONTAINER, WORK }

    private static final class Used {
        Kind kind;
        int count;
        long last;
    }

    private static final int MAX_PLACES = 64;
    private static final double RADIUS = 14;
    private static final double HEIGHT = 9;
    private static final double FORGET_TICKS = 24000.0 * 12;

    private final Map<BlockPos, Used> places = new LinkedHashMap<>();
    private BlockPos center;
    private boolean fixed;

    public boolean known() {
        return center != null;
    }

    @Nullable
    public BlockPos center() {
        return center;
    }

    public double distance(Vec3 pos) {
        return center == null ? Double.MAX_VALUE : Math.sqrt(center.distToCenterSqr(pos));
    }

    public boolean contains(Vec3 pos) {
        if (center == null) return false;
        double dx = pos.x - center.getX() - 0.5;
        double dz = pos.z - center.getZ() - 0.5;
        return dx * dx + dz * dz <= RADIUS * RADIUS && Math.abs(pos.y - center.getY()) <= HEIGHT;
    }

    /** Von Hand festgelegt (Befehl). */
    public void fix(@Nullable BlockPos pos) {
        center = pos == null ? null : pos.immutable();
        fixed = pos != null;
    }

    public void use(Kind kind, BlockPos pos, long now) {
        Used u = places.computeIfAbsent(pos.immutable(), k -> new Used());
        u.kind = kind;
        u.count++;
        u.last = now;
        if (places.size() > MAX_PLACES) {
            places.entrySet().stream().min(Comparator.comparingDouble(e -> score(e.getValue(), now)))
                    .map(Map.Entry::getKey).ifPresent(places::remove);
        }
        recompute(now);
    }

    private static double score(Used u, long now) {
        return u.count * Math.exp(-(now - u.last) / FORGET_TICKS);
    }

    private void recompute(long now) {
        if (fixed) return;
        BlockPos best = null;
        double bestScore = 0;
        for (Map.Entry<BlockPos, Used> e : places.entrySet()) {
            if (e.getValue().kind != Kind.BED) continue;
            double s = score(e.getValue(), now);
            if (s > bestScore) {
                bestScore = s;
                best = e.getKey();
            }
        }
        if (best == null) {
            for (BlockPos p : places.keySet()) {
                double s = 0;
                for (Map.Entry<BlockPos, Used> e : places.entrySet()) {
                    if (e.getKey().closerThan(p, 10)) s += score(e.getValue(), now);
                }
                if (s >= 5 && s > bestScore) {
                    bestScore = s;
                    best = p;
                }
            }
        }
        if (best != null) center = best;
    }

    private List<BlockPos> find(Kind kind) {
        List<Map.Entry<BlockPos, Used>> list = new ArrayList<>();
        for (Map.Entry<BlockPos, Used> e : places.entrySet()) {
            if (e.getValue().kind == kind && center != null && e.getKey().closerThan(center, 24)) list.add(e);
        }
        list.sort(Comparator.comparingInt((Map.Entry<BlockPos, Used> e) -> e.getValue().count).reversed());
        return list.stream().map(Map.Entry::getKey).toList();
    }

    /** Benutzte Tueren am Haus, haeufigste zuerst. Verschwundene werden vergessen. */
    public List<BlockPos> doors(ServerLevel level) {
        return existing(level, Kind.DOOR);
    }

    public List<BlockPos> containers(ServerLevel level) {
        return existing(level, Kind.CONTAINER);
    }

    private List<BlockPos> existing(ServerLevel level, Kind kind) {
        List<BlockPos> result = new ArrayList<>();
        for (BlockPos p : find(kind)) {
            if (!level.hasChunk(p.getX() >> 4, p.getZ() >> 4)) continue;
            BlockState s = level.getBlockState(p);
            boolean ok = kind == Kind.DOOR ? s.getBlock() instanceof DoorBlock
                    : s.getBlock() instanceof ChestBlock || s.getBlock() instanceof BarrelBlock;
            if (ok) result.add(p);
            else places.remove(p);
        }
        return result;
    }

    @Nullable
    public BlockPos bed(ServerLevel level) {
        if (center == null || !level.hasChunk(center.getX() >> 4, center.getZ() >> 4)) return null;
        return level.getBlockState(center).getBlock() instanceof BedBlock ? center : null;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (center != null) tag.putLong("Center", center.asLong());
        tag.putBoolean("Fixed", fixed);
        ListTag list = new ListTag();
        places.forEach((pos, u) -> {
            CompoundTag t = new CompoundTag();
            t.putLong("P", pos.asLong());
            t.putByte("K", (byte) u.kind.ordinal());
            t.putInt("N", u.count);
            t.putLong("L", u.last);
            list.add(t);
        });
        tag.put("Places", list);
        return tag;
    }

    public void load(CompoundTag tag) {
        center = tag.contains("Center") ? BlockPos.of(tag.getLong("Center")) : null;
        fixed = tag.getBoolean("Fixed");
        places.clear();
        ListTag list = tag.getList("Places", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag t = list.getCompound(i);
            Used u = new Used();
            u.kind = Kind.values()[Math.floorMod(t.getByte("K"), Kind.values().length)];
            u.count = t.getInt("N");
            u.last = t.getLong("L");
            places.put(BlockPos.of(t.getLong("P")), u);
        }
    }
}
