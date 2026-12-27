package de.nacedev.einerzuviel.net;

import de.nacedev.einerzuviel.EinerZuViel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

/** Netzwerk: nur Server zu Client, nur an den betroffenen Spieler. */
public final class Net {
    private Net() {}

    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            EinerZuViel.id("main"), () -> VERSION, VERSION::equals, VERSION::equals);

    public static void register() {
        CHANNEL.messageBuilder(EffectMessage.class, 0, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(EffectMessage::write)
                .decoder(EffectMessage::new)
                .consumerMainThread(EffectMessage::handle)
                .add();
        CHANNEL.messageBuilder(WhisperMessage.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(WhisperMessage::write)
                .decoder(WhisperMessage::new)
                .consumerMainThread(WhisperMessage::handle)
                .add();
    }

    public static void effect(ServerPlayer player, EffectMessage.Effect effect, int ticks, float strength) {
        effect(player, effect, ticks, strength, Vec3.ZERO);
    }

    public static void effect(ServerPlayer player, EffectMessage.Effect effect, int ticks, float strength, Vec3 pos) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new EffectMessage(effect, ticks, strength, pos));
    }

    public static void whisper(ServerPlayer player, SoundEvent sound, WhisperMessage.Where where, Vec3 pos, float volume, float pitch) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new WhisperMessage(sound.getLocation(), where, pos, volume, pitch));
    }
}
