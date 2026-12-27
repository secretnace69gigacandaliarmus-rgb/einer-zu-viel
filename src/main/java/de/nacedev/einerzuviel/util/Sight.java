package de.nacedev.einerzuviel.util;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** Blickwinkel und freie Sicht. Damit entscheidet sich, was der Spieler gerade sehen kann. */
public final class Sight {
    private Sight() {}

    /** Halber Winkel, in dem etwas auf dem Bildschirm sein kann, mit Reserve fuer ein grosses Sichtfeld. */
    public static final double SCREEN = 72.0;

    /** Winkel in Grad zwischen Blickrichtung und Punkt. */
    public static double angleTo(Entity viewer, Vec3 point) {
        Vec3 dir = point.subtract(viewer.getEyePosition());
        if (dir.lengthSqr() < 1.0e-6) return 0;
        double dot = viewer.getViewVector(1f).dot(dir.normalize());
        return Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));
    }

    /** Freie Sicht zwischen zwei Punkten. Glas gilt als durchsichtig. */
    public static boolean clear(Level level, Vec3 from, Vec3 to, Entity entity) {
        return cover(level, from, to, entity) == null;
    }

    /** Der Block, der die Sicht zwischen zwei Punkten versperrt, oder null bei freier Sicht. */
    @Nullable
    public static BlockPos cover(Level level, Vec3 from, Vec3 to, Entity entity) {
        BlockHitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, entity));
        return hit.getType() == HitResult.Type.MISS ? null : hit.getBlockPos();
    }

    /** Ist der Punkt im Sichtfeld und nicht verdeckt? */
    public static boolean sees(Player viewer, Vec3 point, double halfAngle) {
        return angleTo(viewer, point) <= halfAngle && clear(viewer.level(), viewer.getEyePosition(), point, viewer);
    }

    /** Koennte irgendein Spieler diesen Block gerade sehen oder steht er direkt daneben? */
    public static boolean blockInView(ServerLevel level, BlockPos pos) {
        Vec3 center = Vec3.atCenterOf(pos);
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            Vec3 eye = p.getEyePosition();
            double dist = eye.distanceTo(center);
            if (dist > 110) continue;
            if (dist < 3.5) return true;
            if (angleTo(p, center) > SCREEN) continue;
            // Zielpunkt etwas vor dem Block, sonst verdeckt er sich selbst
            Vec3 near = center.add(eye.subtract(center).normalize().scale(0.95));
            if (clear(level, eye, near, p)) return true;
        }
        return false;
    }
}
