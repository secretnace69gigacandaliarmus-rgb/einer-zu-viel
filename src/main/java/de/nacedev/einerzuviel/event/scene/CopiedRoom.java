package de.nacedev.einerzuviel.event.scene;

import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.core.logic.PresenceState;
import de.nacedev.einerzuviel.event.Scene;
import de.nacedev.einerzuviel.memory.Trail;
import de.nacedev.einerzuviel.presence.Spots;
import de.nacedev.einerzuviel.util.WorldGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Das eigene Schlafzimmer liegt noch einmal im Berg. Die Tuer dazu steht in einer Hoehlenwand, an der der Spieler
 * schon vorbeigegangen ist, dahinter ein kurzer Gang. Es stimmt fast. Gesucht wird ueber viele Ticks verteilt,
 * gebaut nur in massivem natuerlichem Gestein und nur ausser Sicht.
 */
public final class CopiedRoom extends Scene {
    private static final int SEARCH_TICKS = 2400;
    private static final int TRIES_PER_TICK = 2;
    private static final int MAX_TUNNEL = 6;
    private static final int CAVE_WIDTH = 6;

    private BlockState[] cells;

    public CopiedRoom(Ctx ctx) {
        super(ctx);
    }

    @Override
    protected boolean start() {
        if (!WorldGuard.mayBuild(level)) return cannot("no_building");
        if (mind.arcs.roomTemplate == null) return cannot("no_template");
        cells = RoomTemplate.states(level, mind.arcs.roomTemplate);
        return true;
    }

    @Override
    public boolean waiting() {
        return true;
    }

    @Override
    protected void tick() {
        if (age > SEARCH_TICKS) {
            finish();
            return;
        }
        for (int i = 0; i < TRIES_PER_TICK; i++) {
            BlockPos floor = caveFloor();
            if (floor == null) continue;
            Direction in = Direction.from2DDataValue(dice.between(0, 3));
            BlockPos center = behindWall(floor, in, dice.between(2, MAX_TUNNEL));
            if (center != null && tryAt(center, in.getOpposite())) {
                mind.arcs.room = center;
                mind.presence.force(PresenceState.BELOW, Vec3.atCenterOf(center));
                trigger();
                finish();
                return;
            }
        }
    }

    /** Eine Stelle in der Hoehle: am liebsten eine, an der der Spieler vorhin war, sonst eine in der Naehe. */
    @Nullable
    private BlockPos caveFloor() {
        List<Trail.Step> steps = new ArrayList<>();
        for (Trail.Step s : mind.trail.stepsOldestFirst()) {
            if (level.getGameTime() - s.tick() > 200 && s.pos().distanceTo(player.position()) > 12) steps.add(s);
        }
        if (!steps.isEmpty() && dice.chance(0.8f)) {
            return BlockPos.containing(steps.get(dice.between(0, steps.size() - 1)).pos().add(0, 0.1, 0));
        }
        float a = dice.between(0f, 6.283f);
        float d = dice.between(14f, 48f);
        return Spots.nearestFloor(level, Mth.floor(player.getX() + Math.cos(a) * d), player.getBlockY() + dice.between(-6, 6),
                Mth.floor(player.getZ() + Math.sin(a) * d));
    }

    /** Mittelpunkt eines Raums, dessen Gang an der naechsten Wand in dieser Richtung beginnt. */
    @Nullable
    private BlockPos behindWall(BlockPos floor, Direction in, int length) {
        BlockPos p = floor;
        for (int i = 0; i < CAVE_WIDTH; i++) {
            if (!level.getBlockState(p).isAir() || !level.getBlockState(p.above()).isAir()) {
                return i == 0 ? null : p.relative(in, RoomTemplate.R + length);
            }
            p = p.relative(in);
        }
        return null;
    }

    /** Massiver Fels. Erze sind erlaubt, werden aber nie ersetzt. */
    private boolean solid(BlockPos p) {
        if (!WorldGuard.loaded(level, p)) return false;
        BlockState s = level.getBlockState(p);
        return WorldGuard.natural(s) || s.is(Tags.Blocks.ORES);
    }

    private boolean ore(BlockPos p) {
        return level.getBlockState(p).is(Tags.Blocks.ORES);
    }

    /** Im Raum selbst darf kein Erz liegen, sonst ginge es verloren. */
    private boolean oreInside(BlockPos center) {
        for (int i = 0; i < cells.length; i++) {
            if (cells[i] != null && !cells[i].isCollisionShapeFullBlock(level, center) && ore(RoomTemplate.pos(center, i))) return true;
        }
        return false;
    }

    private boolean tryAt(BlockPos center, Direction out) {
        if (!WorldGuard.loaded(level, center) || level.canSeeSky(center.above(6))) return false;
        List<BlockPos> tunnel = tunnel(center, out);
        if (tunnel == null) return false;
        int r = RoomTemplate.R + 1;
        // grobes Raster zuerst, das verwirft die meisten Plaetze billig
        for (int step : new int[]{3, 1}) {
            for (int x = -r; x <= r; x += step) {
                for (int y = -2; y <= RoomTemplate.UP + 1; y += step) {
                    for (int z = -r; z <= r; z += step) {
                        if (!solid(center.offset(x, y, z))) return false;
                    }
                }
            }
        }
        if (oreInside(center)) return false;
        BlockPos mouth = tunnel.get(tunnel.size() - 1);
        if (mouth.closerToCenterThan(player.position(), 10) || !WorldGuard.unseen(level, center)
                || !WorldGuard.unseen(level, mouth) || !WorldGuard.unseen(level, mouth.above())) return false;
        build(center, out, tunnel);
        return true;
    }

