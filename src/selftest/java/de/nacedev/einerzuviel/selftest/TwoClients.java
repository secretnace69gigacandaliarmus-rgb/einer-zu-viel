package de.nacedev.einerzuviel.selftest;

import de.nacedev.einerzuviel.EinerZuViel;
import de.nacedev.einerzuviel.client.ClientEffects;
import de.nacedev.einerzuviel.config.Config;
import de.nacedev.einerzuviel.core.Ctx;
import de.nacedev.einerzuviel.core.HorrorDirector;
import de.nacedev.einerzuviel.core.MindStore;
import de.nacedev.einerzuviel.core.PlayerMind;
import de.nacedev.einerzuviel.core.Snapshot;
import de.nacedev.einerzuviel.event.Events;
import de.nacedev.einerzuviel.presence.PresenceEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Supplier;

import static de.nacedev.einerzuviel.selftest.ClientSelftest.act;
import static de.nacedev.einerzuviel.selftest.ClientSelftest.check;
import static de.nacedev.einerzuviel.selftest.ClientSelftest.figure;
import static de.nacedev.einerzuviel.selftest.ClientSelftest.fov;
import static de.nacedev.einerzuviel.selftest.ClientSelftest.idle;
import static de.nacedev.einerzuviel.selftest.ClientSelftest.me;
import static de.nacedev.einerzuviel.selftest.ClientSelftest.mind;
import static de.nacedev.einerzuviel.selftest.ClientSelftest.note;
import static de.nacedev.einerzuviel.selftest.ClientSelftest.result;
import static de.nacedev.einerzuviel.selftest.ClientSelftest.server;
import static de.nacedev.einerzuviel.selftest.ClientSelftest.shot;
import static de.nacedev.einerzuviel.selftest.ClientSelftest.step;
import static de.nacedev.einerzuviel.selftest.ClientSelftest.teleport;
import static de.nacedev.einerzuviel.selftest.ClientSelftest.time;

/**
 * Mehrspieler-Test mit zwei echten Clients. Der Gastgeber oeffnet seine Welt im Netzwerk, der Gast tritt bei.
 * Der Gastgeber fuehrt durch den Test, der Gast meldet laufend, was er sieht und hoert. Beide tauschen sich
 * ueber einen gemeinsamen Ordner aus, am Netzwerk der Mod aendert der Test also nichts.
 */
final class TwoClients {
    private TwoClients() {}

    private static final Minecraft MC = ClientSelftest.MC;
    private static final Path MEET = Path.of(System.getProperty("einerzuviel.treff", "treff"));
    private static final int PORT = 25599;
    private static final String ADDRESS = "localhost:" + PORT;
    private static final String GUEST = "Zweiter";
    private static final String NOTHING = "-";

    // ================================================================== Gast

    private static final Set<Integer> SEEN = new HashSet<>();
    private static int ticks;
    private static int done;
    private static boolean strolling;
    private static boolean finished;

    static void guest() {
        step("Startbildschirm", 400, () -> MC.screen instanceof TitleScreen && MC.getOverlay() == null);
        act("Tonprotokoll", ClientSelftest::listen);
        step("Der Gastgeber oeffnet seine Welt", 1200, () -> Files.exists(MEET.resolve("offen")));
        act("beitreten", () -> {
            connect();
            ClientSelftest.always = TwoClients::guestTick;
        });
        step("Auftraege ausfuehren, bis der Gastgeber fertig ist", 2400, () -> finished);
    }

    private static void connect() {
        ConnectScreen.startConnecting(new TitleScreen(), MC, ServerAddress.parseString(ADDRESS), new ServerData("Test", ADDRESS, true), false);
    }

    private static void guestTick() {
        PresenceEntity f = figure();
        if (f != null) SEEN.add(f.getId());
        if (strolling && MC.player != null) stroll();
        if (++ticks % 2 != 0) return;
        try {
            Path order = MEET.resolve("auftrag-" + (done + 1) + ".txt");
            if (Files.exists(order)) {
                obey(Files.readString(order).strip());
                done++;
            }
            report();
        } catch (Exception e) {
            EinerZuViel.LOGGER.error("[Client-Test] Gast", e);
            result(false, "Gast: " + e);
        }
    }

