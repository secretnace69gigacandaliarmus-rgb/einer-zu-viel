package de.nacedev.einerzuviel.selftest;

import de.nacedev.einerzuviel.EinerZuViel;
import de.nacedev.einerzuviel.config.Config;
import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.core.HorrorDirector;
import de.nacedev.einerzuviel.core.MindStore;
import de.nacedev.einerzuviel.core.PlayerMind;
import de.nacedev.einerzuviel.core.Snapshot;
import de.nacedev.einerzuviel.core.logic.Progress;
import de.nacedev.einerzuviel.event.Events;
import de.nacedev.einerzuviel.event.Scene;
import de.nacedev.einerzuviel.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Ablauf eines Tests: Schritte der Reihe nach, jeder mit eigener Frist und verstaendlicher Fehlermeldung.
 * Am Ende prueft jeder Test automatisch, dass nichts zurueckbleibt und der Spieler keinen Schaden genommen hat.
 */
final class Run {
    private record Step(String what, int max, BooleanSupplier done) {}

    private static int count;

    final GameTestHelper helper;
    final ServerLevel level;
    final Site site;
    Fake fake;
    PlayerMind mind;
    private final String name;
    private final List<Step> steps = new ArrayList<>();
    private final List<Fake> others = new ArrayList<>();
    private Runnable each = () -> {};
    private int index;
    private int age;
    private String failure;
    private boolean mayHurt;

    Run(GameTestHelper helper, String name) {
        this.helper = helper;
        this.level = helper.getLevel();
        this.name = name;
        // Jeder Test bekommt sein eigenes Gelaende, weit weg von den anderen.
        this.site = new Site(level, new BlockPos(3000 + 640 * count++, -60, 0));
        this.level.setDayTime(6000);
        for (GameRules.Key<GameRules.BooleanValue> rule : List.of(GameRules.RULE_DOMOBSPAWNING, GameRules.RULE_WEATHER_CYCLE,
                GameRules.RULE_DOINSOMNIA, GameRules.RULE_DO_PATROL_SPAWNING, GameRules.RULE_DO_TRADER_SPAWNING)) {
            level.getGameRules().getRule(rule).set(false, level.getServer());
        }
        level.setWeatherParameters(1000000, 0, false, false);
    }

    // ------------------------------------------------------------------ Aufbau

    /** Der Spieler kommt an, sein Gedaechtnis ist leer, die Regie macht nichts von selbst. */
    Run join(Vec3 pos, float yaw, int stage) {
        then(() -> {
            fake = Fake.join(level, "Testspieler", pos, yaw);
            MindStore store = MindStore.get(level.getServer());
            store.reset(fake.player.getUUID());
            mind = store.of(fake.player.getUUID());
            mind.imitation = Progress.stageStart(stage) + (stage == 4 ? 20f : 5f);
            mind.pausedUntil = Long.MAX_VALUE / 2;
        });
        return until("Chunks um den Spieler laden", 30000, () -> {
            int ready = 0;
            for (int x = -5; x <= 5; x++) {
                for (int z = -5; z <= 5; z++) {
                    if (level.isPositionEntityTicking(fake.player.blockPosition().offset(x * 16, 0, z * 16))) ready++;
                }
            }
            if (age % 5000 == 0) {
                EinerZuViel.LOGGER.info("[Selbsttest] {} Ticks: {} von 121 Chunks bereit, Spieler {} in Chunk {}, {}, Quelle: {}", age, ready,
                        fake.player.position(), fake.player.chunkPosition(), fake.player.getLastSectionPos(), level.getChunkSource().gatherStats());
            }
            return ready == 121;
        }).idle(25);
    }

    Fake other(String name, Vec3 pos, float yaw) {
        Fake f = Fake.join(level, name, pos, yaw);
        others.add(f);
        return f;
    }

    Run then(Runnable action) {
        steps.add(new Step(null, 1, () -> {
            action.run();
            return true;
        }));
        return this;
    }

    Run idle(int ticks) {
        steps.add(new Step("warten", ticks + 1, () -> age >= ticks));
        return this;
    }

    Run until(String what, int max, BooleanSupplier done) {
        steps.add(new Step(what, max, done));
        return this;
    }

    Run check(String what, BooleanSupplier condition) {
        steps.add(new Step(what, 1, condition));
        return this;
    }

    /** Als Schritt: laeuft ab dann in jedem Tick mit. */
    Run each(Runnable r) {
        return then(() -> each = r);
    }

    /** Aus einem laufenden Schritt heraus: laeuft ab sofort in jedem Tick mit. */
    void hook(Runnable r) {
        each = r;
    }

    /** Fuer Tests, in denen der Spieler absichtlich verletzt wird. */
    Run mayHurt() {
        mayHurt = true;
        return this;
    }

    /** Startet ein Ereignis wie der Befehl. */
    Run launch(String id) {
        return then(() -> {
            String reason = start(id);
            if (reason != null) throw new IllegalStateException("Ereignis startet nicht: " + reason);
        });
    }

    String start(String id) {
        mind.snapshot = Snapshot.probe(fake.player, mind);
        long before = System.nanoTime();
        String reason = HorrorDirector.launch(Ctx.of(fake.player, mind), Events.byId(id));
        EinerZuViel.LOGGER.info("[Selbsttest] Start von {} dauerte {} ms", id, String.format("%.2f", (System.nanoTime() - before) / 1.0e6));
        return reason;
    }

