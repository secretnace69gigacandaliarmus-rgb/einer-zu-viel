package de.nacedev.einerzuviel.net;

import de.nacedev.einerzuviel.client.ClientEffects;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Startet oder beendet einen Wahrnehmungseffekt beim Spieler. */
public record EffectMessage(Effect effect, int ticks, float strength, Vec3 pos) {
    public enum Effect {
        /** Umgebung verstummt, eigene Schritte und Monster bleiben. */
        SILENCE,
        /** Eigene Schritte kommen verzoegert von hinten zurueck. strength = Verzoegerung in Ticks. */
        ECHO_STEPS,
        /** Sichtweite schrumpft langsam. strength = Anteil, der am Ende uebrig bleibt. */
        FOG,
        /** Kompassnadel zeigt auf pos. */
        COMPASS,
        /** Zusaetzlicher Spielerpfeil. pos = Stelle auf der Karte (-63 bis 63), strength = Drehung (0 bis 15). */
        MAP_ARROW,
        /** Schwarzblende. */
        BLACKOUT,
        /** Alles sofort beenden (Tod, Dimensionswechsel, Abmeldung). */
        CLEAR
    }

    public EffectMessage(FriendlyByteBuf buf) {
        this(buf.readEnum(Effect.class), buf.readVarInt(), buf.readFloat(),
                new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()));
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeEnum(effect);
        buf.writeVarInt(ticks);
        buf.writeFloat(strength);
        buf.writeDouble(pos.x);
        buf.writeDouble(pos.y);
        buf.writeDouble(pos.z);
    }

    public static void handle(EffectMessage msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientEffects.receive(msg));
    }
}