    private static void report() throws IOException {
        Properties p = new Properties();
        boolean in = MC.player != null && MC.level != null && MC.screen == null;
        PresenceEntity f = figure();
        p.setProperty("im_spiel", in ? "ja" : "nein");
        p.setProperty("gezeichnet", in && MC.levelRenderer.hasRenderedAllChunks() ? "ja" : "nein");
        p.setProperty("figur", f == null ? NOTHING : String.valueOf(f.getId()));
        p.setProperty("gesehen", String.valueOf(SEEN.size()));
        p.setProperty("dunkel", String.valueOf(ClientEffects.darkness(0f)));
        p.setProperty("nebel", String.valueOf(ClientEffects.fog()));
        p.setProperty("toene", modSounds());
        p.setProperty("erledigt", String.valueOf(done));
        Path fresh = MEET.resolve("gast.neu");
        try (Writer w = Files.newBufferedWriter(fresh)) {
            p.store(w, null);
        }
        Files.move(fresh, MEET.resolve("gast.properties"), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /** Alle Klaenge der Mod, die dieser Client bisher abgespielt hat. */
    private static String modSounds() {
        Map<String, Integer> count = new TreeMap<>();
        for (ClientSelftest.Played s : ClientSelftest.SOUNDS) {
            if (s.sound().getLocation().getNamespace().equals(EinerZuViel.MODID)) count.merge(s.sound().getLocation().getPath(), 1, Integer::sum);
        }
        return count.toString();
    }

    private static void obey(String what) {
        String[] a = what.split(" ", 2);
        switch (a[0]) {
            case "befehl" -> MC.player.connection.sendCommand(a[1]);
            case "bild" -> ClientSelftest.grab(a[1]);
            case "sichtfeld" -> MC.options.fov().set(Integer.parseInt(a[1]));
            case "laufen" -> {
                strolling = a[1].equals("an");
                ClientSelftest.walking = false;
                ClientSelftest.jumping = false;
            }
            case "verlassen" -> {
                MC.level.disconnect();
                MC.clearLevel();
                MC.setScreen(new TitleScreen());
                result(ClientEffects.fog() == 1f && ClientEffects.darkness(0f) == 0f && !ClientEffects.frozen(), "Nach dem Verlassen ist beim Gast alles zurueckgesetzt");
            }
            case "wiederkommen" -> connect();
            case "beenden" -> finished = true;
            default -> throw new IllegalArgumentException(what);
        }
    }

    // ================================================================== Gastgeber

    private static int orders;

    /** Letzte Meldung des Gasts. */
    private static String guest(String key) {
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(MEET.resolve("gast.properties"))) {
            p.load(r);
        } catch (IOException e) {
            return "";
        }
        return p.getProperty(key, "");
    }

    private static boolean guestSees() {
        String f = guest("figur");
        return !f.isEmpty() && !f.equals(NOTHING);
    }

    private static ServerPlayer visitor() {
        return server().getPlayerList().getPlayerByName(GUEST);
    }

    private static PlayerMind mindOf(ServerPlayer p) {
        return MindStore.get(server()).of(p.getUUID());
    }

    private static void order(String what) {
        int n = ++orders;
        act("Auftrag: " + what, () -> {
            try {
                Files.writeString(MEET.resolve("auftrag-" + n + ".neu"), what);
                Files.move(MEET.resolve("auftrag-" + n + ".neu"), MEET.resolve("auftrag-" + n + ".txt"), StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
        step("Gast erledigt: " + what, 60, () -> guest("erledigt").equals(String.valueOf(n)));
    }

    private static void guestTo(Supplier<Vec3> to) {
        server("Gast teleportieren", 60, () -> {
            Vec3 p = to.get();
            visitor().teleportTo(visitor().serverLevel(), p.x, p.y, p.z, 0f, 0f);
        });
        idle(50);
        step("Gast hat die Umgebung gezeichnet", 90, () -> guest("gezeichnet").equals("ja"));
    }

    /** Startet ein Ereignis fuer einen bestimmten Spieler und dreht ihn weiter, bis es passt. */
    private static void event(Supplier<ServerPlayer> who, String id, int turns) {
        int[] tries = {0};
        String[] reason = {"?"};
        boolean[] ready = {false};
        int[] at = {0};
        step("Ereignis " + id + " starten", 90, () -> {
            at[0]++;
            if (at[0] % 16 == 1) {
                ready[0] = false;
                server().execute(() -> {
                    try {
                        ServerPlayer p = who.get();
                        PlayerMind m = mindOf(p);
                        m.stopScenes();
                        m.snapshot = Snapshot.probe(p, m);
                        m.lastHappened = -100000;
                        reason[0] = HorrorDirector.launch(Ctx.of(p, m), Events.byId(id));
                        if (reason[0] != null) p.connection.teleport(p.getX(), p.getY(), p.getZ(), p.getYRot() + 360f / Math.max(1, turns), 0f);
                    } catch (Throwable t) {
                        reason[0] = String.valueOf(t);
                    }
                    ready[0] = true;
                });
                return false;
            }
            if (at[0] % 16 != 10 || !ready[0]) return false;
            if (reason[0] == null) return true;
            if (++tries[0] <= turns) return false;
            result(false, "Ereignis " + id + " geht hier nicht: " + reason[0]);
            return true;
        });
    }

    private static void stop(Supplier<ServerPlayer> who) {
        server("Szenen beenden", 10, () -> mindOf(who.get()).stopScenes());
        idle(20);
    }

    private static void prepareMind(PlayerMind m, float imitation) {
        m.stopScenes();
        m.imitation = imitation;
        m.pausedUntil = Long.MAX_VALUE / 2;
    }

    private static int figuresInWorld() {
        int n = 0;
        for (Entity e : server().overworld().getAllEntities()) if (e instanceof PresenceEntity p && !p.isRemoved()) n++;
        return n;
    }

    /** Gehoert die Gestalt mit dieser Nummer jemand anderem? Gibt es sie nicht mehr, ist das keine Aussage. */
    private static boolean foreign(String id, ServerPlayer viewer) {
        if (id.isEmpty() || id.equals(NOTHING)) return false;
        return server().overworld().getEntity(Integer.parseInt(id)) instanceof PresenceEntity p && p.viewer() != null && p.viewer() != viewer;
    }

    static void host() {
        step("Startbildschirm", 400, () -> MC.screen instanceof TitleScreen && MC.getOverlay() == null);
        idle(20);
        ClientSelftest.createWorld();
        ClientSelftest.prepare();
        act("Welt im Netzwerk oeffnen", () -> {
            // Im Test gibt es keine echten Konten. Sonst ist es derselbe Weg wie der Knopf "Im LAN oeffnen".
            server().setUsesAuthentication(false);
            result(server().publishServer(GameType.SURVIVAL, false, PORT), "Welt ist im Netzwerk offen");
            try {
                Files.createDirectories(MEET);
                Files.writeString(MEET.resolve("offen"), "ja");
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        });
        step("Der zweite Spieler kommt an", 900, () -> visitor() != null && guest("im_spiel").equals("ja"));
        check("Zwei echte Spieler sind in derselben Welt", () -> server().getPlayerList().getPlayerCount() == 2);
        server("vorbereiten", 20, () -> {
            visitor().getAbilities().invulnerable = true;
            visitor().onUpdateAbilities();
            result(mindOf(visitor()) != mind() && mind().home.known() && !mindOf(visitor()).home.known() && mindOf(visitor()).imitation < 1f,
                    "Der Gast faengt mit eigenem, leerem Gedaechtnis an");
            prepareMind(mind(), 45);
            prepareMind(mindOf(visitor()), 47);
        });
        time(9000);

        sideBySide();
        apart();
        leaving();
        everyday();

        order("beenden");
        step("Der Gast ist weg", 60, () -> server().getPlayerList().getPlayerCount() == 1);
    }

    /** Beide stehen nebeneinander und schauen in dieselbe Richtung. */
    private static void sideBySide() {
        teleport(() -> ClientSelftest.hills, 0f);
        guestTo(() -> ClientSelftest.surface(server().overworld(), Mth.floor(ClientSelftest.hills.x) + 2, Mth.floor(ClientSelftest.hills.z)));
        event(TwoClients::visitor, "huegel", 12);
        step("Der Gast sieht eine Gestalt", 40, TwoClients::guestSees);
        order("sichtfeld 30");
        fov(30);
        server("Beide sehen zu ihr hin", 10, () -> {
            Vec3 there = mindOf(visitor()).presence.position().add(0, 1.2, 0);
            for (ServerPlayer p : List.of(visitor(), me())) {
                Vec3 way = there.subtract(p.getEyePosition());
                p.connection.teleport(p.getX(), p.getY(), p.getZ(), PresenceEntity.yawTo(p.position(), there),
                        (float) -Math.toDegrees(Mth.atan2(way.y, way.horizontalDistance())));
            }
        });
        idle(6);
        order("bild 80_gast_sieht_die_gestalt");
        shot("80_gastgeber_sieht_nichts");
        check("Der Gastgeber steht daneben und sieht nichts", () -> figure() == null && figuresInWorld() == 1);
        order("sichtfeld 70");
        fov(70);
        stop(TwoClients::visitor);
        step("Beim Gast ist sie weg", 20, () -> !guestSees());

        String[] before = {""};
        act("merken", () -> before[0] = guest("gesehen"));
        event(ClientSelftest::me, "huegel", 12);
        step("Der Gastgeber sieht eine Gestalt", 40, () -> figure() != null);
        idle(20);
        check("Der Gast steht daneben und sieht nichts", () -> !guestSees() && guest("gesehen").equals(before[0]));
        stop(ClientSelftest::me);
    }

    /** Beide sind weit voneinander entfernt und erleben gleichzeitig etwas. */
    private static void apart() {
        guestTo(() -> ClientSelftest.site.front(4));
        event(TwoClients::visitor, "gruss", 8);
        event(ClientSelftest::me, "gruss", 8);
        step("Beide sehen gleichzeitig eine Gestalt", 40, () -> figure() != null && guestSees());
        check("Jeder sieht nur seine eigene", () -> figuresInWorld() == 2 && !foreign(String.valueOf(figure().getId()), me())
                && !foreign(guest("figur"), visitor()) && !guest("figur").equals(String.valueOf(figure().getId())));

        order("befehl einerzuviel ereignis huegel");
        idle(10);
        check("Ohne Rechte kann der Gast keine Ereignisse starten", () -> mindOf(visitor()).scenes.stream().allMatch(s -> s.event().id().equals("gruss")));
        order("befehl einerzuviel ich aus");
        step("Der Gast steigt mit dem Befehl aus", 10, () -> mindOf(visitor()).optedOut);
        step("Seine Gestalt verschwindet", 10, () -> !guestSees());
        check("Beim Gastgeber geht es weiter", () -> figure() != null);
        order("befehl einerzuviel ich an");
        step("Der Gast macht wieder mit", 10, () -> !mindOf(visitor()).optedOut);
        stop(ClientSelftest::me);

        time(18000);
        long[] clock = {0};
        act("Uhr", () -> clock[0] = server().overworld().getDayTime());
        event(TwoClients::visitor, "aussetzer", 1);
        step("Beim Gast ist es dunkel", 10, () -> guest("dunkel").startsWith("1") || guest("dunkel").startsWith("0.99"));
        check("Beim Gastgeber bleibt es hell", () -> ClientEffects.darkness(0f) == 0f && !ClientEffects.frozen());
        step("Der Gast sieht wieder", 30, () -> guest("dunkel").equals("0.0"));
        check("Zu zweit springt die Zeit nicht", () -> server().overworld().getDayTime() == clock[0]);

        act("Tonprotokoll leeren", ClientSelftest.SOUNDS::clear);
        event(TwoClients::visitor, "atem", 1);
        step("Der Gast hoert den Atem", 90, () -> guest("toene").contains("atem"));
        check("Der Gastgeber hoert keinen Klang der Mod", () -> modSounds().equals("{}"));
        stop(TwoClients::visitor);
    }

    /** Der Gast geht mitten in einer Szene und kommt wieder. */
    private static void leaving() {
        time(9000);
        UUID[] id = {null};
        act("merken", () -> id[0] = visitor().getUUID());
        event(TwoClients::visitor, "gruss", 8);
        step("Der Gast sieht wieder eine Gestalt", 40, TwoClients::guestSees);
        order("verlassen");
        step("Der Gast ist weg", 30, () -> server().getPlayerList().getPlayerCount() == 1);
        idle(15);
        check("Seine Szene und seine Gestalt sind aufgeraeumt", () -> figuresInWorld() == 0 && MindStore.get(server()).of(id[0]).scenes.isEmpty());
        order("wiederkommen");
        step("Der Gast ist wieder da", 120, () -> visitor() != null && guest("im_spiel").equals("ja"));
        check("Das Wesen erinnert sich an ihn", () -> mindOf(visitor()).imitation >= 47f && mindOf(visitor()).imitation < 60f);
    }

    /** Fuenf Minuten laeuft bei beiden alles von selbst. */
    private static void everyday() {
        Map<String, Integer> mine = new TreeMap<>();
        Map<String, Integer> theirs = new TreeMap<>();
        int[] foreign = {0};
        double[] sum = {0, 0, 0};
        server("Alltag fuer beide", 20, () -> {
            Settings.set(Config.FREQUENCY, 10.0);
            Settings.set(Config.GRACE_MINUTES, 0);
            for (ServerPlayer p : List.of(me(), visitor())) {
                PlayerMind m = mindOf(p);
                m.stopScenes();
                m.pausedUntil = 0;
                m.nextBeat = 0;
                m.imitation = 45;
                m.tension.restore(0, false);
                m.log.clear();
            }
        });
        order("laufen an");
        act("umherlaufen", () -> ClientSelftest.onTick = () -> {
            stroll();
            if (MC.level.getGameTime() % 10 != 0 || visitor() == null) return;
            if (foreign(figure() == null ? NOTHING : String.valueOf(figure().getId()), me())) foreign[0]++;
            if (foreign(guest("figur"), visitor())) foreign[0]++;
            count(mind(), mine);
            count(mindOf(visitor()), theirs);
            sum[0] += MC.getFps();
            sum[1] += server().getAverageTickTime();
            sum[2]++;
        });
        for (int i = 0; i < 3; i++) idle(2000);
        act("anhalten", () -> {
            ClientSelftest.onTick = () -> {};
            ClientSelftest.walking = false;
            ClientSelftest.jumping = false;
            note("Alltag zu zweit (5 min, zehnfache Haeufigkeit): Gastgeber " + mine + ", Gast " + theirs);
            note(String.format("Bilder pro Sekunde %.1f, Server %.2f ms pro Tick, davon Regie %.0f us", sum[0] / sum[2], sum[1] / sum[2], HorrorDirector.averageMicros()));
        });
        order("laufen aus");
        check("Bei beiden arbeitet die Regie, jede fuer sich", () -> !mind().log.isEmpty() && !mindOf(visitor()).log.isEmpty() && mine.size() + theirs.size() >= 1);
        check("Niemand hat die Gestalt des anderen gesehen", () -> foreign[0] == 0);
        check("Keine Szene ist abgestuerzt", () -> HorrorDirector.errors() == 0);
        server("aufraeumen", 20, () -> {
            for (ServerPlayer p : List.of(me(), visitor())) mindOf(p).stopScenes();
        });
    }

    /** Das Protokoll merkt sich die letzten 30 Eintraege, das reicht fuer fuenf Minuten. */
    private static void count(PlayerMind m, Map<String, Integer> into) {
        into.clear();
        for (PlayerMind.LogEntry e : List.copyOf(m.log)) {
            if (Events.byId(e.event()) != null) into.merge(e.event(), 1, Integer::sum);
        }
    }

    // ================================================================== Beide

    /** Umherlaufen: alle drei Sekunden eine neue Richtung, an Hindernissen und im Wasser springen. */
    private static void stroll() {
        long t = MC.level.getGameTime();
        if (t % 60 == 0) MC.player.setYRot(MC.player.getYRot() + (t / 60 * 77 % 120) - 60);
        ClientSelftest.walking = t % 400 < 300;
        ClientSelftest.jumping = ClientSelftest.walking && (MC.player.horizontalCollision || MC.player.isInWater());
    }
}
