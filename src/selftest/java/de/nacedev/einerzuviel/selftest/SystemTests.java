package de.nacedev.einerzuviel.selftest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.nacedev.einerzuviel.EinerZuViel;
import de.nacedev.einerzuviel.config.Config;
import de.nacedev.einerzuviel.core.HorrorDirector;
import de.nacedev.einerzuviel.core.MindStore;
import de.nacedev.einerzuviel.core.PlayerMind;
import de.nacedev.einerzuviel.core.logic.PresenceState;
import de.nacedev.einerzuviel.core.logic.Progress;
import de.nacedev.einerzuviel.event.Events;
import de.nacedev.einerzuviel.net.EffectMessage.Effect;
import de.nacedev.einerzuviel.registry.ModRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static de.nacedev.einerzuviel.selftest.EventTests.EMPTY;
import static de.nacedev.einerzuviel.selftest.EventTests.LONG;
import static de.nacedev.einerzuviel.selftest.EventTests.figure;
import static de.nacedev.einerzuviel.selftest.EventTests.need;

/** Alles rund um die Ereignisse: Mehrspieler, Gefahr, Einstellungen, Befehle, Speichern, Tempo. */
@GameTestHolder(EinerZuViel.MODID)
@PrefixGameTestTemplate(false)
public class SystemTests {
    private static final List<? extends String> NETHER = List.of("minecraft:the_nether");

    // ------------------------------------------------------------------ Mehrspieler

    @GameTest(template = EMPTY, batch = "mehrspieler", timeoutTicks = LONG)
    public static void mehrspieler(GameTestHelper h) {
        Run r = new Run(h, "Mehrspieler");
        Fake[] b = {null};
        r.join(r.site.front(60), 0f, 3).then(() -> b[0] = r.other("Zuschauer", r.site.front(57), 0f)).idle(40)
                .then(() -> b[0].forget()).launch("augenwinkel").idle(8)
                .check("Nur einer sieht die Gestalt", () -> r.fake.figuresShown == 1 && b[0].figuresShown == 0)
                .ends("augenwinkel", 150).launch("stille").idle(4)
                .check("Nur einer hoert die Stille", () -> r.fake.felt(Effect.SILENCE, true) && b[0].effects.isEmpty())
                .ends("stille", 1300).then(() -> {
                    strollBoth(r, b[0]);
                }).launch("schritt").happens("schritt", 1500).ends("schritt", 4000).then(() -> {
                    need(b[0].steps().isEmpty(), "Der andere hoert die Schritte auch");
                    need(b[0].whispers.isEmpty() && b[0].effects.isEmpty(), "Der andere bekommt Nachrichten");
                    need("not_alone".equals(r.start("einszwei")), "Einer von zwei darf im Mehrspieler nicht vorkommen");
                    PlayerMind other = MindStore.get(r.level.getServer()).of(b[0].player.getUUID());
                    need(other != r.mind && other.history.values().stream().allMatch(s -> s.uses == 0), "Gedaechtnisse sind vermischt");
                }).go();
    }

    private static void strollBoth(Run r, Fake b) {
        int[] t = {0};
        r.hook(() -> {
            int phase = t[0]++;
            if (phase % 190 == 0) r.fake.walk(0.21, r.fake.player.position().add(0, 0, phase / 190 % 2 == 0 ? 24 : -24));
        });
    }

    // ------------------------------------------------------------------ Gefahr, Tod, Abmelden, Dimension

    private static Zombie threat(Run r) {
        Zombie z = EntityType.ZOMBIE.create(r.level);
        Vec3 p = r.fake.player.position().add(6, 0, 0);
        z.moveTo(p.x, p.y, p.z, 0, 0);
        z.setNoAi(true);
        r.level.addFreshEntity(z);
        z.setTarget(r.fake.player);
        return z;
    }

