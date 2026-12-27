package de.nacedev.einerzuviel.selftest;

import de.nacedev.einerzuviel.core.PlayerMind;
import de.nacedev.einerzuviel.memory.HomeMemory;
import de.nacedev.einerzuviel.memory.Routine;
import de.nacedev.einerzuviel.memory.RoutineRecorder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CrossCollisionBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/**
 * Testgelaende auf der flachen Testwelt: ein Haus mit Einrichtung, Baeume, ein Felsblock mit Hoehle.
 * Die Tuer zeigt nach Sueden (+Z).
 */
final class Site {
    private static final int SILENT = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;

    final ServerLevel level;
    /** Nordwestliche Ecke des Hauses auf Fussbodenhoehe. */
    final BlockPos base;

    Site(ServerLevel level, BlockPos base) {
        this.level = level;
        this.base = base;
    }

    BlockPos at(int x, int y, int z) {
        return base.offset(x, y, z);
    }

    Vec3 spot(double x, double y, double z) {
        return new Vec3(base.getX() + x, base.getY() + y, base.getZ() + z);
    }

    BlockPos bed() {
        return at(2, 0, 1);
    }

    BlockPos chest() {
        return at(6, 0, 1);
    }

    BlockPos door() {
        return at(4, 0, 8);
    }

    /** So viele Bloecke vor der Haustuer. */
    Vec3 front(double distance) {
        return spot(4.5, 0, 9 + distance);
    }

    private void set(BlockPos p, BlockState s) {
        level.setBlock(p, s, SILENT);
    }

    void fill(BlockPos a, BlockPos b, BlockState s) {
        for (BlockPos p : BlockPos.betweenClosed(a, b)) set(p, s);
    }

    /** Neun mal neun Bloecke, drei hoch, mit Tuer, Fenstern, Bett, Truhe, Werkbank, Fackel, Rahmen und Ruestungsstaender. */
    void house() {
        BlockState wall = Blocks.OAK_PLANKS.defaultBlockState();
        fill(at(0, -1, 0), at(8, -1, 8), wall);
        fill(at(0, 0, 0), at(8, 3, 8), wall);
        fill(at(1, 0, 1), at(7, 2, 7), Blocks.AIR.defaultBlockState());
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.NORTH);
        set(door(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        set(door().above(), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        BlockState pane = Blocks.GLASS_PANE.defaultBlockState();
        for (int x : new int[]{1, 2, 3, 5, 6, 7}) {
            set(at(x, 1, 8), pane.setValue(CrossCollisionBlock.EAST, true).setValue(CrossCollisionBlock.WEST, true));
        }
        set(at(8, 1, 4), pane.setValue(CrossCollisionBlock.NORTH, true).setValue(CrossCollisionBlock.SOUTH, true));
        BlockState bed = Blocks.RED_BED.defaultBlockState().setValue(BedBlock.FACING, Direction.NORTH);
        set(at(2, 0, 2), bed.setValue(BedBlock.PART, BedPart.FOOT));
        set(bed(), bed.setValue(BedBlock.PART, BedPart.HEAD));
        set(chest(), Blocks.CHEST.defaultBlockState());
        set(at(7, 0, 3), Blocks.CRAFTING_TABLE.defaultBlockState());
        set(at(4, 0, 4), Blocks.TORCH.defaultBlockState());
        if (level.getBlockEntity(chest()) instanceof ChestBlockEntity box) {
            box.setItem(0, new ItemStack(Items.IRON_INGOT, 12));
            box.setItem(5, new ItemStack(Items.BREAD, 7));
            box.setItem(13, new ItemStack(Items.DIAMOND, 3));
        }
    }

    ItemFrame frame() {
        ItemFrame f = new ItemFrame(level, at(5, 1, 1), Direction.SOUTH);
        f.setItem(new ItemStack(Items.CLOCK), false);
        level.addFreshEntity(f);
        return f;
    }

    ArmorStand armorStand() {
        ArmorStand a = new ArmorStand(EntityType.ARMOR_STAND, level);
        Vec3 p = spot(1.5, 0, 6.5);
        a.moveTo(p.x, p.y, p.z, 180f, 0f);
        level.addFreshEntity(a);
        return a;
    }

    /** Ein paar Eichen in einem Bogen vor einem Punkt. */
    void trees(Vec3 around, double distance) {
        for (int i = -4; i <= 4; i++) {
            if (i == 0) continue; // Weg in der Mitte frei lassen
            double a = Math.toRadians(i * 13);
            BlockPos foot = BlockPos.containing(around.x + Math.sin(a) * distance, base.getY(), around.z + Math.cos(a) * distance);
            fill(foot.offset(-2, 4, -2), foot.offset(2, 5, 2), Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
            fill(foot, foot.above(5), Blocks.OAK_LOG.defaultBlockState());
        }
    }

    /** Massiver Stein mit einem zwei Bloecke hohen Gang in der Mitte (Laengsrichtung Z). */
    void rock(int radius, int height, int corridorY) {
        fill(at(-radius, 0, -radius), at(radius, height, radius), Blocks.STONE.defaultBlockState());
        fill(at(-1, corridorY, -radius + 6), at(1, corridorY + 2, radius - 6), Blocks.AIR.defaultBlockState());
    }

    // ------------------------------------------------------------------ Gedaechtnis ohne langes Vorspiel

    /** Das Wesen kennt Haus, Tuer und Truhe schon. */
    void known(Run run) {
        known(run.mind);
    }

    void known(PlayerMind mind) {
        long now = level.getGameTime();
        mind.home.use(HomeMemory.Kind.BED, bed(), now);
        mind.home.use(HomeMemory.Kind.DOOR, door(), now);
        mind.home.use(HomeMemory.Kind.CONTAINER, chest(), now);
    }

    /** Eine Runde durchs Haus, aufgezeichnet mit dem echten Rekorder: Bett, Truhe, Tuer. */
    void routine(Run run) {
        Vec3 before = run.fake.player.position();
        float yaw = run.fake.player.getYRot();
        run.mind.routines.add(record(run.fake.player));
        run.fake.put(before, yaw);
    }

    /** Der Spieler steht danach irgendwo im Haus und muss zurueckgesetzt werden. */
    Routine record(ServerPlayer p) {
        RoutineRecorder recorder = new RoutineRecorder();
        Vec3[] points = {spot(3.5, 0, 2.5), spot(5.5, 0, 2.5), spot(5.5, 0, 5.5), spot(4.5, 0, 7.4), spot(3.5, 0, 5.5), spot(3.5, 0, 2.5)};
        Vec3 pos = points[0];
        long t = 0;
        for (int i = 1; i < points.length; i++) {
            while (pos.distanceTo(points[i]) > 0.15) {
                pos = pos.add(points[i].subtract(pos).normalize().scale(0.12));
                p.setPos(pos);
                recorder.tick(p, t++);
            }
            if (i == 1) {
                recorder.act(Routine.Act.CONTAINER_OPEN, chest());
                for (int k = 0; k < 24; k++) recorder.tick(p, t++);
                recorder.act(Routine.Act.CONTAINER_CLOSE, chest());
            }
            if (i == 3) recorder.act(Routine.Act.DOOR_OPEN, door());
            if (i == 4) recorder.act(Routine.Act.DOOR_CLOSE, door());
        }
        Routine result = recorder.finish();
        if (result == null) throw new IllegalStateException("Der Rekorder hat die Runde verworfen");
        return result;
    }
}
