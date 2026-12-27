package de.nacedev.einerzuviel.event.scene;

import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.core.logic.PresenceState;
import de.nacedev.einerzuviel.event.Scene;
import de.nacedev.einerzuviel.util.Play;
import de.nacedev.einerzuviel.util.WorldGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Jemand graebt mit. Jeder abgebaute Block bekommt kurz darauf eine Antwort aus dem Fels, jedes Mal etwas naeher.
 * Danach gibt es dort wirklich einen kurzen Gang mit einer Fackel, der kurz vor dem eigenen Stollen endet.
 */
public final class CounterTunnel extends Scene {
    private static final int LENGTH = 6;

    private Direction side;
    private double distance = 11;
    private int mined;
    private int lastMined = -1000;
    private BlockPos lastBlock;
    private boolean active;
    private int activeSince;
    private int extra = -1;
    private final List<Integer> answers = new ArrayList<>();

    public CounterTunnel(Ctx ctx) {
        super(ctx);
    }

    @Override
    protected boolean start() {
        return true;
    }

    @Override
    public boolean waiting() {
        return !active;
    }

    @Override
    public void onBlockBroken(BlockPos pos, BlockState state) {
        if (!WorldGuard.natural(state)) return;
        if (age - lastMined > 200) mined = 0;
        mined++;
        lastMined = age;
        lastBlock = pos.immutable();
        if (active) answers.add(age + dice.between(9, 18));
    }

    @Override
    protected void tick() {
        if (!active) {
            if (age > 9600) finish();
            else if (mined >= 5 && age == lastMined + 1 && !mind.busy() && !now().danger() && pickSide()) {
                active = true;
                activeSince = age;
                trigger();
                mind.presence.force(PresenceState.BELOW, source());
            }
            return;
        }
        if (!answers.isEmpty() && age >= answers.get(0)) {
            answers.remove(0);
            answer();
            distance = Math.max(4.2, distance - dice.between(0.4f, 0.8f));
            mind.presence.moveTo(source());
            extra = dice.between(1, 2);
        }
        // Der Spieler hoert auf. Es graebt noch ein, zwei Schlaege weiter.
        if (extra > 0 && age - lastMined > 45 && (age - lastMined) % 14 == 0) {
            answer();
            extra--;
        }
        int silent = age - lastMined;
        if (silent > 260 || age - activeSince > 1800 || distance <= 4.3 && silent > 60) {
            dig();
            finish();
        }
    }

    /** Eine Seite, auf der genug Gestein fuer den Gang ist. */
    private boolean pickSide() {
        int offset = dice.between(0, 3);
        for (int i = 0; i < 4; i++) {
            Direction d = Direction.from2DDataValue((offset + i) % 4);
            if (solid(d)) {
                side = d;
                return true;
            }
        }
        return false;
    }

    private boolean solid(Direction d) {
        for (int i = 2; i <= 3 + LENGTH; i++) {
            BlockPos p = player.blockPosition().relative(d, i);
            for (int dy = 0; dy <= 1; dy++) {
                if (!WorldGuard.loaded(level, p.above(dy)) || !WorldGuard.natural(level.getBlockState(p.above(dy)))) return false;
            }
        }
        return true;
    }

    private Vec3 source() {
        return Vec3.atCenterOf(player.blockPosition().relative(side, (int) Math.round(distance)));
    }

    private void answer() {
        SoundType type = lastBlock == null ? SoundType.STONE : Blocks.STONE.getSoundType(Blocks.STONE.defaultBlockState(), level, lastBlock, player);
        Play.distant(player, type.getBreakSound(), SoundSource.BLOCKS, source(), 0.16f, 0.75f + dice.nextFloat() * 0.1f);
    }

    /** Legt den Gang an, aber nur in natuerlichem Gestein, weit genug weg und wenn ihn niemand sieht. */
    private void dig() {
        if (!WorldGuard.mayBuild(level)) return;
        BlockPos base = player.blockPosition();
        List<BlockPos> cells = new ArrayList<>();
        for (int i = 3; i < 3 + LENGTH; i++) {
            for (int dy = 0; dy <= 1; dy++) {
                BlockPos p = base.relative(side, i).above(dy);
                if (!WorldGuard.loaded(level, p) || !WorldGuard.natural(level.getBlockState(p))) return;
                for (Direction d : Direction.values()) {
                    BlockState n = level.getBlockState(p.relative(d));
                    if (!n.getFluidState().isEmpty() || n.isAir()) return;
                }
                cells.add(p);
            }
        }
        for (BlockPos p : cells) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(base.relative(side, 2 + LENGTH), Blocks.TORCH.defaultBlockState(), Block.UPDATE_ALL);
    }
}
