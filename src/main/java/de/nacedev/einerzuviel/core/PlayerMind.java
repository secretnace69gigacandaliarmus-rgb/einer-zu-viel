package de.nacedev.einerzuviel.core;

import de.nacedev.einerzuviel.config.Config;
import de.nacedev.einerzuviel.core.logic.Nerves;
import de.nacedev.einerzuviel.core.logic.Progress;
import de.nacedev.einerzuviel.core.logic.Tension;
import de.nacedev.einerzuviel.event.HorrorEvent;
import de.nacedev.einerzuviel.event.Scene;
import de.nacedev.einerzuviel.memory.Arcs;
import de.nacedev.einerzuviel.memory.Habits;
import de.nacedev.einerzuviel.memory.HomeMemory;
import de.nacedev.einerzuviel.memory.Routine;
import de.nacedev.einerzuviel.memory.RoutineRecorder;
import de.nacedev.einerzuviel.memory.Trail;
import de.nacedev.einerzuviel.presence.Presence;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Alles, was das Wesen ueber einen Spieler weiss. Jeder Spieler hat sein eigenes, deshalb erlebt im
 * Mehrspieler jeder etwas anderes.
 */
public final class PlayerMind {
    /** Wann und wie oft ein Ereignis schon da war. */
    public static final class Seen {
        public long last = -1;
        public int uses;
        public boolean thisCycle;
    }

    public record LogEntry(long time, String event) {}

    private static final int MAX_ROUTINES = 4;
    private static final int MAX_LOST = 6;

    // ---- gespeichert
    public float imitation;
    public int cycle;
    public long activeSeconds;
    public long nextBeat = -1;
    public boolean optedOut;
    public long pausedUntil;
    public final Tension tension = new Tension();
    public final HomeMemory home = new HomeMemory();
    public final Habits habits = new Habits();
    public final Arcs arcs = new Arcs();
    public final List<Routine> routines = new ArrayList<>();
    public final List<ItemStack> lost = new ArrayList<>();
    public final Map<String, Seen> history = new HashMap<>();
    public final List<String> recentGroups = new ArrayList<>();

    // ---- fluechtig
    public final Trail trail = new Trail();
    public final RoutineRecorder recorder = new RoutineRecorder();
    public final Nerves nerves = new Nerves();
    public final Presence presence = new Presence();
    public final List<Scene> scenes = new ArrayList<>();
    public final List<LogEntry> log = new ArrayList<>();
    public Snapshot snapshot = Snapshot.EMPTY;
    public long lastRoutine = -100000;
    /** Wann zuletzt wirklich etwas passiert ist. */
    public long lastHappened = -100000;
    /** Bis dahin ist der Spieler unverwundbar (Aussetzer). */
    public long protectedUntil;

    public int stage() {
        return Progress.stage(imitation);
    }

    public void learn(float amount) {
        imitation = Math.min(100f, imitation + amount * Config.PROGRESS.get().floatValue());
    }

    /** Nach einem vollen Durchlauf wird es still, spaeter beginnt es weiter hinten von vorn. */
    public boolean cycleComplete() {
        return imitation >= 100f;
    }

    public void beginNextCycle(long now) {
        cycle++;
        imitation = Progress.RESTART_AT;
        history.values().forEach(s -> {
            s.thisCycle = false;
            s.uses = s.uses / 2;
        });
        arcs.room = null;
        arcs.nest = null;
        pausedUntil = now + 24000L * 2;
    }

    public void addRoutine(Routine routine, long now) {
        routines.add(routine);
        if (routines.size() > MAX_ROUTINES) routines.remove(0);
        if (now - lastRoutine > 4800) {
            learn(Progress.PER_ROUTINE);
            lastRoutine = now;
        }
    }

    public void addLost(ItemStack stack) {
        if (stack.isEmpty()) return;
        lost.add(stack.copy());
        if (lost.size() > MAX_LOST) lost.remove(0);
    }

    public Seen seen(String id) {
        return history.computeIfAbsent(id, k -> new Seen());
    }

