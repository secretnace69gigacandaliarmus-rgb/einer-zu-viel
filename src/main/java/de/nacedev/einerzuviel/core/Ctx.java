package de.nacedev.einerzuviel.core;

import de.nacedev.einerzuviel.core.logic.Dice;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;

/** Alles, was ein Ereignis zum Entscheiden braucht. */
public record Ctx(ServerPlayer player, ServerLevel level, PlayerMind mind, Snapshot now, Dice dice, long time) {

    public static Ctx of(ServerPlayer player, PlayerMind mind) {
        ServerLevel level = player.serverLevel();
        return new Ctx(player, level, mind, mind.snapshot, dice(level.random), level.getGameTime());
    }

    public static Dice dice(RandomSource random) {
        return new Dice() {
            @Override
            public float nextFloat() {
                return random.nextFloat();
            }

            @Override
            public double nextGaussian() {
                return random.nextGaussian();
            }
        };
    }
}
