package de.nacedev.einerzuviel.util;

import de.nacedev.einerzuviel.config.Config;
import de.nacedev.einerzuviel.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Alle Eingriffe in die Welt laufen hier durch. Regeln: nur wenn erlaubt, nur geladene Chunks,
 * nur ausser Sicht, gegraben wird nur in natuerlichem Gestein ohne Erze.
 */
public final class WorldGuard {
    private WorldGuard() {}

    public static boolean allowed(ServerLevel level) {
        return Config.CHANGE_WORLD.get() && level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING);
    }

    public static boolean mayBuild(ServerLevel level) {
        return allowed(level) && Config.BUILD_STRUCTURES.get();
    }

    public static boolean loaded(ServerLevel level, BlockPos pos) {
        return level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4) && !level.isOutsideBuildHeight(pos);
    }

    /** Geladen und von niemandem zu sehen. */
    public static boolean unseen(ServerLevel level, BlockPos pos) {
        return loaded(level, pos) && !Sight.blockInView(level, pos);
    }

    public static boolean natural(BlockState state) {
        return state.is(ModRegistry.NATURAL);
    }

    /** Setzt einen Block ohne Geraeusch und ohne Partikel. */
    public static void setQuietly(ServerLevel level, BlockPos pos, BlockState state) {
        level.setBlock(pos, state, Block.UPDATE_ALL);
    }
}
