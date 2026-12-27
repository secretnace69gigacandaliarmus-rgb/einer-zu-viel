package de.nacedev.einerzuviel.net;

import de.nacedev.einerzuviel.client.ClientSounds;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/**
 * Spielt ein eigenes Geraeusch bei genau einem Spieler. Der Client passt die Lautstaerke an seine Umgebung an,
 * damit es knapp ueber der Hoerschwelle bleibt.
 */
public record WhisperMessage(ResourceLocation sound, Where where, Vec3 pos, float volume, float pitch) {
    public enum Where {
        /** An einem festen Ort in der Welt. */
        WORLD,
        /** Direkt am linken bzw. rechten Ohr, folgt dem Kopf. */
        LEFT_EAR, RIGHT_EAR,
        /** Ohne Richtung (Druck auf den Ohren, Aussetzer). */
        HEAD
    }

    public WhisperMessage(FriendlyByteBuf buf) {
        this(buf.readResourceLocation(), buf.readEnum(Where.class),
                new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()), buf.readFloat(), buf.readFloat());
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeResourceLocation(sound);
        buf.writeEnum(where);
        buf.writeDouble(pos.x);
        buf.writeDouble(pos.y);
        buf.writeDouble(pos.z);
        buf.writeFloat(volume);
        buf.writeFloat(pitch);
    }

    public static void handle(WhisperMessage msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientSounds.receive(msg));
    }
}
