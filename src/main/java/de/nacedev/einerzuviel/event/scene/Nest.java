package de.nacedev.einerzuviel.event.scene;

import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.event.Scene;
import de.nacedev.einerzuviel.util.WorldGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Ein kleiner Hohlraum unter dem Haus. An der Wand wird ein Name geuebt, im Fass liegen verlorene Dinge
 * und ein Buch, das der Spieler nie geschrieben hat. Die Geraeusche unter den Dielen kommen von hier.
 */
public final class Nest extends Scene {
    public Nest(Ctx ctx) {
        super(ctx);
    }

    @Override
    protected boolean start() {
        if (!WorldGuard.mayBuild(level)) return cannot("no_building");
        if (!mind.home.known()) return cannot("no_home");
        return true;
    }

    @Override
    public boolean waiting() {
        return true;
    }

    @Override
    protected void tick() {
        if (age > 6000) {
            finish();
            return;
        }
        if (age % 10 != 1) return;
        BlockPos home = mind.home.center();
        for (int i = 0; i < 6; i++) {
            BlockPos center = home.offset(dice.between(-5, 5), -dice.between(5, 11), dice.between(-5, 5));
            if (free(center)) {
                build(center);
                mind.arcs.nest = center;
                trigger();
                finish();
                return;
            }
        }
    }

    /** Platz fuer 3x2x3 mit einem Block natuerlichem Gestein drumherum, und niemand schaut hin. */
    private boolean free(BlockPos c) {
        if (player.blockPosition().closerThan(c, 5)) return false;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-2, -1, -2), c.offset(2, 2, 2))) {
            if (!WorldGuard.loaded(level, p) || !WorldGuard.natural(level.getBlockState(p))) return false;
        }
        return WorldGuard.unseen(level, c);
    }

    private void build(BlockPos c) {
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-1, 0, -1), c.offset(1, 1, 1))) {
            level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        level.setBlock(c.offset(1, 0, 1), Blocks.TORCH.defaultBlockState(), Block.UPDATE_ALL);

        BlockPos barrel = c.offset(-1, 0, -1);
        level.setBlock(barrel, Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
        if (level.getBlockEntity(barrel) instanceof BarrelBlockEntity box) {
            box.setItem(13, Handwriting.book(player.getGameProfile().getName(), mind));
            int slot = 0;
            for (ItemStack stack : mind.lost) box.setItem(slot++, stack);
            mind.lost.clear();
        }

        int skill = 0;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos p = c.relative(d).above();
            BlockState sign = Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, d.getOpposite());
            if (!level.getBlockState(p).isAir() || !sign.canSurvive(level, p)) continue;
            level.setBlock(p, sign, Block.UPDATE_ALL);
            Handwriting.write(level, p, Handwriting.practice(player.getGameProfile().getName(), 4, skill++, dice));
        }
    }
}