    @GameTest(template = EMPTY, batch = "gefahr", timeoutTicks = LONG)
    public static void gefahr(GameTestHelper h) {
        Run r = new Run(h, "In Gefahr haelt sich die Mod heraus");
        Zombie[] z = {null};
        r.join(r.site.front(60), 0f, 3).then(() -> r.level.setDayTime(18000)).launch("stille").idle(5)
                .check("laeuft", () -> r.running("stille")).then(() -> z[0] = threat(r))
                .until("bricht ab", 45, () -> !r.running("stille")).idle(2)
                .check("Stille ist aus, man hoert den Zombie", () -> r.fake.last(Effect.SILENCE).ticks() == 0)
                .then(() -> {
                    Settings.set(Config.GRACE_MINUTES, 0);
                    Settings.set(Config.FREQUENCY, 5.0);
                    r.mind.pausedUntil = 0;
                    r.mind.nextBeat = 0;
                }).idle(2400).check("waehrenddessen passiert nichts", () -> r.mind.log.size() == 1)
                .then(() -> {
                    z[0].discard();
                    r.mind.pausedUntil = Long.MAX_VALUE / 2;
                }).go();
    }

    @GameTest(template = EMPTY, batch = "tod", timeoutTicks = LONG)
    public static void tod(GameTestHelper h) {
        Run r = new Run(h, "Beim Tod endet alles");
        r.join(r.site.front(60), 0f, 3).mayHurt().launch("huegel").idle(4).check("Gestalt ist da", () -> figure(r) != null)
                .then(() -> r.fake.player.hurt(r.level.damageSources().genericKill(), Float.MAX_VALUE)).idle(3)
                .check("Gestalt ist weg", () -> figure(r) == null && r.mind.scenes.isEmpty())
                .check("Effekte sind aus", () -> r.fake.felt(Effect.CLEAR, false)).go();
    }

    @GameTest(template = EMPTY, batch = "abmelden", timeoutTicks = LONG)
    public static void abmelden(GameTestHelper h) {
        Run r = new Run(h, "Abmelden und Dimension");
        r.join(r.site.front(60), 0f, 3).launch("stille").idle(3).then(() -> command(r, 0, "einerzuviel ich aus")).idle(2)
                .check("abgemeldet", () -> r.mind.optedOut && r.mind.scenes.isEmpty())
                .then(() -> {
                    Settings.set(Config.ALLOW_OPT_OUT, false);
                    command(r, 0, "einerzuviel ich an");
                    command(r, 0, "einerzuviel ich aus");
                }).idle(2).check("Abmelden kann der Server verbieten", () -> !r.mind.optedOut)
                .launch("stille").idle(3).then(() -> Settings.set(Config.DIMENSIONS, NETHER)).idle(2)
                .check("nur in erlaubten Dimensionen", () -> r.mind.scenes.isEmpty())
                .then(() -> Settings.reset(Config.DIMENSIONS)).launch("stille").idle(3)
                .then(() -> Settings.set(Config.ENABLED, false)).idle(2).check("Hauptschalter", () -> r.mind.scenes.isEmpty()).go();
    }

    // ------------------------------------------------------------------ Einstellungen

