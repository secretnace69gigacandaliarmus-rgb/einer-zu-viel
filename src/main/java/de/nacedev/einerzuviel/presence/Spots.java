package de.nacedev.einerzuviel.presence;

import de.nacedev.einerzuviel.core.logic.Dice;
import de.nacedev.einerzuviel.util.Sight;
import de.nacedev.einerzuviel.util.WorldGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Sucht glaubwuerdige Plaetze im Gelaende: hinter einem Baum, auf einem Huegelkamm, vor einem Fenster.
 * Jede Suche ist in der Zahl der Bloecke und Sichtpruefungen begrenzt.
 */
public final class Spots {
    private Spots() {}

    private static final int MAX_RAYS = 26;

    /** Oberste begehbare Stelle einer Spalte oder null (nicht geladen, Wasser, Baumkrone). */
    @Nullable
    public static BlockPos ground(ServerLevel level, int x, int z) {
        if (!level.hasChunk(x >> 4, z >> 4)) return null;
        BlockPos feet = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        return standable(level, feet) ? feet : null;
    }

    public static boolean standable(ServerLevel level, BlockPos feet) {
        BlockState below = level.getBlockState(feet.below());
        if (!below.isFaceSturdy(level, feet.below(), Direction.UP) || below.is(BlockTags.LOGS)) return false;
        return open(level, feet) && open(level, feet.above());
    }

    private static boolean open(ServerLevel level, BlockPos pos) {
        BlockState s = level.getBlockState(pos);
        return s.getCollisionShape(level, pos).isEmpty() && s.getFluidState().isEmpty();
    }

    public static Vec3 feet(BlockPos pos) {
        return new Vec3(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5);
    }

    private static Vec3 direction(float yaw) {
        float r = yaw * Mth.DEG_TO_RAD;
        return new Vec3(-Mth.sin(r), 0, Mth.cos(r));
    }

    // ------------------------------------------------------------------ Baum

    /** @param hidden komplett verdeckt hinter dem Stamm, @param peek halb daneben */
    public record Tree(Vec3 hidden, Vec3 peek, BlockPos trunk) {}

