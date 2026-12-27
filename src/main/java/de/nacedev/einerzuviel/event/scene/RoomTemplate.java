package de.nacedev.einerzuviel.event.scene;

import de.nacedev.einerzuviel.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Vorlage des Schlafzimmers: elf mal fuenf mal elf Bloecke rund um das Bett. Aufgenommen wird nur, was zum Raum
 * gehoert (Luft, Einrichtung, Waende). Wertvolles wird durch das haeufigste Wandmaterial ersetzt. Ist der Raum
 * groesser, bekommt er am Rand der Vorlage eine Wand. Dann ist die Kopie eben etwas zu klein.
 */
public final class RoomTemplate {
    static final int R = 5;
    static final int DOWN = 1;
    static final int UP = 3;
    static final int W = R * 2 + 1;
    static final int H = DOWN + UP + 1;

    private RoomTemplate() {}

    static int index(int dx, int dy, int dz) {
        return ((dy + DOWN) * W + (dz + R)) * W + (dx + R);
    }

    private static boolean inside(int dx, int dy, int dz) {
        return Math.abs(dx) < R && Math.abs(dz) < R && dy >= 0 && dy < UP;
    }

    private static boolean passable(ServerLevel level, BlockPos p, BlockState s) {
        return s.getBlock() instanceof BedBlock || !(s.getBlock() instanceof DoorBlock) && !s.isCollisionShapeFullBlock(level, p) && !isPane(s);
    }

    private static boolean isPane(BlockState s) {
        return de.nacedev.einerzuviel.presence.Spots.isGlass(s);
    }

    /** @return Vorlage oder null, wenn es kein geschlossener Raum ist */
    @Nullable
    public static CompoundTag capture(ServerLevel level, BlockPos bed) {
        // 1) Innenraum: vom Bett aus fluten
        boolean[] interior = new boolean[W * H * W];
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(bed);
        interior[index(0, 0, 0)] = true;
        int count = 0;
        while (!queue.isEmpty()) {
            BlockPos p = queue.poll();
            count++;
            for (Direction d : Direction.values()) {
                BlockPos n = p.relative(d);
                int dx = n.getX() - bed.getX();
                int dy = n.getY() - bed.getY();
                int dz = n.getZ() - bed.getZ();
                if (!inside(dx, dy, dz) || interior[index(dx, dy, dz)]) continue;
                if (!passable(level, n, level.getBlockState(n))) continue;
                interior[index(dx, dy, dz)] = true;
                queue.add(n);
            }
        }
        if (count < 8) return null;

        // 2) haeufigstes kopierbares Wandmaterial
        Map<Block, Integer> walls = new HashMap<>();
        for (int i = 0; i < interior.length; i++) {
            if (interior[i]) continue;
            BlockPos p = pos(bed, i);
            BlockState s = level.getBlockState(p);
            if (touches(interior, i) && s.is(ModRegistry.COPYABLE) && s.isCollisionShapeFullBlock(level, p)) walls.merge(s.getBlock(), 1, Integer::sum);
        }
        BlockState wall = walls.entrySet().stream().max(Map.Entry.comparingByValue()).map(e -> e.getKey().defaultBlockState())
                .orElse(Blocks.OAK_PLANKS.defaultBlockState());

        // 3) Palette und Zellen. 0 = gehoert nicht zum Raum
        List<BlockState> palette = new ArrayList<>();
        int[] cells = new int[interior.length];
        for (int i = 0; i < cells.length; i++) {
            BlockPos p = pos(bed, i);
            BlockState s = level.getBlockState(p);
            BlockState copy;
            if (interior[i]) copy = s.isAir() || !s.is(ModRegistry.COPYABLE) ? Blocks.AIR.defaultBlockState() : s;
            else if (touches(interior, i)) copy = !passable(level, p, s) && (s.getBlock() instanceof DoorBlock || s.is(ModRegistry.COPYABLE)) ? s : wall;
            else continue;
            int k = palette.indexOf(copy);
            if (k < 0) {
                palette.add(copy);
                k = palette.size() - 1;
            }
            cells[i] = k + 1;
        }
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        palette.forEach(s -> list.add(NbtUtils.writeBlockState(s)));
        tag.put("Palette", list);
        tag.putIntArray("Cells", cells);
        tag.put("Wall", NbtUtils.writeBlockState(wall));
        return tag;
    }

    static BlockPos pos(BlockPos bed, int i) {
        int dx = i % W - R;
        int dz = i / W % W - R;
        int dy = i / (W * W) - DOWN;
        return bed.offset(dx, dy, dz);
    }

    private static boolean touches(boolean[] interior, int i) {
        int dx = i % W - R;
        int dz = i / W % W - R;
        int dy = i / (W * W) - DOWN;
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -1; z <= 1; z++) {
                    if (inside(dx + x, dy + y, dz + z) && interior[index(dx + x, dy + y, dz + z)]) return true;
                }
            }
        }
        return false;
    }

    static BlockState[] states(ServerLevel level, CompoundTag tag) {
        ListTag list = tag.getList("Palette", Tag.TAG_COMPOUND);
        BlockState[] palette = new BlockState[list.size()];
        for (int i = 0; i < palette.length; i++) {
            palette[i] = NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), list.getCompound(i));
        }
        int[] cells = tag.getIntArray("Cells");
        BlockState[] result = new BlockState[W * H * W];
        for (int i = 0; i < Math.min(cells.length, result.length); i++) {
            if (cells[i] > 0 && cells[i] <= palette.length) result[i] = palette[cells[i] - 1];
        }
        return result;
    }

    static BlockState wall(ServerLevel level, CompoundTag tag) {
        return NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), tag.getCompound("Wall"));
    }
}