    @GameTest(template = EMPTY, batch = "einstellungen", timeoutTicks = LONG)
    public static void einstellungen(GameTestHelper h) {
        Run r = new Run(h, "Einstellungen");
        r.join(r.site.front(30), 0f, 4).then(() -> {
            r.site.house();
            r.site.known(r);
            r.site.routine(r);
            r.mind.arcs.torchPlaced(r.site.at(4, 0, 4));
            r.mind.lost.add(new ItemStack(Items.IRON_SWORD));
            String[] small = {"tuer", "truhe", "verrueckt", "fackel", "blumen", "kuerbis", "mitbringsel"};
            Settings.set(Config.CHANGE_WORLD, false);
            for (String id : small) need("world_locked".equals(r.start(id)), id + " beachtet weltVeraendern nicht");
            need("no_building".equals(r.start("zimmer")) && "no_building".equals(r.start("nest")), "Bauwerke beachten weltVeraendern nicht");
            Settings.set(Config.CHANGE_WORLD, true);
            GameRules.BooleanValue rule = r.level.getGameRules().getRule(GameRules.RULE_MOBGRIEFING);
            rule.set(false, r.level.getServer());
            for (String id : small) need("world_locked".equals(r.start(id)), id + " beachtet mobGriefing nicht");
            rule.set(true, r.level.getServer());
            Settings.set(Config.CHANGE_CONTAINERS, false);
            need("chests_locked".equals(r.start("truhe")), "truhenUmraeumen wirkt nicht");
            Settings.set(Config.CHANGE_CONTAINERS, true);
            Settings.set(Config.BUILD_STRUCTURES, false);
            need("no_building".equals(r.start("zimmer")) && "no_building".equals(r.start("nest")), "bauwerke wirkt nicht");
            Settings.set(Config.BUILD_STRUCTURES, true);
            r.mind.stopScenes();
        }).then(() -> {
            float before = r.mind.imitation;
            Settings.set(Config.PROGRESS, 0.0);
            r.mind.learn(5f);
            need(r.mind.imitation == before, "fortschritt = 0 wirkt nicht");
            Settings.set(Config.PROGRESS, 2.0);
            r.mind.learn(1f);
            need(Math.abs(r.mind.imitation - before - 2f) < 0.01f, "fortschritt = 2 wirkt nicht");
            Settings.set(Config.PROGRESS, 1.0);
        }).go();
    }

    @GameTest(template = EMPTY, batch = "schonfrist", timeoutTicks = LONG)
    public static void schonfrist(GameTestHelper h) {
        Run r = new Run(h, "Schonfrist, Kreativmodus, nur nachts");
        long[] start = {0};
        r.join(r.site.front(60), 0f, 1).then(() -> {
            // ein ganz neuer Spieler
            MindStore store = MindStore.get(r.level.getServer());
            store.reset(r.fake.player.getUUID());
            r.mind = store.of(r.fake.player.getUUID());
            start[0] = r.level.getGameTime();
        }).idle(3).check("15 Minuten Ruhe", () -> r.mind.nextBeat - start[0] >= 18000)
                .idle(17500).check("bis dahin ist nichts passiert", () -> r.mind.log.isEmpty() && r.mind.scenes.isEmpty())
                .then(() -> {
                    r.fake.player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
                    r.mind.nextBeat = 0;
                }).idle(1500).check("im Kreativmodus passiert nichts", () -> r.mind.log.isEmpty())
                .then(() -> {
                    r.fake.player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                    Settings.set(Config.ONLY_AT_NIGHT, true);
                    r.level.setDayTime(1000);
                    r.mind.nextBeat = 0;
                }).idle(4000).check("tagsueber passiert nichts, wenn nurNachts an ist", () -> r.mind.log.isEmpty())
                .then(() -> r.level.setDayTime(14000)).idle(25).each(() -> {
                    if (r.level.getGameTime() % 100 == 0) r.mind.nextBeat = 0;
                }).until("nachts laeuft die Regie", 9000, () -> !r.mind.log.isEmpty()).each(() -> {})
                .then(() -> {
                    r.mind.pausedUntil = Long.MAX_VALUE / 2;
                    r.mind.stopScenes();
                }).idle(3).go();
    }

