package de.nacedev.einerzuviel.core;

import de.nacedev.einerzuviel.EinerZuViel;
import de.nacedev.einerzuviel.config.Config;
import de.nacedev.einerzuviel.core.logic.EventPicker;
import de.nacedev.einerzuviel.core.logic.Pacing;
import de.nacedev.einerzuviel.core.logic.Place;
import de.nacedev.einerzuviel.core.logic.PresenceState;
import de.nacedev.einerzuviel.core.logic.Progress;
import de.nacedev.einerzuviel.event.Events;
import de.nacedev.einerzuviel.event.HorrorEvent;
import de.nacedev.einerzuviel.event.Scene;
import de.nacedev.einerzuviel.event.scene.FlowerArc;
import de.nacedev.einerzuviel.memory.Routine;
import de.nacedev.einerzuviel.net.EffectMessage;
import de.nacedev.einerzuviel.net.Net;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Die Regie. Sie beobachtet jeden Spieler, haelt die Anspannung im Blick und entscheidet, wann etwas passieren
 * darf, was am besten passt und wann ausdruecklich nichts passiert. Was an einem Ort moeglich ist, gibt das
 * Wesen durch seinen Zustand vor.
 */
public final class HorrorDirector {
    private HorrorDirector() {}

    private static final int MAX_WAITING = 3;
    private static final int ATTEMPTS = 4;

    private static double averageNanos;
    private static long worstNanos;
    private static int errors;

    /** Wie viele Szenen wegen eines Programmfehlers beendet werden mussten. Soll immer 0 sein. */
    public static int errors() {
        return errors;
    }

    /** Gleitender Mittelwert der Rechenzeit pro Server-Tick in Mikrosekunden, fuer alle Spieler zusammen. */
    public static double averageMicros() {
        return averageNanos / 1000.0;
    }

    /** Laengster einzelner Tick seit der letzten Abfrage in Mikrosekunden. */
    public static double takeWorstMicros() {
        double w = worstNanos / 1000.0;
        worstNanos = 0;
        return w;
    }

    public static void tick(MinecraftServer server) {
        long before = System.nanoTime();
        tickAll(server);
        long took = System.nanoTime() - before;
        averageNanos += (took - averageNanos) * 0.005;
        worstNanos = Math.max(worstNanos, took);
    }

