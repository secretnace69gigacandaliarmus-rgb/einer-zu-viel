package de.nacedev.einerzuviel.event;

import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.core.Snapshot;
import de.nacedev.einerzuviel.core.logic.Place;
import de.nacedev.einerzuviel.core.logic.PresenceState;
import de.nacedev.einerzuviel.event.scene.Approach;
import de.nacedev.einerzuviel.event.scene.Blackout;
import de.nacedev.einerzuviel.event.scene.CopiedRoom;
import de.nacedev.einerzuviel.event.scene.CounterTunnel;
import de.nacedev.einerzuviel.event.scene.FlowerArc;
import de.nacedev.einerzuviel.event.scene.LieScenes;
import de.nacedev.einerzuviel.event.scene.Nest;
import de.nacedev.einerzuviel.event.scene.SightScenes;
import de.nacedev.einerzuviel.event.scene.SoundScenes;
import de.nacedev.einerzuviel.event.scene.TraceScenes;
import de.nacedev.einerzuviel.event.scene.WorldScenes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import static de.nacedev.einerzuviel.core.logic.PresenceState.BELOW;
import static de.nacedev.einerzuviel.core.logic.PresenceState.FAR;
import static de.nacedev.einerzuviel.core.logic.PresenceState.FOLLOWS;
import static de.nacedev.einerzuviel.core.logic.PresenceState.IN_HOUSE;
import static de.nacedev.einerzuviel.core.logic.PresenceState.WATCHES;

/**
 * Der Katalog aller Ereignisse mit Phase, Gewicht, Sperrzeit (in Minecraft-Tagen), Anspannung und Bedingungen.
 * Die Gewichte sind mit einer Simulation ueber viele Spielstunden abgestimmt.
 */
public final class Events {
    private Events() {}

    private static final Map<String, HorrorEvent> ALL = new LinkedHashMap<>();

    static {
        // ---- Geraeusche
        add("schritt", "ton", 1, 14, 0.6f, 8, on(FOLLOWS), Events::outsideAlone, SoundScenes.StepTooMany::new);
        add("versatz", "ton", 2, 7, 2f, 12, on(FOLLOWS), c -> outsideAlone(c) && c.now().moving(), SoundScenes.EchoSteps::new);
        add("nachhall", "ton", 2, 12, 1.2f, 14, on(IN_HOUSE), c -> homeWithin(c, 9, 48) && !c.mind().routines.isEmpty(), SoundScenes.Reverb::new);
        add("nachgemacht", "ton", 1, 6, 0.8f, 6, on(), c -> homeWithin(c, 0, 40), SoundScenes.Aftersound::new);
        add("ruf", "ton", 1, 6, 1f, 6, on(FAR, WATCHES, FOLLOWS), Events::openAir, SoundScenes.WrongCall::new);
        add("stille", "ton", 1, 5, 2f, 10, on(), c -> openAir(c) || c.now().place() == Place.CAVE, SoundScenes.Hush::new);
        add("klopfen", "ton", 2, 8, 2f, 16, on(WATCHES), c -> atHome(c) && c.now().night(), SoundScenes.Knocking::new);
        add("dielen", "ton", 2, 6, 1.5f, 12, on(BELOW), c -> atHome(c) && c.mind().trail.stillTicks() >= 100, SoundScenes.UnderFloor::new);
        add("stimme", "ton", 2, 7, 1.5f, 14, on(BELOW), c -> c.now().place() == Place.CAVE && c.now().alone(), SoundScenes.VoiceInStone::new);
        add("atem", "ton", 2, 5, 2.5f, 14, on(), c -> c.now().alone() && (c.now().dark() || c.now().night()), SoundScenes.Breath::new);

        // ---- Das Spiel luegt
        add("bett", "luege", 2, 5, 6f, 8, on(), c -> c.now().homeKnown() && (c.now().place() == Place.HOME || c.now().night()), LieScenes.BedTaken::new);
        add("einszwei", "luege", 3, 5, 5f, 10, on(), c -> c.now().homeKnown() && c.level().players().size() == 1, LieScenes.OneOfTwo::new);
        add("pfeil", "luege", 3, 5, 4f, 10, on(), c -> carries(c, Items.FILLED_MAP), LieScenes.SecondArrow::new);
        add("nadel", "luege", 2, 5, 3f, 8, on(), c -> carries(c, Items.COMPASS), LieScenes.Needle::new);

        // ---- Spuren
        add("tuer", "spur", 1, 7, 1f, 5, on(IN_HOUSE), c -> homeWithin(c, 18, 200), TraceScenes.DoorMoved::new);
        add("truhe", "spur", 2, 5, 1.5f, 4, on(IN_HOUSE), c -> homeWithin(c, 16, 200), TraceScenes.ChestSwap::new);
        add("verrueckt", "spur", 1, 6, 1.2f, 4, on(IN_HOUSE), c -> homeWithin(c, 16, 200), TraceScenes.Shifted::new);
        add("fackel", "spur", 2, 4, 1.5f, 5, on(), c -> !c.mind().arcs.torches.isEmpty(), TraceScenes.FallenTorch::new);
        add("blumen", "spur", 2, 6, 8f, 4, on(), c -> homeWithin(c, 0, 120) && c.mind().arcs.flowers == null, FlowerArc::new);
        add("kuerbis", "spur", 2, 3, 4f, 4, on(), c -> homeWithin(c, 0, 120), TraceScenes.PumpkinFace::new);
        add("mitbringsel", "spur", 3, 6, 3f, 8, on(), c -> homeWithin(c, 0, 160) && !c.mind().lost.isEmpty(), TraceScenes.Gift::new);
        add("stollen", "spur", 2, 8, 3f, 18, on(BELOW), c -> c.now().place() == Place.CAVE, CounterTunnel::new);
        once("zimmer", "spur", 3, 14, 20f, 20, on(BELOW), c -> c.now().place() == Place.CAVE && c.mind().arcs.roomTemplate != null, CopiedRoom::new);
        once("nest", "spur", 3, 12, 20f, 10, on(IN_HOUSE), c -> homeWithin(c, 8, 160), Nest::new);

        // ---- Gestalt
        add("waldrand", "gestalt", 2, 13, 1.2f, 16, on(WATCHES), Events::openAir, SightScenes.TreeLine::new);
        add("augenwinkel", "gestalt", 3, 11, 1.5f, 14, on(FOLLOWS), Events::outsideAlone, SightScenes.EyeCorner::new);
        add("huegel", "gestalt", 2, 10, 1.5f, 14, on(WATCHES), Events::openAir, SightScenes.Ridge::new);
        add("gruss", "gestalt", 3, 11, 2f, 20, on(WATCHES), c -> openAir(c) && c.now().alone(), SightScenes.Greeting::new);
        add("fenster", "gestalt", 3, 11, 2.5f, 22, on(WATCHES), c -> c.now().indoors() && c.now().night() && c.now().place() != Place.CAVE, SightScenes.AtWindow::new);
        add("probe", "gestalt", 4, 14, 2.5f, 26, on(IN_HOUSE), c -> homeWithin(c, 7, 46) && !c.now().indoors() && c.now().night() && !c.mind().routines.isEmpty(), SightScenes.Rehearsal::new);
        add("schreck", "gestalt", 4, 3, 8f, 34, on(), c -> c.now().alone() && (c.now().dark() || c.now().night()), SightScenes.SilentFright::new);

        // ---- Umgebung
        add("schauen", "welt", 1, 7, 1.2f, 8, on(FAR, WATCHES, FOLLOWS), c -> WorldScenes.enoughWitnesses(c.player()), WorldScenes.AllStare::new);
        add("nebel", "welt", 2, 4, 3f, 10, on(), c -> openAir(c) && dim(c), WorldScenes.SlowFog::new);

        // ---- Bedrohung
        add("kommt", "gefahr", 3, 12, 3f, 45, on(FOLLOWS, WATCHES), Events::vulnerable, Approach::new);
    }