    boolean running(String id) {
        return mind.scenes.stream().anyMatch(s -> s.event().id().equals(id));
    }

    boolean happened(String id) {
        return mind.seen(id).uses > 0;
    }

    Scene scene(String id) {
        return mind.scenes.stream().filter(s -> s.event().id().equals(id)).findFirst().orElse(null);
    }

    Run happens(String id, int max) {
        return until("Ereignis " + id + " tritt ein", max, () -> happened(id));
    }

    Run ends(String id, int max) {
        return until("Ereignis " + id + " endet von selbst", max, () -> !running(id));
    }

    // ------------------------------------------------------------------ Ablauf

    void go() {
        String only = System.getProperty("einerzuviel.nur", "").toLowerCase();
        if (!only.isBlank() && Arrays.stream(only.split(",")).noneMatch(part -> name.toLowerCase().contains(part.strip()))) {
            helper.succeed();
            return;
        }
        helper.startSequence()
                .thenWaitUntil(() -> {
                    if (!advance()) throw new GameTestAssertException(name + ": " + where());
                })
                .thenExecute(() -> {
                    if (failure != null) throw new GameTestAssertException(failure);
                })
                .thenSucceed();
    }

    private String where() {
        return index < steps.size() ? "Schritt " + index + " (" + steps.get(index).what() + "), Tick " + age : "fertig";
    }

    private boolean advance() {
        try {
            if (fake != null) fake.tick();
            others.forEach(Fake::tick);
            each.run();
            if (fake != null && fake.damageTaken > 0 && !mayHurt) {
                throw new IllegalStateException("Der Spieler hat Schaden genommen bei " + fake.player.position());
            }
            while (index < steps.size()) {
                Step s = steps.get(index);
                age++;
                if (s.done().getAsBoolean()) {
                    index++;
                    age = 0;
                    if (s.what() == null) continue;
                    return false;
                }
                if (age >= s.max()) throw new IllegalStateException("nicht erfuellt nach " + age + " Ticks: " + s.what());
                return false;
            }
            finish();
        } catch (Throwable t) {
            failure = name + ": " + (t instanceof IllegalStateException ? t.getMessage() : t.toString()) + state();
            EinerZuViel.LOGGER.error("[Selbsttest] {} FEHLER: {}", name, failure, t);
            cleanup();
            return true;
        }
        EinerZuViel.LOGGER.info("[Selbsttest] {} bestanden", name);
        cleanup();
        return true;
    }

    private String state() {
        if (mind == null || fake == null) return "";
        return " [Phase " + mind.stage() + ", Wesen " + mind.presence.state() + " bei " + mind.presence.position() + ", Szenen "
                + mind.scenes.stream().map(s -> s.event().id()).toList() + ", Anspannung " + mind.tension.value()
                + ", naechste Gelegenheit in " + (mind.nextBeat - level.getGameTime()) + ", Leben " + fake.player.getHealth()
                + ", Tageszeit " + level.getDayTime() % 24000 + ", " + mind.snapshot + "]";
    }

    /** Gilt fuer jeden Test: nichts bleibt zurueck, kein Schaden. */
    private void finish() {
        if (fake == null) return;
        if (fake.damageTaken > 0 && !mayHurt) throw new IllegalStateException("Der Spieler hat Schaden genommen: " + fake.damageTaken);
        if (HorrorDirector.errors() > 0) throw new IllegalStateException("Eine Szene ist abgestuerzt, siehe Log");
        if (!mind.scenes.isEmpty()) throw new IllegalStateException("Es laeuft noch: " + mind.scenes.get(0).event().id());
        for (Entity e : level.getAllEntities()) {
            if (e != null && e.getType() == ModRegistry.PRESENCE.get() && !e.isRemoved()) {
                throw new IllegalStateException("Eine Gestalt ist uebrig geblieben bei " + e.position());
            }
        }
    }

    private void cleanup() {
        Defaults.restore();
        if (mind != null) mind.stopScenes();
        if (fake != null) fake.leave();
        others.forEach(Fake::leave);
        level.getServer().getGameRules().getRule(GameRules.RULE_MOBGRIEFING).set(true, level.getServer());
    }

    /** Setzt alle Einstellungen nach einem Test zurueck. */
    static final class Defaults {
        static void restore() {
            Config.ENABLED.set(true);
            Config.FREQUENCY.set(1.0);
            Config.PROGRESS.set(1.0);
            Config.GRACE_MINUTES.set(15);
            Config.ONLY_AT_NIGHT.set(false);
            Config.IN_CREATIVE.set(false);
            Config.DIMENSIONS.set(List.of("minecraft:overworld"));
            Config.DISABLED_EVENTS.set(List.of());
            Config.ALLOW_OPT_OUT.set(true);
            Config.CHANGE_WORLD.set(true);
            Config.CHANGE_CONTAINERS.set(true);
            Config.BUILD_STRUCTURES.set(true);
            Config.BLACKOUTS.set(true);
            Config.BLACKOUT_SKIPS_TIME.set(true);
        }
    }
}