    @Nullable
    public static Tree tree(ServerPlayer player, double min, double max, Dice dice) {
        ServerLevel level = player.serverLevel();
        BlockPos origin = player.blockPosition();
        List<BlockPos> trunks = new ArrayList<>();
        int r = (int) max;
        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                double d = Math.sqrt(dx * dx + dz * dz);
                if (d < min || d > max) continue;
                float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90f;
                float off = Math.abs(Mth.wrapDegrees(yaw - player.getYRot()));
                if (off < 10 || off > 62) continue;
                int x = origin.getX() + dx;
                int z = origin.getZ() + dz;
                if (!level.hasChunk(x >> 4, z >> 4)) continue;
                int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
                BlockPos top = new BlockPos(x, y, z);
                if (level.getBlockState(top).is(BlockTags.LOGS)) trunks.add(top);
            }
        }
        shuffle(trunks, dice);
        int rays = 0;
        for (BlockPos top : trunks) {
            if (rays >= MAX_RAYS) break;
            BlockPos.MutableBlockPos base = top.mutable();
            int height = 1;
            while (height < 30 && level.getBlockState(base.below()).is(BlockTags.LOGS)) {
                base.move(Direction.DOWN);
                height++;
            }
            if (height < 3) continue;
            Vec3 trunk = feet(base);
            Vec3 away = trunk.subtract(player.position()).multiply(1, 0, 1).normalize();
            Vec3 hidden = trunk.add(away.scale(0.95));
            BlockPos hiddenPos = BlockPos.containing(hidden.x, base.getY(), hidden.z);
            if (hiddenPos.getX() == base.getX() && hiddenPos.getZ() == base.getZ()) {
                hiddenPos = hiddenPos.relative(Direction.getNearest(away.x, 0, away.z));
            }
            BlockPos feet = standable(level, hiddenPos) ? hiddenPos
                    : standable(level, hiddenPos.below()) ? hiddenPos.below()
                    : standable(level, hiddenPos.above()) ? hiddenPos.above() : null;
            if (feet == null) continue;
            hidden = new Vec3(hidden.x, feet.getY(), hidden.z);
            // Von schraeg gesehen ist ein Stamm breiter. Die Kopfmitte soll knapp neben seiner Kante liegen.
            double side = (0.5 * (Math.abs(away.x) + Math.abs(away.z)) + 0.1) * (dice.chance(0.5f) ? 1 : -1);
            Vec3 peek = hidden.add(-away.z * side, 0, away.x * side);
            rays++;
            if (alive(level, peek) && Sight.clear(level, player.getEyePosition(), peek.add(0, 1.55, 0), player)) {
                return new Tree(hidden, peek, base.immutable());
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ Huegelkamm

    /** Eine Stelle, die vom Spieler aus vor dem Himmel steht. */
    @Nullable
    public static Vec3 ridge(ServerPlayer player, double min, double max, Dice dice) {
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        List<Vec3> found = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            float yaw = player.getYRot() + dice.between(-70f, 70f);
            Vec3 dir = direction(yaw);
            double bestAngle = -10;
            BlockPos best = null;
            double bestDist = 0;
            for (double d = 20; d <= max + 24; d += 5) {
                int x = Mth.floor(eye.x + dir.x * d);
                int z = Mth.floor(eye.z + dir.z * d);
                if (!level.hasChunk(x >> 4, z >> 4)) break;
                int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                double angle = (h + 1.0 - eye.y) / d;
                if (angle > bestAngle) {
                    bestAngle = angle;
                    best = new BlockPos(x, h, z);
                    bestDist = d;
                }
            }
            if (best == null || bestDist < min || bestDist > max || !standable(level, best)) continue;
            Vec3 spot = feet(best);
            if (alive(level, spot) && Sight.clear(level, eye, spot.add(0, 1.6, 0), player)) found.add(spot);
            if (found.size() >= 4) break;
        }
        return found.isEmpty() ? null : found.get(dice.between(0, found.size() - 1));
    }

    // ------------------------------------------------------------------ Freies Gelaende

    /** Wie viel von der Gestalt der Spieler von seinem Platz aus sehen koennen muss. */
    public enum Visible { NOTHING, HEAD, WHOLE }

    /** Offene Stelle in einem bestimmten Winkel neben der Blickmitte. */
    @Nullable
    public static Vec3 open(ServerPlayer player, double min, double max, float minAngle, float maxAngle, Visible visible, Dice dice) {
        ServerLevel level = player.serverLevel();
        for (int i = 0; i < 40; i++) {
            float off = dice.between(minAngle, maxAngle) * (dice.chance(0.5f) ? 1 : -1);
            Vec3 dir = direction(player.getYRot() + off);
            double d = dice.between((float) min, (float) max);
            int x = Mth.floor(player.getX() + dir.x * d);
            int z = Mth.floor(player.getZ() + dir.z * d);
            BlockPos feet = nearestFloor(level, x, player.getBlockY(), z);
            if (feet == null) continue;
            Vec3 spot = feet(feet);
            if (!alive(level, spot)) continue;
            if (visible != Visible.NOTHING && !Sight.clear(level, player.getEyePosition(), spot.add(0, 1.6, 0), player)) continue;
            if (visible == Visible.WHOLE && !Sight.clear(level, player.getEyePosition(), spot.add(0, 0.3, 0), player)) continue;
            return spot;
        }
        return null;
    }

    /** Nur wo Wesen wirklich ticken, wird die Bewegung der Gestalt auch uebertragen. */
    private static boolean alive(ServerLevel level, Vec3 spot) {
        return level.isPositionEntityTicking(BlockPos.containing(spot));
    }

    /** Boden in der Naehe einer Hoehe. Funktioniert auch in Hoehlen. */
    @Nullable
    public static BlockPos nearestFloor(ServerLevel level, int x, int y, int z) {
        if (!level.hasChunk(x >> 4, z >> 4)) return null;
        for (int dy = 0; dy <= 9; dy++) {
            BlockPos down = new BlockPos(x, y - dy, z);
            if (standable(level, down)) return down;
            BlockPos up = new BlockPos(x, y + dy, z);
            if (dy > 0 && standable(level, up)) return up;
        }
        return null;
    }

    // ------------------------------------------------------------------ Fenster

    /** @param stand Platz draussen vor der Scheibe, @param out Richtung nach draussen */
    public record Window(Vec3 stand, Direction out, BlockPos glass) {}

    @Nullable
    public static Window window(ServerPlayer player, Dice dice) {
        ServerLevel level = player.serverLevel();
        Vec3 eye = player.getEyePosition();
        BlockPos center = BlockPos.containing(eye);
        List<BlockPos> panes = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-9, -1, -9), center.offset(9, 1, 9))) {
            if (isGlass(level.getBlockState(p))) panes.add(p.immutable());
        }
        shuffle(panes, dice);
        int rays = 0;
        for (BlockPos pane : panes) {
            if (rays >= MAX_RAYS) break;
            for (Direction out : Direction.Plane.HORIZONTAL) {
                Vec3 toPane = Vec3.atCenterOf(pane).subtract(eye);
                if (toPane.x * out.getStepX() + toPane.z * out.getStepZ() < 0.8) continue;
                BlockPos outside = pane.relative(out);
                BlockPos inside = pane.relative(out.getOpposite());
                if (!open(level, outside) || !open(level, inside)) continue;
                if (level.getBrightness(LightLayer.SKY, outside) < 8) continue;
                BlockPos column = pane.relative(out, 2);
                BlockPos feet = null;
                for (int dy = 1; dy <= 2 && feet == null; dy++) {
                    if (standable(level, column.below(dy))) feet = column.below(dy);
                }
                if (feet == null) continue;
                Vec3 stand = new Vec3(pane.getX() + 0.5 + out.getStepX() * 1.35, feet.getY(), pane.getZ() + 0.5 + out.getStepZ() * 1.35);
                rays++;
                if (!Sight.clear(level, eye, stand.add(0, 1.6, 0), player)) continue;
                return new Window(stand, out, pane);
            }
        }
        return null;
    }

    /**
     * Wohin die Gestalt ausweicht, damit man sie von drinnen nicht mehr sieht: neben das Fenster, sonst unter die
     * Kante. Wird erst im letzten Moment gesucht, denn der Spieler kann inzwischen woanders stehen.
     *
     * @return null, wenn sie nirgends verschwinden kann (zum Beispiel an einer Wand ganz aus Glas)
     */
    @Nullable
    public static Vec3 escape(ServerPlayer player, Window window) {
        Direction side = window.out().getClockWise();
        for (double d = 1.2; d <= 4.6; d += 0.4) {
            for (int sign = -1; sign <= 1; sign += 2) {
                Vec3 to = window.stand().add(side.getStepX() * d * sign, 0, side.getStepZ() * d * sign);
                BlockPos feet = BlockPos.containing(to);
                if (!open(player.serverLevel(), feet) || !open(player.serverLevel(), feet.above())) break;
                if (outOfSight(player, to, side)) return to;
            }
        }
        Vec3 down = window.stand().add(0, -1.3, 0);
        return outOfSight(player, down, side) ? down : null;
    }

    /** Ist die ganze Gestalt verdeckt? Tueren zaehlen nicht als Deckung, viele haben ein Fenster. */
    private static boolean outOfSight(ServerPlayer player, Vec3 feet, Direction side) {
        ServerLevel level = player.serverLevel();
        for (double height : new double[]{1.75, 1.5, 1.0}) {
            for (double w = -0.35; w <= 0.36; w += 0.35) {
                Vec3 point = feet.add(side.getStepX() * w, height, side.getStepZ() * w);
                BlockPos cover = Sight.cover(level, player.getEyePosition(), point, player);
                if (cover == null || level.getBlockState(cover).getBlock() instanceof DoorBlock) return false;
            }
        }
        return true;
    }

    public static boolean isGlass(BlockState s) {
        return s.is(Tags.Blocks.GLASS) || s.is(Tags.Blocks.GLASS_PANES);
    }

    // ------------------------------------------------------------------ Im Fels

    /** Ein Punkt mitten im Gestein, von dem aus etwas zu hoeren sein kann. */
    @Nullable
    public static Vec3 inRock(ServerPlayer player, double min, double max, Dice dice) {
        ServerLevel level = player.serverLevel();
        for (int i = 0; i < 40; i++) {
            Vec3 dir = direction(dice.between(0f, 360f));
            double d = dice.between((float) min, (float) max);
            BlockPos p = BlockPos.containing(player.getX() + dir.x * d, player.getY() + dice.between(-2, 3), player.getZ() + dir.z * d);
            if (WorldGuard.loaded(level, p) && WorldGuard.natural(level.getBlockState(p))) return Vec3.atCenterOf(p);
        }
        return null;
    }

    static <T> void shuffle(List<T> list, Dice dice) {
        Collections.shuffle(list, new Random((long) (dice.nextFloat() * Integer.MAX_VALUE)));
    }
}
