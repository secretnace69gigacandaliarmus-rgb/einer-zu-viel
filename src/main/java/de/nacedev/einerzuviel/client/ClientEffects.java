package de.nacedev.einerzuviel.client;

import de.nacedev.einerzuviel.net.EffectMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * Laufende Wahrnehmungseffekte beim Spieler. Jeder Effekt hat eine Restzeit und endet von selbst, auch wenn
 * der Server nichts mehr schickt.
 */
public final class ClientEffects {
    private ClientEffects() {}

    private static int silence;
    private static boolean silenceTotal;

    private static int echo;
    private static int echoDelay = 10;

    private static int fogLeft;
    private static int fogTotal;
    private static float fogTarget = 1f;
    private static float fog = 1f;

    private static int compass;
    private static Vec3 compassPos = Vec3.ZERO;

    private static int arrow;
    private static int arrowRotation;
    private static Vec3 arrowPos = Vec3.ZERO;

    private static final int FADE_IN = 12;
    private static final int FADE_OUT = 44;
    private static int dark;
    private static int darkTotal;

    public static void receive(EffectMessage msg) {
        switch (msg.effect()) {
            case SILENCE -> {
                silence = msg.ticks();
                silenceTotal = msg.strength() > 1.5f;
                if (silence > 0) ClientSounds.onSilence(silenceTotal);
            }
            case ECHO_STEPS -> {
                echo = msg.ticks();
                echoDelay = Mth.clamp(Math.round(msg.strength()), 4, 30);
            }
            case FOG -> {
                fogLeft = msg.ticks();
                fogTotal = Math.max(1, msg.ticks());
                fogTarget = msg.strength();
            }
            case COMPASS -> {
                compass = msg.ticks();
                compassPos = msg.pos();
            }
            case MAP_ARROW -> {
                arrow = msg.ticks();
                arrowPos = msg.pos();
                arrowRotation = Math.round(msg.strength());
            }
            case BLACKOUT -> {
                dark = msg.ticks();
                darkTotal = msg.ticks();
            }
            case CLEAR -> clear();
        }
    }

    public static void clear() {
        silence = 0;
        echo = 0;
        fogLeft = 0;
        compass = 0;
        arrow = 0;
        dark = 0;
        ClientSounds.clear();
    }

    /** Beim Verlassen der Welt auch den Nebel sofort zuruecksetzen. */
    public static void reset() {
        clear();
        fog = 1f;
    }

    public static void tick(Minecraft mc) {
        if (silence > 0) silence--;
        if (echo > 0) echo--;
        if (compass > 0) compass--;
        if (arrow > 0) arrow--;
        if (dark > 0) dark--;
        tickFog();
        MapArrow.tick(mc, arrow > 0 ? arrowPos : null, arrowRotation);
    }

    /** Schrumpft ueber die erste Haelfte, haelt kurz und weitet sich genauso langsam wieder. */
    private static void tickFog() {
        float goal = 1f;
        if (fogLeft > 0) {
            fogLeft--;
            float p = 1f - (float) fogLeft / fogTotal;
            float shape = smooth(p / 0.55f) * (1f - smooth((p - 0.72f) / 0.28f));
            goal = 1f - (1f - fogTarget) * shape;
        }
        // auch bei vorzeitigem Ende nie sprunghaft
        fog += Mth.clamp(goal - fog, -0.004f, 0.0015f);
    }

    private static float smooth(float t) {
        t = Mth.clamp(t, 0f, 1f);
        return t * t * (3f - 2f * t);
    }

    // ------------------------------------------------------------------ Abfragen

    public static boolean silent() {
        return silence > 0;
    }

    public static boolean totallySilent() {
        return silence > 0 && silenceTotal || deaf();
    }

    public static boolean echoing() {
        return echo > 0;
    }

    public static int echoDelay() {
        return echoDelay;
    }

    /** Anteil der normalen Sichtweite, 1 = unveraendert. */
    public static float fog() {
        return fog;
    }

    @Nullable
    public static Vec3 compassTarget() {
        return compass > 0 ? compassPos : null;
    }

    /** Deckkraft der Schwarzblende. */
    public static float darkness(float partial) {
        if (dark <= 0) return 0f;
        float left = Math.max(0f, dark - partial);
        float passed = darkTotal - left;
        return Math.min(Mth.clamp(passed / FADE_IN, 0f, 1f), smooth(left / FADE_OUT));
    }

    /** Waehrend der Schwarzblende gehorcht der Koerper nicht. */
    public static boolean frozen() {
        return dark > FADE_OUT / 2;
    }

    private static boolean deaf() {
        return dark > FADE_OUT && dark < darkTotal - FADE_IN;
    }
}