    /** Ein Ereignis ist wirklich eingetreten (nicht nur vorgemerkt). */
    public void remember(HorrorEvent event, long now) {
        lastHappened = now;
        Seen s = seen(event.id());
        s.last = now;
        s.uses++;
        s.thisCycle = true;
        recentGroups.add(event.group());
        if (recentGroups.size() > 4) recentGroups.remove(0);
        tension.add(event.tension());
        note(event.id(), now);
    }

    public void note(String what, long now) {
        log.add(new LogEntry(now, what));
        if (log.size() > 30) log.remove(0);
    }

    /**
     * Darf ein vorgemerktes Ereignis jetzt zuschlagen? Nicht, waehrend etwas anderes laeuft, und nicht direkt
     * danach. Zwei Ereignisse innerhalb von Sekunden wuerden wie ein Drehbuch wirken.
     */
    public boolean calm(long now) {
        return !busy() && now - lastHappened >= 600;
    }

    /** Laeuft gerade eine Szene, die nicht nur auf ihren Ausloeser wartet? */
    public boolean busy() {
        for (Scene s : scenes) {
            if (!s.waiting()) return true;
        }
        return false;
    }

    public void stopScenes() {
        for (Scene s : new ArrayList<>(scenes)) {
            s.close();
        }
        scenes.clear();
        presence.clear();
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putFloat("Imitation", imitation);
        tag.putInt("Cycle", cycle);
        tag.putLong("Seconds", activeSeconds);
        tag.putLong("NextBeat", nextBeat);
        tag.putBoolean("OptedOut", optedOut);
        tag.putLong("PausedUntil", pausedUntil);
        tag.putFloat("Tension", tension.value());
        tag.putBoolean("Resting", tension.resting());
        tag.put("Home", home.save());
        tag.put("Habits", habits.save());
        tag.put("Arcs", arcs.save());
        ListTag r = new ListTag();
        routines.forEach(x -> r.add(x.save()));
        tag.put("Routines", r);
        ListTag l = new ListTag();
        lost.forEach(x -> l.add(x.save(new CompoundTag())));
        tag.put("Lost", l);
        ListTag h = new ListTag();
        history.forEach((id, s) -> {
            CompoundTag t = new CompoundTag();
            t.putString("Id", id);
            t.putLong("Last", s.last);
            t.putInt("Uses", s.uses);
            t.putBoolean("Cycle", s.thisCycle);
            h.add(t);
        });
        tag.put("History", h);
        return tag;
    }

    public static PlayerMind load(CompoundTag tag) {
        PlayerMind m = new PlayerMind();
        m.imitation = tag.getFloat("Imitation");
        m.cycle = tag.getInt("Cycle");
        m.activeSeconds = tag.getLong("Seconds");
        m.nextBeat = tag.getLong("NextBeat");
        m.optedOut = tag.getBoolean("OptedOut");
        m.pausedUntil = tag.getLong("PausedUntil");
        m.tension.restore(tag.getFloat("Tension"), tag.getBoolean("Resting"));
        m.home.load(tag.getCompound("Home"));
        m.habits.load(tag.getCompound("Habits"));
        m.arcs.load(tag.getCompound("Arcs"));
        ListTag r = tag.getList("Routines", Tag.TAG_COMPOUND);
        for (int i = 0; i < r.size(); i++) {
            Routine routine = Routine.load(r.getCompound(i));
            if (routine.frames() > 1) m.routines.add(routine);
        }
        ListTag l = tag.getList("Lost", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            ItemStack stack = ItemStack.of(l.getCompound(i));
            if (!stack.isEmpty()) m.lost.add(stack);
        }
        ListTag h = tag.getList("History", Tag.TAG_COMPOUND);
        for (int i = 0; i < h.size(); i++) {
            CompoundTag t = h.getCompound(i);
            Seen s = m.seen(t.getString("Id"));
            s.last = t.getLong("Last");
            s.uses = t.getInt("Uses");
            s.thisCycle = t.getBoolean("Cycle");
        }
        return m;
    }
}
