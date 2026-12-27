package de.nacedev.einerzuviel.event.scene;

import de.nacedev.einerzuviel.memory.Routine;
import de.nacedev.einerzuviel.util.Play;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/** Die echten Geraeusche zu dem, was der Spieler einmal getan hat. */
final class RoutineSounds {
    private RoutineSounds() {}

    static void play(ServerPlayer player, ServerLevel level, Routine.Act act, BlockPos pos, float gain) {
        SoundEvent sound = sound(level.getBlockState(pos), act);
        if (sound != null) {
            Play.distant(player, sound, SoundSource.BLOCKS, Vec3.atCenterOf(pos), gain, 0.92f + level.random.nextFloat() * 0.1f);
        }
    }

    @Nullable
    private static SoundEvent sound(BlockState state, Routine.Act act) {
        return switch (act) {
            case DOOR_OPEN -> state.getBlock() instanceof DoorBlock d ? d.type().doorOpen() : SoundEvents.WOODEN_DOOR_OPEN;
            case DOOR_CLOSE -> state.getBlock() instanceof DoorBlock d ? d.type().doorClose() : SoundEvents.WOODEN_DOOR_CLOSE;
            case CONTAINER_OPEN -> state.getBlock() instanceof BarrelBlock ? SoundEvents.BARREL_OPEN : SoundEvents.CHEST_OPEN;
            case CONTAINER_CLOSE -> state.getBlock() instanceof BarrelBlock ? SoundEvents.BARREL_CLOSE : SoundEvents.CHEST_CLOSE;
            default -> null;
        };
    }

    /** Der Boden unter einem Punkt, fuer das richtige Schrittgeraeusch. */
    static BlockState groundAt(ServerLevel level, Vec3 pos) {
        BlockPos p = BlockPos.containing(pos.x, pos.y - 0.2, pos.z);
        BlockState s = level.getBlockState(p);
        return s.isAir() ? level.getBlockState(p.below()) : s;
    }
}