    private static void tickAll(MinecraftServer server) {
        MindStore store = MindStore.get(server);
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) {
            PlayerMind mind = store.of(p.getUUID());
            if (!active(p, mind)) {
                quiet(p, mind);
                continue;
            }
            tickPlayer(p, mind);
        }
        if (server.getTickCount() % 1200 == 0) store.setDirty();
    }

    private static boolean active(ServerPlayer p, PlayerMind mind) {
        return Config.ENABLED.get() && !mind.optedOut && p.isAlive() && !p.isSpectator() && inScope(p.serverLevel());
    }

    private static boolean inScope(ServerLevel level) {
        return Config.DIMENSIONS.get().contains(level.dimension().location().toString());
    }

    /** Beendet alles, was bei diesem Spieler gerade laeuft. */
    public static void quiet(ServerPlayer p, PlayerMind mind) {
        if (mind.scenes.isEmpty()) return;
        mind.stopScenes();
        Net.effect(p, EffectMessage.Effect.CLEAR, 0, 0f);
    }

    private static void tickPlayer(ServerPlayer p, PlayerMind mind) {
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();

        observe(p, mind, now);
        long phase = now + p.getId();
        if (phase % 20 == 0) everySecond(p, mind, now);
        if (phase % 10 == 0) {
            mind.presence.tick(p, mind, mind.snapshot, Ctx.dice(level.random), mind.busy());
        }
        runScenes(mind);

        if (mind.nextBeat < 0) {
            mind.nextBeat = now + 1200L * Config.GRACE_MINUTES.get() + 200;
        }
        if (now >= mind.nextBeat) {
            if (automatic(p, mind, now)) beat(Ctx.of(p, mind));
            else mind.nextBeat = now + 400;
        }
    }

    /** Laeuft die Regie von selbst? (Befehle funktionieren unabhaengig davon.) */
    private static boolean automatic(ServerPlayer p, PlayerMind mind, long now) {
        return now >= mind.pausedUntil && (!p.isCreative() || Config.IN_CREATIVE.get());
    }

    private static void observe(ServerPlayer p, PlayerMind mind, long now) {
        mind.trail.tick(p, now);
        Routine routine = mind.home.contains(p.position()) && !p.isSleeping()
                ? mind.recorder.tick(p, now) : mind.recorder.finish();
        if (routine != null) mind.addRoutine(routine, now);
        if (mind.nerves.tick(p.getYRot())) {
            for (Scene s : new ArrayList<>(mind.scenes)) s.onTurnedAround();
        }
    }

    private static void everySecond(ServerPlayer p, PlayerMind mind, long now) {
        mind.snapshot = Snapshot.probe(p, mind);
        mind.activeSeconds++;
        mind.tension.secondPassed(mind.snapshot.safe(), mind.nerves.value());
        mind.habits.steps += mind.trail.takeTotalSteps();
        mind.habits.lookBehinds += mind.nerves.takeLookBehinds();
        if (mind.trail.stillTicks() > 20) mind.habits.secondsStill++;
        if (automatic(p, mind, now)) {
            mind.learn(Progress.PER_SECOND);
            if (mind.cycleComplete() && !mind.busy()) {
                mind.beginNextCycle(now);
                mind.presence.rest();
            }
        }
        if (mind.activeSeconds % 8 == 0) {
            FlowerArc.tick(Ctx.of(p, mind));
        }
    }

    private static void runScenes(PlayerMind mind) {
        if (mind.scenes.isEmpty()) return;
        for (Scene s : new ArrayList<>(mind.scenes)) {
            try {
                if (!s.isDone() && !s.waiting() && s.yieldsToDanger() && mind.snapshot.danger()) {
                    s.close();
                }
                if (!s.isDone()) s.run();
            } catch (RuntimeException e) {
                errors++;
                EinerZuViel.LOGGER.error("Ereignis {} wurde wegen eines Fehlers beendet", s.event().id(), e);
                s.close();
            }
            if (s.isDone()) {
                s.close();
                mind.scenes.remove(s);
            }
        }
    }

    // ------------------------------------------------------------------ Auswahl

    private static void beat(Ctx c) {
        PlayerMind mind = c.mind();
        Snapshot s = c.now();
        boolean wrongTime = Config.ONLY_AT_NIGHT.get() && !s.night() && s.place() != Place.CAVE;
        if (mind.tension.resting() || s.danger() || mind.busy() || c.player().isSleeping() || wrongTime) {
            mind.nextBeat = c.time() + Pacing.postponeTicks(c.dice());
            return;
        }
        if (mind.presence.state() == PresenceState.RESTS || c.dice().chance(EventPicker.nothingShare(mind.nerves.value()))) {
            // Absichtlich nichts. Wer immer etwas erwartet, soll auch enttaeuscht werden.
            mind.note("(nichts)", c.time());
            schedule(c);
            if (mind.presence.state() == PresenceState.RESTS) mind.nextBeat = c.time() + (mind.nextBeat - c.time()) / 2;
            return;
        }
        dropStale(mind);
        List<HorrorEvent> possible = new ArrayList<>();
        for (HorrorEvent e : Events.all()) {
            if (Config.eventEnabled(e.id()) && !running(mind, e) && e.possible(c)) possible.add(e);
        }
        for (int i = 0; i < ATTEMPTS && !possible.isEmpty(); i++) {
            HorrorEvent e = choose(c, possible);
            if (e == null) break;
            if (launch(c, e, false) == null) {
                schedule(c);
                Scene started = mind.scenes.get(mind.scenes.size() - 1);
                if (started.isArmed()) {
                    // Nur vorgemerkt, passiert ist noch nichts. Also nicht die volle Pause abwarten.
                    mind.nextBeat = c.time() + (mind.nextBeat - c.time()) / 2;
                }
                return;
            }
            possible.remove(e);
        }
        mind.nextBeat = c.time() + Pacing.postponeTicks(c.dice());
    }

    /** Hoechstens drei Ereignisse warten auf ihren Ausloeser. Das aelteste macht dann Platz. */
    private static void dropStale(PlayerMind mind) {
        List<Scene> armed = mind.scenes.stream().filter(Scene::isArmed).toList();
        if (armed.size() >= MAX_WAITING) {
            armed.get(0).close();
            mind.scenes.remove(armed.get(0));
        }
    }

    private static boolean running(PlayerMind mind, HorrorEvent e) {
        return mind.scenes.stream().anyMatch(s -> s.event().id().equals(e.id()));
    }

    @Nullable
    private static HorrorEvent choose(Ctx c, List<HorrorEvent> possible) {
        List<EventPicker.Option> options = new ArrayList<>();
        for (HorrorEvent e : possible) {
            PlayerMind.Seen seen = c.mind().seen(e.id());
            float w = e.weight();
            if (e.group().equals("gefahr")) w *= 1f + 2f * c.mind().presence.irritation();
            options.add(new EventPicker.Option(e.id(), e.group(), w, seen.last, seen.uses, e.cooldownTicks()));
        }
        EventPicker.Option o = EventPicker.pick(options, c.time(), c.mind().recentGroups, c.dice());
        return o == null ? null : Events.byId(o.id());
    }

    private static void schedule(Ctx c) {
        PlayerMind mind = c.mind();
        mind.nextBeat = c.time() + Pacing.nextDelayTicks(c.dice(), mind.stage(), c.now().night(), c.now().alone(),
                mind.tension.buildUp(), Config.FREQUENCY.get().floatValue());
    }

    /** Startet ein Ereignis sofort (Befehl, Folge einer Szene). @return null bei Erfolg, sonst der Grund als Schluessel (reason.einerzuviel.*) */
    @Nullable
    public static String launch(Ctx c, HorrorEvent event) {
        return launch(c, event, true);
    }

    @Nullable
    private static String launch(Ctx c, HorrorEvent event, boolean onDemand) {
        Scene scene = null;
        try {
            scene = event.scene().apply(c);
            if (scene.begin(event, onDemand)) {
                c.mind().scenes.add(scene);
                return null;
            }
            scene.close();
            return scene.problem() == null ? "not_here" : scene.problem();
        } catch (RuntimeException e) {
            errors++;
            EinerZuViel.LOGGER.error("Ereignis {} konnte nicht starten", event.id(), e);
            if (scene != null) scene.close();
            return "error";
        }
    }
}