    @GameTest(template = EMPTY, batch = "auswahl", timeoutTicks = LONG)
    public static void auswahl(GameTestHelper h) {
        Run r = new Run(h, "Einzelne Ereignisse abschalten, Kreativmodus erlauben");
        Runnable push = () -> {
            if (r.level.getGameTime() % 40 != 0) return;
            // Ein Ort, an dem draussen alles Moegliche in Frage kaeme
            r.mind.presence.force(PresenceState.FAR, r.site.front(150));
            r.mind.tension.restore(0, false);
            r.mind.nextBeat = 0;
        };
        r.join(r.site.front(60), 0f, 4).then(() -> {
            List<String> off = new ArrayList<>(Events.ids());
            off.remove("stille");
            Settings.set(Config.DISABLED_EVENTS, off);
            Settings.set(Config.IN_CREATIVE, true);
            r.fake.player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            r.level.setDayTime(18000);
            r.mind.pausedUntil = 0;
        }).each(push).until("im Kreativmodus laeuft die Regie, wenn man es erlaubt", 6000, () -> r.happened("stille"))
                .idle(3000).check("von allen Ereignissen kam nur das eine erlaubte", () -> r.mind.scenes.stream().allMatch(s -> s.event().id().equals("stille"))
                        && r.mind.log.stream().allMatch(e -> e.event().equals("stille") || Events.byId(e.event()) == null))
                .each(() -> {}).then(() -> {
                    r.mind.pausedUntil = Long.MAX_VALUE / 2;
                    r.mind.stopScenes();
                    r.fake.player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                }).idle(3).go();
    }

    // ------------------------------------------------------------------ Befehle

    private static int command(Run r, int permission, String line) {
        return r.level.getServer().getCommands().performPrefixedCommand(
                r.fake.player.createCommandSourceStack().withPermission(permission), line);
    }

    @GameTest(template = EMPTY, batch = "befehle", timeoutTicks = LONG)
    public static void befehle(GameTestHelper h) {
        Run r = new Run(h, "Befehle");
        r.join(r.site.front(60), 0f, 1).then(() -> {
            need(command(r, 0, "einerzuviel stufe 4") == 0 && r.mind.stage() == 1, "Spieler ohne Rechte duerfen einstellen");
            need(command(r, 2, "einerzuviel stufe 3") == 3 && r.mind.stage() == 3, "stufe");
            need(command(r, 2, "ezv status") == 3, "status");
            need(command(r, 2, "einerzuviel liste") == 35, "liste");
            need(command(r, 2, "einerzuviel ereignis stille") == 1 && r.running("stille"), "ereignis");
            need(command(r, 2, "einerzuviel ereignis stille Testspieler") == 1, "ereignis mit Spieler");
            need(command(r, 2, "einerzuviel ereignis gibtsnicht") == 0, "unbekanntes Ereignis");
            need(command(r, 2, "einerzuviel protokoll") >= 1, "protokoll");
            need(command(r, 2, "einerzuviel pause 5") == 5 && r.mind.scenes.isEmpty(), "pause");
            need(r.mind.pausedUntil - r.level.getGameTime() == 6000, "Pause ist falsch lang");
            need(command(r, 2, "einerzuviel weiter") == 1 && r.mind.pausedUntil == 0, "weiter");
            need(command(r, 2, "einerzuviel zuhause") == 1 && r.fake.player.blockPosition().equals(r.mind.home.center()), "zuhause");
            need(command(r, 2, "einerzuviel reset Testspieler") == 1, "reset");
            r.mind = MindStore.get(r.level.getServer()).of(r.fake.player.getUUID());
            need(r.mind.stage() == 1 && !r.mind.home.known(), "reset hat nicht alles vergessen");
            r.mind.pausedUntil = Long.MAX_VALUE / 2;
        }).idle(5).go();
    }

    // ------------------------------------------------------------------ Speichern

