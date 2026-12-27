package de.nacedev.einerzuviel.util;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Spielt echte Minecraft-Geraeusche, die nur ein einziger Spieler hoert. */
public final class Play {
    private Play() {}

    public static void at(ServerPlayer player, SoundEvent sound, SoundSource source, Vec3 pos, float volume, float pitch) {
        player.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(sound), source,
                pos.x, pos.y, pos.z, volume, pitch, player.getRandom().nextLong()));
    }

    /** Schritt auf einem Block, so laut wie ein echter (loudness 1) oder staerker. */
    public static void step(ServerPlayer player, BlockState ground, Vec3 pos, float loudness) {
        SoundType type = ground.getSoundType(player.level(), BlockPos.containing(pos), player);
        at(player, type.getStepSound(), SoundSource.PLAYERS, pos, type.getVolume() * 0.15f * loudness, type.getPitch());
    }

    /**
     * Leise, aber auch ueber die normalen 16 Bloecke hinaus zu hoeren.
     *
     * @param gain gewuenschte Lautstaerke am Ohr des Spielers (0 bis 1). Reichweite und Lautstaerke werden so
     *             gewaehlt, dass sie nach der linearen Daempfung des Spiels genau dort ankommt.
     */
    public static void distant(ServerPlayer player, SoundEvent sound, SoundSource source, Vec3 pos, float gain, float pitch) {
        double d = player.getEyePosition().distanceTo(pos);
        double range = d / (1.0 - gain);
        float volume = range > 16.0 ? (float) (range / 16.0) : (float) Math.min(1.0, gain / Math.max(0.1, 1.0 - d / 16.0));
        at(player, sound, source, pos, volume, pitch);
    }

    public static void distantStep(ServerPlayer player, BlockState ground, Vec3 pos, float gain) {
        SoundType type = ground.getSoundType(player.level(), BlockPos.containing(pos), player);
        distant(player, type.getStepSound(), SoundSource.PLAYERS, pos, gain, type.getPitch());
    }

    public static void stop(ServerPlayer player, SoundEvent sound, SoundSource source) {
        player.connection.send(new ClientboundStopSoundPacket(sound.getLocation(), source));
    }
}