    /** Gang vom Raumrand bis zu einem begehbaren Hohlraum, sonst null. */
    @Nullable
    private List<BlockPos> tunnel(BlockPos center, Direction out) {
        List<BlockPos> cells = new ArrayList<>();
        for (int i = RoomTemplate.R + 1; i <= RoomTemplate.R + MAX_TUNNEL + 1; i++) {
            BlockPos p = center.relative(out, i);
            if (!WorldGuard.loaded(level, p)) return null;
            if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()) {
                return cells.size() >= 2 && Spots.standable(level, p) ? cells : null;
            }
            if (!solid(p) || !solid(p.above()) || !solid(p.below()) || ore(p) || ore(p.above())) return null;
            cells.add(p);
        }
        return null;
    }

    private void build(BlockPos center, Direction out, List<BlockPos> tunnel) {
        // Fackeln und andere haengende Bloecke zuletzt, damit sie Halt finden
        List<Integer> later = new ArrayList<>();
        for (int i = 0; i < cells.length; i++) {
            BlockState s = cells[i];
            if (s == null || ore(RoomTemplate.pos(center, i))) continue;
            if (!s.canSurvive(level, RoomTemplate.pos(center, i)) || s.getBlock() instanceof TorchBlock || s.getBlock() instanceof DoorBlock) {
                later.add(i);
                level.setBlock(RoomTemplate.pos(center, i), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            } else {
                level.setBlock(RoomTemplate.pos(center, i), s, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }
        for (int i : later) {
            BlockPos p = RoomTemplate.pos(center, i);
            if (cells[i].canSurvive(level, p)) level.setBlock(p, cells[i], Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }

        // Verbindung: vom Bett aus geradeaus bis in den Gang freimachen
        BlockState wall = RoomTemplate.wall(level, mind.arcs.roomTemplate);
        for (int i = 1; i <= RoomTemplate.R; i++) {
            BlockPos p = center.relative(out, i);
            for (int dy = 0; dy <= 1; dy++) {
                if (cells[RoomTemplate.index(p.getX() - center.getX(), dy, p.getZ() - center.getZ())] == null
                        || level.getBlockState(p.above(dy)).isCollisionShapeFullBlock(level, p.above(dy))) {
                    level.setBlock(p.above(dy), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
            if (!level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) level.setBlock(p.below(), wall, Block.UPDATE_ALL);
        }
        for (BlockPos p : tunnel) {
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(p.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        // Deine Tuer, dort wo keine hingehoert
        BlockPos door = tunnel.get(tunnel.size() - 1);
        BlockState d = doorType().defaultBlockState().setValue(DoorBlock.FACING, out.getOpposite());
        level.setBlock(door, d.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER), Block.UPDATE_ALL);
        level.setBlock(door.above(), d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);

        mistakes(center, wall);
        light(center);
    }

    /** Im Dunkeln koennten im Zimmer Monster entstehen. Hat die Vorlage kein Licht, bekommt die Kopie eine Fackel. */
    private void light(BlockPos center) {
        for (int i = 0; i < cells.length; i++) {
            BlockPos p = RoomTemplate.pos(center, i);
            if (cells[i] != null && level.getBlockState(p).getLightEmission(level, p) > 7) return;
        }
        for (int i = 0; i < cells.length; i++) {
            BlockPos p = RoomTemplate.pos(center, i);
            if (cells[i] == null || p.getY() != center.getY() || !level.getBlockState(p).isAir()) continue;
            BlockState torch = Blocks.TORCH.defaultBlockState();
            if (torch.canSurvive(level, p)) {
                level.setBlock(p, torch, Block.UPDATE_ALL);
                return;
            }
        }
    }

    private Block doorType() {
        for (BlockPos p : mind.home.doors(level)) {
            if (level.getBlockState(p).getBlock() instanceof DoorBlock d && d.type().canOpenByHand()) return d;
        }
        return Blocks.OAK_DOOR;
    }

    /** Es ist fast richtig: Ein Stueck Wand ist aus falschem Holz, und jemand uebt an der Wand einen Namen. */
    private void mistakes(BlockPos center, BlockState wall) {
        List<BlockPos> walls = new ArrayList<>();
        for (int i = 0; i < cells.length; i++) {
            BlockPos p = RoomTemplate.pos(center, i);
            if (cells[i] != null && p.getY() >= center.getY() && level.getBlockState(p).is(wall.getBlock())) walls.add(p);
        }
        if (!walls.isEmpty()) {
            Block wrong = wall.is(Blocks.SPRUCE_PLANKS) ? Blocks.OAK_PLANKS : Blocks.SPRUCE_PLANKS;
            level.setBlock(walls.get(dice.between(0, walls.size() - 1)), wrong.defaultBlockState(), Block.UPDATE_ALL);
        }
        for (BlockPos p : walls) {
            if (p.getY() != center.getY() + 1) continue;
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos s = p.relative(dir);
                if (!level.getBlockState(s).isAir() || level.canSeeSky(s) || !s.closerThan(center, RoomTemplate.R + 1)) continue;
                BlockState sign = Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, dir);
                if (!sign.canSurvive(level, s)) continue;
                level.setBlock(s, sign, Block.UPDATE_ALL);
                Handwriting.write(level, s, Handwriting.practice(player.getGameProfile().getName(), 4, 1, dice));
                return;
            }
        }
    }
}