    @GameTest(template = EMPTY, batch = "speichern", timeoutTicks = LONG)
    public static void speichern(GameTestHelper h) {
        Run r = new Run(h, "Speichern und Laden");
        r.join(r.site.spot(3.5, 0, 2.5), 90f, 3).then(() -> {
            r.site.house();
            r.site.known(r);
            r.site.routine(r);
            r.fake.use(r.site.bed());
            r.mind.lost.add(new ItemStack(Items.IRON_SWORD));
            r.mind.arcs.torchPlaced(r.site.at(4, 0, 4));
            r.mind.arcs.nest = r.site.at(0, -9, 0);
            r.mind.tension.add(33);
            r.fake.put(r.site.front(30), 0f);
        }).launch("blumen").idle(200).then(() -> {
            CompoundTag first = r.mind.save();
            PlayerMind copy = PlayerMind.load(first.copy());
            need(copy.save().equals(first), "Nach dem Laden ist etwas anders");
            need(copy.stage() == 3 && copy.home.known() && copy.routines.size() == 1 && copy.arcs.flowers != null
                    && copy.arcs.roomTemplate != null && copy.seen("blumen").uses == 1, "Inhalt fehlt");
            CompoundTag all = MindStore.get(r.level.getServer()).save(new CompoundTag());
            need(MindStore.load(all).of(r.fake.player.getUUID()).save().equals(first), "Weltdaten sind anders");
        }).go();
    }

    // ------------------------------------------------------------------ Dateien

