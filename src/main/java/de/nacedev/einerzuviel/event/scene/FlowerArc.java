package de.nacedev.einerzuviel.event.scene;

import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.event.Scene;
import de.nacedev.einerzuviel.memory.Arcs;
import de.nacedev.einerzuviel.presence.Spots;
import de.nacedev.einerzuviel.util.WorldGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Die Blumenreihe laeuft ueber viele Tage: Jeden Tag steht eine Blume mehr, einen Schritt naeher an der Tuer.
 * Reisst der Spieler eine aus, kommen am naechsten Tag zwei. Am Ende ist die Reihe weg und eine Blume steht im Haus.
 */
public final class FlowerArc extends Scene {
    private static final int FIRST = 13;
    private static final int LAST = 2;
    private static final Map<Block, Block> POTS = Map.of(
            Blocks.OXEYE_DAISY, Blocks.POTTED_OXEYE_DAISY,
            Blocks.AZURE_BLUET, Blocks.POTTED_AZURE_BLUET,
            Blocks.WHITE_TULIP, Blocks.POTTED_WHITE_TULIP,
            Blocks.LILY_OF_THE_VALLEY, Blocks.POTTED_LILY_OF_THE_VALLEY,
            Blocks.CORNFLOWER, Blocks.POTTED_CORNFLOWER);

    public FlowerArc(Ctx ctx) {
        super(ctx);
    }

    // ------------------------------------------------------------------ Beginn

    @Override
    protected boolean start() {
        if (!WorldGuard.allowed(level)) return cannot("world_locked");
        if (mind.arcs.flowers != null) return cannot("flowers_growing");
        for (BlockPos door : mind.home.doors(level)) {
            Direction facing = level.getBlockState(door).getValue(DoorBlock.FACING);
            for (Direction out : new Direction[]{facing.getOpposite(), facing}) {
                if (!level.canSeeSky(door.relative(out, 3).above(2))) continue;
                int free = 0;
                for (int i = LAST; i <= FIRST; i++) {
                    if (spot(level, door, out, i) != null) free++;
                }
                if (free < 6) continue;
                Arcs.Flowers f = new Arcs.Flowers();
                f.door = door;
                f.outward = out;
                List<Block> kinds = new ArrayList<>(POTS.keySet());
                f.flower = BuiltInRegistries.BLOCK.getKey(kinds.get(dice.between(0, kinds.size() - 1))).toString();
                f.nextStep = FIRST;
                mind.arcs.flowers = f;
                trigger();
                return true;
            }
        }
        return cannot("no_meadow");
    }

    @Override
    protected void tick() {
        finish();
    }

    // ------------------------------------------------------------------ Jeden Tag ein Schritt

    private static Block flower(Arcs.Flowers f) {
        return BuiltInRegistries.BLOCK.get(new ResourceLocation(f.flower));
    }

    /** Freier Platz auf Erde im Abstand i vor der Tuer. */
    @Nullable
    private static BlockPos spot(ServerLevel level, BlockPos door, Direction out, int i) {
        BlockPos column = door.relative(out, i);
        for (int dy = 0; dy <= 4; dy++) {
            for (int sign : new int[]{1, -1}) {
                BlockPos p = column.above(dy * sign);
                if (!WorldGuard.loaded(level, p)) return null;
                BlockState here = level.getBlockState(p);
                if (level.getBlockState(p.below()).is(BlockTags.DIRT) && (here.isAir() || here.is(Blocks.GRASS) || here.is(Blocks.FERN))) return p;
            }
        }
        return null;
    }

    /** Wird regelmaessig aufgerufen und handelt hoechstens einmal pro Minecraft-Tag, nur ausser Sicht. */
    public static void tick(Ctx c) {
        Arcs.Flowers f = c.mind().arcs.flowers;
        if (f == null || !WorldGuard.allowed(c.level())) return;
        ServerLevel level = c.level();
        long day = level.getDayTime() / 24000L;
        if (day == f.lastDay || !WorldGuard.loaded(level, f.door)) return;
        if (grow(level, f, c)) f.lastDay = day;
    }

    /** @return true, wenn fuer heute etwas geschehen ist */
    public static boolean grow(ServerLevel level, Arcs.Flowers f, Ctx c) {
        Block flower = flower(f);
        if (!POTS.containsKey(flower)) {
            c.mind().arcs.flowers = null;
            return true;
        }
        if (f.nextStep < LAST) return vanish(level, f, flower, c);

        List<BlockPos> missing = f.placed.stream().filter(p -> WorldGuard.loaded(level, p) && !level.getBlockState(p).is(flower)).toList();
        int count = missing.isEmpty() ? 1 : 2;
        List<BlockPos> planned = new ArrayList<>();
        int step = f.nextStep;
        while (planned.size() < count && step >= LAST) {
            BlockPos p = spot(level, f.door, f.outward, step--);
            if (p == null) continue;
            if (!WorldGuard.unseen(level, p)) return false;
            planned.add(p);
        }
        for (BlockPos p : planned) {
            level.setBlock(p, flower.defaultBlockState(), Block.UPDATE_ALL);
            f.placed.add(p);
        }
        f.placed.removeAll(missing);
        f.nextStep = step;
        return true;
    }

    /** Das Ende: Die Reihe ist verschwunden, eine Blume steht drinnen. */
    private static boolean vanish(ServerLevel level, Arcs.Flowers f, Block flower, Ctx c) {
        for (BlockPos p : f.placed) {
            if (WorldGuard.loaded(level, p) && level.getBlockState(p).is(flower) && !WorldGuard.unseen(level, p)) return false;
        }
        BlockPos pot = shelf(level, c.mind().home.center());
        if (pot != null && !WorldGuard.unseen(level, pot)) return false;
        for (BlockPos p : f.placed) {
            if (WorldGuard.loaded(level, p) && level.getBlockState(p).is(flower)) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        if (pot != null) level.setBlock(pot, POTS.get(flower).defaultBlockState(), Block.UPDATE_ALL);
        c.mind().arcs.flowers = null;
        c.mind().note("blumen (Ende)", c.time());
        return true;
    }

    /** Ein freier Platz in der Naehe des Betts, am liebsten auf einem Moebelstueck. */
    @Nullable
    private static BlockPos shelf(ServerLevel level, @Nullable BlockPos bed) {
        if (bed == null) return null;
        BlockPos floor = null;
        for (BlockPos p : BlockPos.betweenClosed(bed.offset(-4, 0, -4), bed.offset(4, 1, 4))) {
            if (!level.getBlockState(p).isAir() || level.canSeeSky(p)) continue;
            BlockState below = level.getBlockState(p.below());
            if (!below.isFaceSturdy(level, p.below(), Direction.UP)) continue;
            if (p.getY() > bed.getY()) return p.immutable();
            if (floor == null && Spots.standable(level, p) && !p.closerThan(bed, 1.6)) floor = p.immutable();
        }
        return floor;
    }
}
