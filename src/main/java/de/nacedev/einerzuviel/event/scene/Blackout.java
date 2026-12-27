package de.nacedev.einerzuviel.event.scene;

import de.nacedev.einerzuviel.config.Config;
import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.event.Scene;
import de.nacedev.einerzuviel.memory.Trail;
import de.nacedev.einerzuviel.net.EffectMessage;
import de.nacedev.einerzuviel.net.Net;
import de.nacedev.einerzuviel.net.WhisperMessage;
import de.nacedev.einerzuviel.registry.ModRegistry;
import de.nacedev.einerzuviel.util.Play;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Der Aussetzer. Es wird dunkel, jemand geht mit deinen Schritten. Dann stehst du dort, wo du vor etwa einer
 * Minute warst, und zwei Dinge in deiner Schnellleiste sind vertauscht. Kein Schaden, kein Verlust, und so lange
 * unverwundbar, bis man wieder etwas sieht.
 */
public final class Blackout extends Scene {
    private static final int DARK = 16;
    private static final int LENGTH = 120;

    public Blackout(Ctx ctx) {
        super(ctx);
    }

    @Override
    protected boolean start() {
        player.closeContainer();
        mind.protectedUntil = level.getGameTime() + LENGTH + 60;
        Net.effect(player, EffectMessage.Effect.BLACKOUT, LENGTH, 1f);
        Net.whisper(player, ModRegistry.BLACKOUT.get(), WhisperMessage.Where.HEAD, Vec3.ZERO, 0.8f, 1f);
        trigger();
        return true;
    }

    @Override
    public boolean yieldsToDanger() {
        return false;
    }

    @Override
    protected void tick() {
        if (age == DARK) relocate();
        if (age > DARK + 10 && age < LENGTH - 46 && age % 9 == 0) {
            Vec3 p = player.position();
            Play.step(player, RoutineSounds.groundAt(level, p), p, 1.3f);
        }
        if (age >= LENGTH) finish();
    }

    private void relocate() {
        Trail.Sample there = safeSample();
        if (there != null) {
            player.teleportTo(level, there.pos().x, there.pos().y, there.pos().z, there.yaw(), there.pitch());
            player.setDeltaMovement(Vec3.ZERO);
            player.resetFallDistance();
        }
        swapHotbar();
        if (Config.BLACKOUT_SKIPS_TIME.get() && level.getServer().isSingleplayer() && level.players().size() == 1) {
            level.setDayTime(level.getDayTime() + dice.between(600, 1400));
        }
        mind.habits.blackouts++;
    }

    /** Zwei Plaetze der Schnellleiste tauschen, mindestens einer davon ist belegt. */
    private void swapHotbar() {
        Inventory inv = player.getInventory();
        List<Integer> filled = new ArrayList<>();
        for (int i = 0; i < 9; i++) {
            if (!inv.getItem(i).isEmpty()) filled.add(i);
        }
        if (filled.isEmpty()) return;
        int a = filled.get(dice.between(0, filled.size() - 1));
        int b = (a + dice.between(1, 8)) % 9;
        ItemStack first = inv.getItem(a);
        inv.setItem(a, inv.getItem(b));
        inv.setItem(b, first);
        player.inventoryMenu.broadcastChanges();
    }

    /** Ein Ort aus der eigenen Spur, am liebsten vor rund 60 Sekunden, der jetzt sicher ist. */
    @Nullable
    private Trail.Sample safeSample() {
        long now = level.getGameTime();
        Trail.Sample best = null;
        long bestOff = Long.MAX_VALUE;
        for (Trail.Sample s : mind.trail.samplesOldestFirst()) {
            long ago = now - s.tick();
            if (ago < 500 || ago > 2400) continue;
            long off = Math.abs(ago - 1200);
            if (off < bestOff && safe(s.pos())) {
                bestOff = off;
                best = s;
            }
        }
        return best;
    }

    private boolean safe(Vec3 p) {
        BlockPos feet = BlockPos.containing(p);
        if (!level.hasChunk(feet.getX() >> 4, feet.getZ() >> 4)) return false;
        AABB box = player.getDimensions(player.getPose()).makeBoundingBox(p);
        if (!level.noCollision(player, box)) return false;
        BlockPos below = BlockPos.containing(p.x, p.y - 0.2, p.z);
        if (!level.getBlockState(below).isFaceSturdy(level, below, Direction.UP)) return false;
        for (BlockPos q : BlockPos.betweenClosed(feet.offset(-2, -1, -2), feet.offset(2, 1, 2))) {
            BlockState s = level.getBlockState(q);
            if (s.is(Blocks.LAVA) || s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE) || s.is(Blocks.MAGMA_BLOCK)) return false;
        }
        return level.getFluidState(feet).isEmpty();
    }
}