    private static JsonObject json(String path) throws Exception {
        try (InputStream in = EinerZuViel.class.getResourceAsStream(path)) {
            need(in != null, "fehlt: " + path);
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    @GameTest(template = EMPTY, batch = "dateien", timeoutTicks = LONG)
    public static void dateien(GameTestHelper h) {
        Run r = new Run(h, "Sprachen, Klaenge, Tags");
        r.then(() -> {
            try {
                JsonObject de = json("/assets/einerzuviel/lang/de_de.json");
                JsonObject en = json("/assets/einerzuviel/lang/en_us.json");
                need(de.keySet().equals(en.keySet()), "Die Sprachen haben verschiedene Eintraege");
                for (String id : Events.ids()) {
                    need(de.has("event.einerzuviel." + id) && de.has("event.einerzuviel." + id + ".hint"), "Text fehlt fuer " + id);
                }
                for (PresenceState s : PresenceState.values()) need(de.has("state.einerzuviel." + s.name().toLowerCase()), "Text fehlt fuer " + s);
                JsonObject sounds = json("/assets/einerzuviel/sounds.json");
                int own = 0;
                for (ResourceLocation id : BuiltInRegistries.SOUND_EVENT.keySet()) {
                    if (!id.getNamespace().equals(EinerZuViel.MODID)) continue;
                    own++;
                    need(sounds.has(id.getPath()), "sounds.json kennt nicht: " + id);
                    need(de.has("subtitles.einerzuviel." + id.getPath()), "Untertitel fehlt: " + id);
                    for (var e : sounds.getAsJsonObject(id.getPath()).getAsJsonArray("sounds")) {
                        String name = e.getAsJsonObject().get("name").getAsString().substring(EinerZuViel.MODID.length() + 1);
                        need(EinerZuViel.class.getResource("/assets/einerzuviel/sounds/" + name + ".ogg") != null, "Datei fehlt: " + name);
                    }
                }
                need(own == sounds.size() && own == 9, "Klaenge: " + own);
            } catch (IllegalStateException e) {
                throw e;
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            need(Blocks.STONE.defaultBlockState().is(ModRegistry.NATURAL) && Blocks.DEEPSLATE.defaultBlockState().is(ModRegistry.NATURAL), "Tag natuerlich ist leer");
            need(!Blocks.DIAMOND_ORE.defaultBlockState().is(ModRegistry.NATURAL) && !Blocks.OAK_PLANKS.defaultBlockState().is(ModRegistry.NATURAL), "Tag natuerlich ist zu weit");
            need(Blocks.OAK_PLANKS.defaultBlockState().is(ModRegistry.COPYABLE) && Blocks.GLASS_PANE.defaultBlockState().is(ModRegistry.COPYABLE), "Tag kopierbar ist leer");
            need(!Blocks.DIAMOND_BLOCK.defaultBlockState().is(ModRegistry.COPYABLE), "Tag kopierbar ist zu weit");
        }).go();
    }

    // ------------------------------------------------------------------ Tempo

    @GameTest(template = EMPTY, batch = "leistung", timeoutTicks = LONG)
    public static void leistung(GameTestHelper h) {
        Run r = new Run(h, "Leistung mit zwoelf Spielern");
        List<Fake> crowd = new ArrayList<>();
        r.join(r.site.front(60), 0f, 3).then(() -> {
            r.site.house();
            r.site.known(r);
            r.site.routine(r);
            for (int i = 0; i < 11; i++) {
                Fake f = r.other("Mitspieler" + i, r.site.front(30 + i * 6).add(i % 3 * 10 - 10, 0, 0), i * 33f);
                crowd.add(f);
                PlayerMind m = MindStore.get(r.level.getServer()).of(f.player.getUUID());
                m.imitation = Progress.stageStart(1 + i % 4) + 3;
                m.nextBeat = 0;
            }
            Settings.set(Config.FREQUENCY, 5.0);
            Settings.set(Config.GRACE_MINUTES, 0);
            HorrorDirector.takeWorstMicros();
        }).each(() -> {
            int t = (int) (r.level.getGameTime() % 200);
            for (int i = 0; i < crowd.size(); i++) {
                Fake f = crowd.get(i);
                if (t == i * 7) f.walk(0.2, f.player.position().add(i % 2 == 0 ? 14 : -14, 0, r.level.getGameTime() / 200 % 2 == 0 ? 12 : -12));
            }
        }).idle(12000).then(() -> {
            double average = HorrorDirector.averageMicros();
            double worst = HorrorDirector.takeWorstMicros();
            EinerZuViel.LOGGER.info("[Selbsttest] Rechenzeit der Regie mit 12 Spielern: Mittel {} us, laengster Tick {} us",
                    String.format("%.0f", average), String.format("%.0f", worst));
            need(average < 1500, "zu langsam: " + average + " us pro Tick");
            crowd.forEach(f -> MindStore.get(r.level.getServer()).reset(f.player.getUUID()));
        }).each(() -> {}).idle(15).go();
    }

    // ------------------------------------------------------------------ Lange Laeufe mit einem Spieler, der "lebt"

    @GameTest(template = EMPTY, batch = "regie1", timeoutTicks = LONG)
    public static void regieNormal(GameTestHelper h) {
        life(h, "Vier Stunden Alltag", 1.0, 72000);
    }

    @GameTest(template = EMPTY, batch = "regie5", timeoutTicks = LONG)
    public static void regieSchnell(GameTestHelper h) {
        life(h, "Alltag mit fuenffacher Haeufigkeit", 5.0, 48000);
    }

    private static void life(GameTestHelper h, String name, double frequency, int ticksPerStage) {
        Run r = new Run(h, name);
        Life life = new Life(r);
        r.join(r.site.front(20), 0f, 1).then(() -> {
            life.build();
            r.mind.pausedUntil = 0;
            Settings.set(Config.GRACE_MINUTES, 0);
            Settings.set(Config.FREQUENCY, frequency);
            Settings.set(Config.PROGRESS, 0.0);
        });
        for (int stage = 1; stage <= 4; stage++) {
            int s = stage;
            r.then(() -> {
                r.mind.imitation = Progress.stageStart(s) + 6;
                r.mind.nextBeat = Math.min(r.mind.nextBeat < 0 ? Long.MAX_VALUE : r.mind.nextBeat, r.level.getGameTime() + 2000);
                life.begin(s);
                r.hook(life::tick);
            }).idle(ticksPerStage).then(() -> life.report(frequency));
        }
        r.then(() -> {
            r.hook(() -> {});
            r.mind.pausedUntil = Long.MAX_VALUE / 2;
            r.mind.stopScenes();
            life.verify(frequency);
        }).idle(12).go();
    }
}