    /** Folge von "kommt". Wird nie von selbst ausgewaehlt. */
    public static final HorrorEvent BLACKOUT = add("aussetzer", "gefahr", 3, 0, 0f, 0, on(), c -> false, Blackout::new);

    // ------------------------------------------------------------------ Bedingungen

    private static boolean outsideAlone(Ctx c) {
        Snapshot s = c.now();
        return s.alone() && !s.indoors() && s.place() != Place.WATER && s.place() != Place.HOME || s.alone() && s.place() == Place.CAVE;
    }

    private static boolean openAir(Ctx c) {
        return c.now().place().outdoors() || c.now().place() == Place.HOME && !c.now().indoors();
    }

    private static boolean atHome(Ctx c) {
        return c.now().place() == Place.HOME && c.now().indoors();
    }

    private static boolean homeWithin(Ctx c, double min, double max) {
        return c.now().homeKnown() && c.now().homeDistance() >= min && c.now().homeDistance() <= max;
    }

    /** Nacht oder Daemmerung. */
    private static boolean dim(Ctx c) {
        long t = c.level().getDayTime() % 24000L;
        return c.now().night() || t > 11800 || t < 600;
    }

    private static boolean vulnerable(Ctx c) {
        Snapshot s = c.now();
        boolean dark = s.night() && !s.indoors() || s.place() == Place.CAVE;
        return dark && s.alone() && s.light() <= 7 && s.place() != Place.WATER && s.place() != Place.HOME && s.homeDistance() > 24;
    }

    private static boolean carries(Ctx c, Item item) {
        for (ItemStack stack : c.player().getInventory().items) {
            if (stack.is(item)) return true;
        }
        return c.player().getOffhandItem().is(item);
    }

    // ------------------------------------------------------------------ Verzeichnis

    private static Set<PresenceState> on(PresenceState... states) {
        return states.length == 0 ? Set.of() : EnumSet.copyOf(List.of(states));
    }

    private static HorrorEvent add(String id, String group, int stage, float weight, float cooldown, float tension,
                                   Set<PresenceState> states, Predicate<Ctx> condition, Function<Ctx, Scene> scene) {
        return put(new HorrorEvent(id, group, stage, weight, cooldown, tension, states, false, condition, scene));
    }

    private static HorrorEvent once(String id, String group, int stage, float weight, float cooldown, float tension,
                                    Set<PresenceState> states, Predicate<Ctx> condition, Function<Ctx, Scene> scene) {
        return put(new HorrorEvent(id, group, stage, weight, cooldown, tension, states, true, condition, scene));
    }

    private static HorrorEvent put(HorrorEvent e) {
        ALL.put(e.id(), e);
        return e;
    }

    public static Iterable<HorrorEvent> all() {
        return ALL.values();
    }

    public static Set<String> ids() {
        return ALL.keySet();
    }

    @Nullable
    public static HorrorEvent byId(String id) {
        return ALL.get(id);
    }
}
