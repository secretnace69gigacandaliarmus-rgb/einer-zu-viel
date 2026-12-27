package de.nacedev.einerzuviel.config;

import net.minecraftforge.common.ForgeConfigSpec;

import java.util.List;

/**
 * Einstellungen. config/einerzuviel-common.toml gilt fuer Welt bzw. Server,
 * config/einerzuviel-client.toml fuer den einzelnen Spieler.
 */
public final class Config {
    private Config() {}

    public static final ForgeConfigSpec COMMON_SPEC;
    public static final ForgeConfigSpec CLIENT_SPEC;

    // Regie
    public static final ForgeConfigSpec.BooleanValue ENABLED;
    public static final ForgeConfigSpec.DoubleValue FREQUENCY;
    public static final ForgeConfigSpec.DoubleValue PROGRESS;
    public static final ForgeConfigSpec.IntValue GRACE_MINUTES;
    public static final ForgeConfigSpec.BooleanValue ONLY_AT_NIGHT;
    public static final ForgeConfigSpec.BooleanValue IN_CREATIVE;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> DIMENSIONS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> DISABLED_EVENTS;
    public static final ForgeConfigSpec.BooleanValue ALLOW_OPT_OUT;

    // Eingriffe in die Welt
    public static final ForgeConfigSpec.BooleanValue CHANGE_WORLD;
    public static final ForgeConfigSpec.BooleanValue CHANGE_CONTAINERS;
    public static final ForgeConfigSpec.BooleanValue BUILD_STRUCTURES;

    // Bedrohung
    public static final ForgeConfigSpec.BooleanValue BLACKOUTS;
    public static final ForgeConfigSpec.BooleanValue BLACKOUT_SKIPS_TIME;

    // Client
    public static final ForgeConfigSpec.DoubleValue VOLUME;
    public static final ForgeConfigSpec.BooleanValue FOG;
    public static final ForgeConfigSpec.BooleanValue SILENCE;
    public static final ForgeConfigSpec.BooleanValue SHOW_OWN_SKIN;

    static {
        ForgeConfigSpec.Builder b = new ForgeConfigSpec.Builder();

        b.comment("Wie oft und wie schnell").push("regie");
        ENABLED = b.comment("Hauptschalter fuer alle Ereignisse")
                .define("aktiv", true);
        FREQUENCY = b.comment("Haeufigkeit der Ereignisse. 0.5 = halb so oft, 2.0 = doppelt so oft. Weniger ist meistens gruseliger.")
                .defineInRange("haeufigkeit", 1.0, 0.1, 5.0);
        PROGRESS = b.comment("Wie schnell das Wesen dazulernt. 1.0 = alle vier Phasen in etwa fuenf bis acht Spielstunden.")
                .defineInRange("fortschritt", 1.0, 0.0, 20.0);
        GRACE_MINUTES = b.comment("Minuten ohne jedes Ereignis, wenn ein Spieler die Mod zum ersten Mal erlebt")
                .defineInRange("schonfristMinuten", 15, 0, 600);
        ONLY_AT_NIGHT = b.comment("Ereignisse nur nachts oder unter der Erde")
                .define("nurNachts", false);
        IN_CREATIVE = b.comment("Laeuft die Regie auch im Kreativmodus? (Befehle funktionieren dort immer)")
                .define("imKreativmodus", false);
        DIMENSIONS = b.comment("In diesen Dimensionen ist das Wesen aktiv")
                .defineListAllowEmpty(List.of("dimensionen"), () -> List.of("minecraft:overworld"), o -> o instanceof String);
        DISABLED_EVENTS = b.comment("Einzelne Ereignisse abschalten, z. B. [\"truhe\", \"schreck\"]. Alle Namen zeigt /einerzuviel liste")
                .defineListAllowEmpty(List.of("abgeschalteteEreignisse"), List::of, o -> o instanceof String);
        ALLOW_OPT_OUT = b.comment("Darf sich jeder Spieler mit /einerzuviel ich aus selbst abmelden?")
                .define("abmeldenErlaubt", true);
        b.pop();

        b.comment("Eingriffe in die Welt. Die Spielregel mobGriefing=false schaltet sie ebenfalls ab.").push("welt");
        CHANGE_WORLD = b.comment("Darf das Wesen Tueren, Fackeln, Rahmen und Blumen veraendern? Es geht nie etwas verloren.")
                .define("weltVeraendern", true);
        CHANGE_CONTAINERS = b.comment("Darf es zwei Stapel in Truhen und Faessern vertauschen?")
                .define("truhenUmraeumen", true);
        BUILD_STRUCTURES = b.comment("Darf es unter der Erde etwas anlegen (Zimmer, Nest, Gegenstollen)? Nur in natuerlichem Gestein.")
                .define("bauwerke", true);
        b.pop();

        b.comment("Die einzige echte Folge: der Aussetzer. Er macht keinen Schaden.").push("bedrohung");
        BLACKOUTS = b.comment("Wird der Spieler erwischt, kommt er dort zu sich, wo er vor etwa einer Minute war")
                .define("aussetzer", true);
        BLACKOUT_SKIPS_TIME = b.comment("Beim Aussetzer vergeht etwas Zeit (nur im Einzelspieler)")
                .define("aussetzerKostetZeit", true);
        b.pop();
        COMMON_SPEC = b.build();

        ForgeConfigSpec.Builder c = new ForgeConfigSpec.Builder();
        c.comment("Darstellung bei dir").push("client");
        VOLUME = c.comment("Lautstaerke der eigenen Geraeusche dieser Mod")
                .defineInRange("lautstaerke", 1.0, 0.0, 1.5);
        FOG = c.comment("Darf sich die Sichtweite langsam veraendern?")
                .define("nebel", true);
        SILENCE = c.comment("Darf die Mod Umgebungsgeraeusche verstummen lassen? Monster bleiben immer hoerbar.")
                .define("stille", true);
        SHOW_OWN_SKIN = c.comment("Darf die Gestalt mit der Zeit deinen Skin tragen? Aus = immer nur ein Umriss.")
                .define("eigenerSkin", true);
        c.pop();
        CLIENT_SPEC = c.build();
    }

    public static boolean eventEnabled(String id) {
        return !DISABLED_EVENTS.get().contains(id);
    }
}
